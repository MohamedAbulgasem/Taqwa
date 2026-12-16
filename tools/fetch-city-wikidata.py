#!/usr/bin/env python3
"""Fetch Wikidata's Persian (fa) and Hindi (hi) labels for the bundled cities into the snapshot
tools/build-city-db.py reads, tools/city-names-wikidata.tsv. The build never goes to the network for
these two languages: a rebuild writes the same names from the snapshot until this script is run again.

    tools/fetch-city-wikidata.py fetch <cities.csv> <raw-dir>       the queries, saved as each answer came
    tools/fetch-city-wikidata.py snapshot <cities.csv> <raw-dir>    the raw answers into the snapshot

`fetch` works in two steps. First it asks the Wikidata Query Service (query.wikidata.org) for every item
that carries a bundled city's GeoNames id (P1566, best rank), a few hundred ids per request, with its
Persian, Hindi and English labels and its coordinates (P625), into <raw-dir>/wdqs. The Query Service
drops the zero-width non-joiner from the labels it returns (Cape Town's Persian label, written with one,
comes back run together), so the second step reads the Persian and Hindi labels of every item that has
either from Wikidata's own API (wbgetentities, 50 items a request) into <raw-dir>/api, and the snapshot
takes those two labels from there. Both use curl, not Python's urllib, which Wikimedia's edge answers
with HTTP 429, a generic User-Agent and a gap between requests (GAP seconds for the Query Service, 11 by
default; on 5 December 2026 it limited every client to one request a minute while it recovered from an
outage, so that run used GAP=90 and 500 ids a request; 11 seconds for the API). A request whose answer
is already saved is skipped, so a stopped run resumes. <raw-dir> should be a new, empty folder outside
the repository: what comes back is data, read with `python3 -I`.

`snapshot` writes one line per item, tab-separated, sorted by GeoNames id then item:

    geonameId  qid  fa  hi  en  lat  lon  fetched  match

fa, hi and en are the labels exactly as Wikidata had them (empty where it had none; fa and hi from the
API, en from the Query Service), lat and lon the
item's coordinate nearest the bundled city's point (empty where it has none), fetched the day the answer
came (its file's date, UTC). A row the snapshot already holds with a ninth cell, match (a city's own item
found by its English Wikipedia title or name and checked by hand), is kept as it is.
A city with one item is kept only if that item has a Persian or a Hindi label; a city with several keeps
every item, since the build chooses among them by the English label and the distance. Wikidata's labels are CC0.
"""
import csv, datetime, glob, json, math, os, re, subprocess, sys, time

ENDPOINT = "https://query.wikidata.org/sparql"
API = "https://www.wikidata.org/w/api.php"
UA = "city-name-check/1.0 (one-off script)"
SNAPSHOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "city-names-wikidata.tsv")
BATCH = int(os.environ.get("BATCH", "500"))
GAP = int(os.environ.get("GAP", "11"))

QUERY = """SELECT ?gid ?item ?fa ?hi ?en ?coord ?faTitle ?hiTitle WHERE {
  VALUES ?gid { %s }
  ?item wdt:P1566 ?gid .
  OPTIONAL { ?item rdfs:label ?en . FILTER(LANG(?en) = "en") }
  OPTIONAL { ?item wdt:P625 ?coord . }
  OPTIONAL { ?item rdfs:label ?fa . FILTER(LANG(?fa) = "fa") }
  OPTIONAL { ?item rdfs:label ?hi . FILTER(LANG(?hi) = "hi") }
  OPTIONAL { ?fw schema:about ?item ; schema:isPartOf <https://fa.wikipedia.org/> ; schema:name ?faTitle . }
  OPTIONAL { ?hw schema:about ?item ; schema:isPartOf <https://hi.wikipedia.org/> ; schema:name ?hiTitle . }
}"""

