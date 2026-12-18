#!/usr/bin/env python3
"""Fetch Wikidata's Malay (ms) labels of the items in tools/city-names-wikidata.tsv into the snapshot
tools/build-city-db.py reads for Malay, tools/city-names-wikidata-ms.tsv. The build never goes to the network
for it: a rebuild writes the same names from the snapshot until this script is run again.

    tools/fetch-city-wikidata-ms.py fetch <raw-dir>       the API's answers, saved as each came
    tools/fetch-city-wikidata-ms.py snapshot <raw-dir>    the saved answers into the snapshot

The items asked are those of tools/city-names-wikidata.tsv, that is, the cities that had a Persian or a Hindi
label on Wikidata (or were matched by hand). A city with no such item is not asked and keeps its English
name in Malay. Asking for the rest would take a Query Service pass over every bundled city, for a few more names.

`fetch` asks Wikidata's API (wbgetentities, props=labels, languages=ms), 50 items a request, 11 seconds apart,
with curl (Python's urllib is answered with HTTP 429) and a generic User-Agent. A request whose answer is
already saved is skipped, so a stopped run resumes. <raw-dir> should be a new, empty folder outside the
repository: what comes back is data, read with `python3 -I`.

`snapshot` writes one line per item that has a Malay label, tab-separated, sorted by item number:

    qid  ms  fetched

ms is the label exactly as Wikidata had it; fetched the day the answer came (its file's date, UTC). A merged
item answers under the item it now redirects to. Wikidata's labels are CC0.
"""
import datetime, glob, json, os, subprocess, sys, time

API = "https://www.wikidata.org/w/api.php"
UA = "city-name-check/1.0 (one-off script)"
HERE = os.path.dirname(os.path.abspath(__file__))
SOURCE = os.path.join(HERE, "city-names-wikidata.tsv")
SNAPSHOT = os.path.join(HERE, "city-names-wikidata-ms.tsv")
GAP = int(os.environ.get("GAP", "11"))

HEADER = """# Wikidata's Malay (ms) labels of the items in tools/city-names-wikidata.tsv, fetched from Wikidata's API
# by tools/fetch-city-wikidata-ms.py. Only items that have a Malay label are listed. Labels are as Wikidata had
# them; tools/build-city-db.py decides which make a name (its WIKIDATA_LANGS comment). Wikidata's data is CC0.
"""


def qids():
    with open(SOURCE, encoding="utf-8") as fh:
        rows = [line.split("\t") for line in fh if not line.startswith("#")][1:]
    return sorted({r[1] for r in rows}, key=lambda q: int(q[1:]))


def fetch(raw):
    out = f"{raw}/api"
    os.makedirs(out, exist_ok=True)
    ids = qids()
    batches = [ids[i:i + 50] for i in range(0, len(ids), 50)]
    print(f"{len(ids)} items, {len(batches)} requests", flush=True)
    first = True
    for n, chunk in enumerate(batches, 1):
        path = f"{out}/labels-{n:04d}.json"
        if os.path.exists(path):
            continue
        for attempt in range(4):
            if not first:
                time.sleep(GAP if attempt == 0 else 60 * attempt)
            first = False
            cmd = ["curl", "-sS", "-G", API, "-A", UA, "-o", path + ".part", "-w", "%{http_code}", "--max-time", "60",
                   "--data-urlencode", "action=wbgetentities", "--data-urlencode", "ids=" + "|".join(chunk),
                   "--data-urlencode", "props=labels", "--data-urlencode", "languages=ms",
                   "--data-urlencode", "format=json", "--data-urlencode", "maxlag=5"]
            code = subprocess.run(cmd, capture_output=True, text=True, check=False).stdout.strip()
            try:
                d = json.load(open(path + ".part", encoding="utf-8"))
            except Exception:
                d = {}
            if "entities" in d:
                d["asked"] = chunk
                json.dump(d, open(path, "w", encoding="utf-8"), ensure_ascii=False)
                os.unlink(path + ".part")
                print(f"{path} {code} ok", flush=True)
                break
            print(f"{path} {code} again", flush=True)
        else:
            sys.exit(f"{path}: no answer after four tries; run fetch again to resume")


def snapshot(raw):
    lines = {}
    asked = set()
    for path in sorted(glob.glob(f"{raw}/api/labels-*.json")):
        day = datetime.datetime.fromtimestamp(os.path.getmtime(path), datetime.timezone.utc).date().isoformat()
        d = json.load(open(path, encoding="utf-8"))
        for qid in d["asked"]:
            asked.add(qid)
            entity = d["entities"].get(qid, {})
            if "redirects" in entity:
                entity = d["entities"].get(entity["redirects"]["to"], {})
            label = entity.get("labels", {}).get("ms", {}).get("value", "")
            if label:
                if "\t" in label or "\n" in label:
                    sys.exit(f"{qid}: a label holds a tab or a line break: {label!r}")
                lines[qid] = f"{qid}\t{label}\t{day}"
    missing = [q for q in qids() if q not in asked]
    if missing:
        sys.exit(f"{len(missing)} items have no answer yet (first {missing[0]}); run fetch again")
    with open(SNAPSHOT, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(HEADER)
        fh.write("qid\tms\tfetched\n")
        fh.write("".join(lines[q] + "\n" for q in sorted(lines, key=lambda q: int(q[1:]))))
    print(f"wrote {len(lines)} Malay labels of {len(asked)} items to {SNAPSHOT}", file=sys.stderr)


if __name__ == "__main__":
    if len(sys.argv) != 3 or sys.argv[1] not in ("fetch", "snapshot"):
        sys.exit(__doc__)
    (fetch if sys.argv[1] == "fetch" else snapshot)(sys.argv[2])