HEADER = """# Wikidata's Persian (fa) and Hindi (hi) labels of the items that carry each bundled city's GeoNames id
# (P1566), with the item's English label and its coordinate nearest the city, fetched from the Wikidata
# Query Service by tools/fetch-city-wikidata.py. Labels are as Wikidata had them; tools/build-city-db.py
# decides which make a name (its WIKIDATA_LANGS comment). Wikidata's data is CC0.
# Since a second pass on 5 December 2026 a few rows carry a ninth cell, match: an item that does not carry the
# city's GeoNames id, found for one of the most populous cities or a national capital that the GeoNames id's items
# leave without a name, by its English Wikipedia title or by Wikidata's search for the English name, with the km
# from the bundled point (tools/build-city-db.py, WIKIDATA_SECOND_MATCH_KM). A row without it carries the id.
"""


def answered(path):
    try:
        json.load(open(path, encoding="utf-8"))["results"]["bindings"]
        return True
    except Exception:
        return False


def fetch(cities, raw):
    out = f"{raw}/wdqs"
    os.makedirs(out, exist_ok=True)
    ids = [r["id"] for r in csv.DictReader(open(cities, encoding="utf-8"))]
    batches = [ids[i:i + BATCH] for i in range(0, len(ids), BATCH)]
    print(f"{len(ids)} ids, {len(batches)} batches", flush=True)
    first = True
    for n, chunk in enumerate(batches, 1):
        path = f"{out}/batch-{n:04d}.json"
        if os.path.exists(path) and answered(path):
            continue
        for attempt in range(4):
            if not first:
                time.sleep(GAP if attempt == 0 else 90 * attempt)
            first = False
            query = QUERY % " ".join(f'"{g}"' for g in chunk)
            cmd = ["curl", "-sS", "-X", "POST", ENDPOINT, "-A", UA, "-H", "Accept: application/sparql-results+json",
                   "--data-urlencode", f"query={query}", "-o", path, "-w", "%{http_code}", "--max-time", "120"]
            code = subprocess.run(cmd, capture_output=True, text=True, check=False).stdout.strip()
            good = code == "200" and answered(path)
            print(f"{path} {code} {'ok' if good else 'again'}", flush=True)
            if good:
                break
        else:
            sys.exit(f"{path}: no answer after four tries")
    fetch_labels(raw)


def labelled_items(raw):
    """The items the Query Service gave a Persian or a Hindi label, in the order it gave them."""
    items = []
    for path in sorted(glob.glob(f"{raw}/wdqs/batch-*.json")):
        for b in json.load(open(path, encoding="utf-8"))["results"]["bindings"]:
            if "fa" in b or "hi" in b:
                qid = b["item"]["value"].rsplit("/", 1)[1]
                if qid not in items:
                    items.append(qid)
    return items


def api_labels(raw):
    """qid -> {"fa": label, "hi": label} from the API's answers."""
    labels = {}
    for path in sorted(glob.glob(f"{raw}/api/labels-*.json")):
        d = json.load(open(path, encoding="utf-8"))
        for qid in d["asked"]:
            entity = d["entities"].get(qid, {})
            # A merged item answers under the item it now redirects to.
            if "redirects" in entity:
                entity = d["entities"].get(entity["redirects"]["to"], {})
            labels[qid] = {lang: v["value"] for lang, v in entity.get("labels", {}).items()}
    return labels


def fetch_labels(raw):
    out = f"{raw}/api"
    os.makedirs(out, exist_ok=True)
    have = api_labels(raw)
    todo = [q for q in labelled_items(raw) if q not in have]
    n = len(glob.glob(f"{out}/labels-*.json"))
    for i in range(0, len(todo), 50):
        chunk = todo[i:i + 50]
        if i:
            time.sleep(11)
        n += 1
        path = f"{out}/labels-{n:04d}.json"
        cmd = ["curl", "-sS", "-G", API, "-A", UA, "-o", path + ".part", "-w", "%{http_code}", "--max-time", "60",
               "--data-urlencode", "action=wbgetentities", "--data-urlencode", "ids=" + "|".join(chunk),
               "--data-urlencode", "props=labels", "--data-urlencode", "languages=fa|hi",
               "--data-urlencode", "format=json", "--data-urlencode", "maxlag=5"]
        code = subprocess.run(cmd, capture_output=True, text=True, check=False).stdout.strip()
        d = json.load(open(path + ".part", encoding="utf-8"))
        if "entities" not in d:
            sys.exit(f"{path}: HTTP {code}, no entities; run fetch again to resume")
        d["asked"] = chunk
        json.dump(d, open(path, "w", encoding="utf-8"), ensure_ascii=False)
        os.unlink(path + ".part")
        print(f"{path} {code} ok", flush=True)


def km(lat1, lon1, lat2, lon2):
    p = math.pi / 180
    h = math.sin((lat2 - lat1) * p / 2) ** 2 + math.cos(lat1 * p) * math.cos(lat2 * p) * math.sin((lon2 - lon1) * p / 2) ** 2
    return 12742 * math.asin(min(1.0, math.sqrt(h)))


def snapshot(cities, raw):
    point = {r["id"]: (float(r["lat"]), float(r["lon"])) for r in csv.DictReader(open(cities, encoding="utf-8"))}
    labels = api_labels(raw)
    items = {}
    for path in sorted(glob.glob(f"{raw}/wdqs/batch-*.json")):
        day = datetime.datetime.fromtimestamp(os.path.getmtime(path), datetime.timezone.utc).date().isoformat()
        for b in json.load(open(path, encoding="utf-8"))["results"]["bindings"]:
            r = {k: v["value"] for k, v in b.items()}
            gid, qid = r["gid"], r["item"].rsplit("/", 1)[1]
            if gid not in point:
                continue
            it = items.setdefault((gid, qid), {"fa": "", "hi": "", "en": "", "coords": set(), "fetched": day})
            if "en" in r:
                it["en"] = r["en"]
            if "fa" in r or "hi" in r:
                if qid not in labels:
                    sys.exit(f"{qid} has a Persian or Hindi label and no answer from the API; run fetch again")
                it["fa"], it["hi"] = labels[qid].get("fa", ""), labels[qid].get("hi", "")
            m = re.fullmatch(r"Point\(([-+\d.eE]+) ([-+\d.eE]+)\)", r.get("coord", ""))
            if m:
                it["coords"].add((float(m.group(2)), float(m.group(1))))
    per_city = {}
    for gid, qid in items:
        per_city.setdefault(gid, []).append(qid)
    lines = []
    for gid in sorted(per_city, key=int):
        qids = sorted(per_city[gid], key=lambda q: int(q[1:]))
        for qid in qids:
            it = items[(gid, qid)]
            if len(qids) == 1 and not (it["fa"] or it["hi"]):
                continue
            lat = lon = ""
            if it["coords"]:
                a, b = min(it["coords"], key=lambda c: km(*point[gid], *c))
                lat, lon = f"{a:.4f}", f"{b:.4f}"
            cells = [gid, qid, it["fa"], it["hi"], it["en"], lat, lon, it["fetched"]]
            for c in cells:
                if "\t" in c or "\n" in c:
                    sys.exit(f"{gid} {qid}: a label holds a tab or a line break: {c!r}")
            lines.append("\t".join(cells))
    # The items matched another way (the match column) were checked by hand and are not this script's to fetch: keep
    # them as they are.
    if os.path.exists(SNAPSHOT):
        with open(SNAPSHOT, encoding="utf-8") as fh:
            rows = [line.rstrip("\n") for line in fh if not line.startswith("#")][1:]
        lines += [row for row in rows if len(row.split("\t")) > 8]
        lines.sort(key=lambda row: (int(row.split("\t")[0]), len(row.split("\t")) > 8, int(row.split("\t")[1][1:])))
    with open(SNAPSHOT, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(HEADER)
        fh.write("geonameId\tqid\tfa\thi\ten\tlat\tlon\tfetched\tmatch\n")
        fh.write("\n".join(lines) + "\n")
    print(f"wrote {len(lines)} items for {len(per_city)} cities to {SNAPSHOT}", file=sys.stderr)


if __name__ == "__main__":
    if len(sys.argv) != 4 or sys.argv[1] not in ("fetch", "snapshot"):
        sys.exit(__doc__)
    (fetch if sys.argv[1] == "fetch" else snapshot)(sys.argv[2], sys.argv[3])
