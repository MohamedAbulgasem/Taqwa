#!/usr/bin/env python3
"""Convert GeoNames cities15000 into the compact CSVs Taqwa bundles.

Sources (CC BY 4.0): https://download.geonames.org/export/dump/
  - cities15000.zip        city records
  - admin1CodesASCII.txt   admin1 (region) code -> readable name
  - countryInfo.txt        ISO country code -> readable name
  - alternateNamesV2.zip   geonameId -> city name in other languages

  - tools/city-names-wikidata.tsv   Wikidata's Persian and Hindi labels (CC0), a snapshot
    tools/fetch-city-wikidata.py fetches; this script never fetches them itself
  - tools/city-names-wikidata-ms.tsv   Wikidata's Malay labels (CC0) of the same items, a snapshot
    tools/fetch-city-wikidata-ms.py fetches

Output:
  - cities.csv          id,name,region,country,countryCode,lat,lon,timezone
  - city-names-<l>.csv  id,name  for each of ar, id, ur, bn, tr, fr from GeoNames' alternate
                        names, and fa, hi and ms from the Wikidata snapshots (WIKIDATA_LANGS)
  - city-other-names.csv  language,id,name  the other names a city is found by, from OTHER_NAMES

`id` is the GeoNames geonameId, the stable key the name files join on.

Comma handling: commas are stripped from the name/region/country fields when
writing, so the output CSV can be parsed with a naive split(","). This keeps
the Kotlin-side parser trivial and avoids needing quote-aware CSV parsing on
either end.

alternateNamesV2.txt is ~780 MB uncompressed, so it is streamed a line at a
time and only rows in one of the six languages, for a city that is actually
bundled, are kept. Pass a local alternateNamesV2.zip (or the already
uncompressed .txt) as the first argument to skip the 190 MB download:

    tools/build-city-db.py [path/to/alternateNamesV2.zip|.txt]

The Persian, Hindi and Malay files alone can be rewritten from the bundled cities.csv and the snapshot,
with nothing downloaded:

    tools/build-city-db.py --wikidata-only

The Urdu file alone can be written again from itself, after a change to the Urdu letters' rule (urdu_name) or to
NAME_FIXES["ur"], also with nothing downloaded:

    tools/build-city-db.py --urdu-only

The other names a city is found by (OTHER_NAMES), the same way, after a change to them:

    tools/build-city-db.py --other-only
"""
import csv, io, math, os, re, string, sys, tempfile, unicodedata, urllib.request, zipfile

BASE = "https://download.geonames.org/export/dump/"
CITIES_URL = BASE + "cities15000.zip"
ADMIN1_URL = BASE + "admin1CodesASCII.txt"
COUNTRY_URL = BASE + "countryInfo.txt"
ALTNAMES_URL = BASE + "alternateNamesV2.zip"
OUT_DIR = "shared/src/commonMain/composeResources/files"
OUT = OUT_DIR + "/cities.csv"
LANGS = ["ar", "id", "ur", "bn", "tr", "fr"]

# GeoNames rows the bundle leaves out, by geonameId, each with its reason. A city the app lists is a
# place people pick to get their prayer times, so a row whose point is not its town's is worse than
# no row: the times shown are another place's. Put a row back only once GeoNames (or the owner) has
# its true point. Every id here is also a row of WithdrawnCities (shared/.../city/WithdrawnCities.kt)
# with the point it had, so a phone that picked the row before is asked for its place again;
# WithdrawnCitiesTest holds the two lists together.
DROPPED = {
    # "Batang, Central Java" (Kab. Batang's town) stands in GeoNames at -6.4846, 110.7083, which is in Kab.
    # Jepara, 12.7 km from Jepara's own point and inside its Kemenag circle: the app showed Jepara's table
    # under Batang's name (the audit of 12 Nov 2026, finding F4; ruling R212; RegistryCitiesTest holds every
    # Indonesian city on a Kemenag table to that table's own kab/kota).
    "1649881": "Batang, Central Java, Indonesia: GeoNames' point is in Kab. Jepara",
}

# Names GeoNames has wrong in a language, or lacks there, by language and geonameId. Its alternate names
# are kept by many hands, and a city can carry an old Ottoman form, a misspelling, the English name left
# untranslated, its country's own name, or a Wikipedia title with the state or country after a comma, none
# of them marked historic and none beaten by a preferred name, so the pick below keeps them; and a city
# with no name in a language (Singapore in Turkish, Indonesian, Urdu and Bengali) shows the English one.
# The app shows these names in its city search and on Prayer, and the website titles its city pages with
# them, city then country (Algiers' Arabic page read the country's name twice), and names the other cities
# on each language's index by them: a name override in site/cities.tsv is a finding to fix here. Each name
# below was checked on 25 Nov 2026 against the city's Wikidata label and Wikipedia title in that language
# and is one of them (a title less the state or country it adds), unless a comment above the name says
# what else it rests on. It wins over GeoNames' choice, so a rebuild writes the same names;
# CityNamesBundleTest pins them. A fix is written as it stands, so it must have no ASCII comma: the script
# checks that before it downloads anything. The Persian, Hindi and Malay fixes (5 December 2026) put the website's 73
# cities' names in the app, where the website had a better one than the Wikidata label WIKIDATA_LANGS takes (the
# fawiki or hiwiki title, or the label less its qualifier) or the app had none, and add Dushanbe, whose own item
# carries no GeoNames id; each was read that day from the labels and titles its comment names.
# A second pass the same day adds the fawiki or hiwiki title, less what a bracket or comma adds, where the label
# adds a word for a city or a town the city's name does not have (PLACE_WORDS) or gives two forms with a slash,
# and the title is the bare name.
NAME_FIXES = {
    "ar": {
        "89055": "البيضاء",  # Al Bayḑā’: GeoNames had قرية البيضاء
        "89570": "زاخو",  # Zaxo: GeoNames had Zākhū
        "90026": "طوز خورماتو",  # Ţūz Khūrmātū: GeoNames had Ţūzkhūrmātū
        "95788": "هيت",  # Hīt: GeoNames had Hīt
        "101554": "تاروت",  # Tārūt: GeoNames had Tārūt
        "107304": "بريدة",  # Buraydah: GeoNames had بُرَيدَة
        "109223": "المدينة المنورة",  # Madinah: GeoNames had المدينة
        # Afif: GeoNames had ‘Afīf. Wikidata's item with its GeoNames id is the governorate's (محافظة عفيف);
        # its alias عفيف is the city's name, as the same item's Urdu label writes it.
        "110250": "عفيف",
        "163915": "صوران",  # Şūrān: GeoNames had Şūrān
        "165060": "صافيتا",  # Şāfītā: GeoNames had Şāfītā
        "172082": "أعزاز",  # I‘zāz: GeoNames had A‘zāz
        "248299": "ماحص",  # Māḩiş: GeoNames had Māḩiş
        "250090": "الزرقاء",  # Zarqa: GeoNames had زرقاء
        "267008": "صور",  # Tyre: GeoNames had Şūr
        "281715": "صوريف",  # Surif City: GeoNames had Şūrīf
        # Sur, Oman: GeoNames had Şūr. Wikidata's Arabic label and title are the wilayat's, ولاية صور, with no
        # alias: this is that label less ولاية, and the item's Urdu label. Tyre is صور too, told apart by
        # country.
        "286245": "صور",
        # Sohar: GeoNames had Aş Şuḩār. Wikidata's Arabic label and title are the wilayat's, ولاية صحار; its
        # alias صحار, the city's name and the item's Urdu label, is stored with invisible direction marks, left
        # out here.
        "286282": "صحار",
        "287830": "عبري",  # ‘Ibrī: GeoNames had ‘Ibrī
        "292672": "الشارقة",  # Sharjah: GeoNames had إمارة الشارقة
        "293253": "يافا",  # Jaffa: GeoNames had Yāffā
        # Gaziantep: GeoNames had its old name alone, as do Wikidata's label عين تاب and arwiki's title
        # عنتاب; arwiki redirects غازي عنتاب to the city, and the province is ولاية غازي عين تاب.
        "314830": "غازي عنتاب",
        "347236": "طوخ",  # Ţūkh: GeoNames had Ţūkh
        "357039": "فايد",  # Fāyīd: GeoNames had Fā’id
        "359678": "الطور",  # El-Tor: GeoNames had Aţ Ţūr
        "359796": "السويس",  # Suez: GeoNames had سويس
        "360761": "المنصورة",  # Al Mansurah: GeoNames had منصورة
        "932035": "تياتيانينغ",  # Teyateyaneng: GeoNames had تيايتيانeng
        "1622786": "ماكاسار",  # Makassar: GeoNames had no Arabic name
        "1655078": "موانج إكساي",  # Muang Xay: GeoNames had مواng ساي
        "1655123": "فونسافان",  # Muang Phônsavan: GeoNames had مواng فونسافان
        "1735106": "جورج تاون",  # George Town, Penang: misspelt
        "2210554": "سرت",  # Sirte: GeoNames had شعبية سرت
        "2219905": "الخمس",  # Al Khums: GeoNames had المرقب
        # Tunis: GeoNames had the country's name, as Wikidata's label does; Wikidata gives تونس العاصمة as an
        # alias and arwiki redirects it to the city; for Algiers below the same form is the label.
        "2464470": "تونس العاصمة",
        "2507480": "الجزائر العاصمة",  # Algiers: GeoNames had the country's name
        "2538475": "الرباط",  # Rabat: GeoNames had رباط
        "3353383": "روندو",  # Rundu: GeoNames had رونdu
        "6167865": "تورنتو",  # Toronto: GeoNames had تورونتو
    },
    "bn": {
        "250090": "জারকা",  # Zarqa: GeoNames had no Bengali name
        "306571": "কোনিয়া",  # Konya: GeoNames had no Bengali name
        "347497": "তান্তা",  # Tanta: GeoNames had no Bengali name
        "358619": "সাইদ বন্দর",  # Port Said: GeoNames had no Bengali name
        "359783": "আসিউত",  # Assiut: GeoNames had no Bengali name
        "359792": "আসওয়ান",  # Aswān: GeoNames had no Bengali name
        "359796": "সুয়েজ",  # Suez: GeoNames had no Bengali name
        "360502": "লাক্সর",  # Luxor: GeoNames had no Bengali name
        "360761": "মনসুরা",  # Al Mansurah: GeoNames had no Bengali name
        "360995": "গিজা",  # Giza: GeoNames had no Bengali name
        "1007311": "ডারবান",  # Durban: GeoNames had no Bengali name
        "1185092": "ঠাকুরগাঁও",  # Thākurgaon: GeoNames had Thākurgaon
        "1185095": "টেকনাফ",  # Teknāf: GeoNames had Teknāf
        "1185141": "পঞ্চগড়",  # Panchagarh: GeoNames had Panchagarh
        "1185148": "পটিয়া",  # Patiya: GeoNames had Patiya
        "1185149": "পার্বতীপুর",  # Parbatipur: GeoNames had Parbatipur
        "1185160": "নাগেশ্বরী",  # Nageswari: GeoNames had Nageswari
        "1185167": "মোড়লগঞ্জ",  # Morrelgonj: GeoNames had Morrelgonj
        "1185173": "মঠবাড়িয়া",  # Mathba: GeoNames had Mathba
        "1185181": "লালমনিরহাট",  # Lalmonirhat: GeoNames had Lalmanirhat
        "1185191": "কুষ্টিয়া",  # Kushtia: GeoNames had Kushtia
        "1185199": "কালিগঞ্জ",  # Kālīganj: GeoNames had Kālīganj
        "1185204": "ঝিকরগাছা",  # Jhingergācha: GeoNames had Jhikargāchha
        "1185206": "জয়পুরহাট",  # Joypur Hāt: GeoNames had Joypur Hāt
        "1185239": "শরণখোলা",  # Sarankhola: GeoNames had Sarankhola
        "1185247": "চিলমারী",  # Chilmāri: GeoNames had Chilmāri
        "1185251": "লালমোহন",  # Lālmohan: GeoNames had Lālmohan
        "1185260": "অভয়নগর",  # Bhātpāra Abhaynagar: GeoNames had Bhātpāra Abhaynagar
        "1185262": "ভেড়ামারা",  # Bherāmāra: GeoNames had Bherāmāra
        "1185270": "বান্দরবান",  # Bāndarban: GeoNames had Bāndarban
        "1185272": "কালিয়া",  # Kālia: GeoNames had Kālia
        "1189638": "রাউজান",  # Raojān: GeoNames had Raojān
        "1203878": "দোহাজারী",  # Dohazāri: GeoNames had Dohazāri
        "1210565": "বোরহানউদ্দিন",  # Burhānuddin: GeoNames had Burhānuddin
        "1214520": "মেদান",  # Medan: GeoNames had no Bengali name
        "1215502": "বান্দা আচেহ",  # Banda Aceh: GeoNames had no Bengali name
        "1275004": "কলকাতা",  # Kolkata: GeoNames had Kolkata
        "1336133": "সাতকানিয়া",  # Sātkania: GeoNames had Sātkania
        "1336134": "কক্সবাজার",  # Cox’s Bāzār: GeoNames had Cox’s Bāzār
        "1336135": "খুলনা",  # Khulna: GeoNames had Khulna
        "1336139": "রাঙ্গামাটি",  # Rangamati: GeoNames had Rāngāmāti
        "1336140": "যশোর",  # Jessore: GeoNames had Jessore
        "1337240": "চাঁপাইনবাবগঞ্জ",  # Nawābganj: GeoNames had Nawābganj
        "1462681": "মানিকছড়ি",  # Manikchari: GeoNames had Mānikchhari
        "1477498": "ভান্ডারিয়া",  # Bhāndāria: GeoNames had Bhāndāria
        "1621177": "যোগ্যকার্তা",  # Yogyakarta: GeoNames had no Bengali name
        "1622786": "মাকাসার",  # Makassar: GeoNames had no Bengali name
        "1625822": "সুরাবায়া",  # Surabaya: GeoNames had no Bengali name
        "1627896": "সেমারাং",  # Semarang: GeoNames had no Bengali name
        "1633070": "পালেমবাং",  # Palembang: GeoNames had no Bengali name
        "1650357": "বানদুং",  # Bandung: GeoNames had no Bengali name
        "1880252": "সিঙ্গাপুর",  # Singapore: GeoNames had no Bengali name
        "2464470": "তিউনিস",  # Tunis: GeoNames had no Bengali name
        "2803138": "আন্টভের্প",  # Antwerp: GeoNames had no Bengali name
        "3143244": "অসলো",  # Oslo: misspelt
        "6075357": "মিসিসগা",  # Mississauga: GeoNames had no Bengali name
        "6167865": "টরন্টো",  # Toronto: misspelt
        "7483813": "নাটোর",  # Natore: GeoNames had Nātor
    },
    "fa": {
        # Abu Ghraib: Wikidata's label (Q335021) is ابو قرایب; the label writes it with qaf, Persian writes ghayn.
        # This is fawiki's title (read 5 Dec 2026).
        "100077": "ابو غریب",
        # Rudan: Wikidata's label (Q888682) is دهبارز; the label is Dehbarez, another name for the town. This is
        # fawiki's title less what its bracket adds (read 5 Dec 2026).
        "120351": "رودان",
        # Hashtgerd: Wikidata's label (Q720668) is مهستان, Mehestan's name, its new town; this is fawiki's title (read
        # 5 Dec 2026).
        "131691": "هشتگرد",
        # Bushehr: Wikidata's label (Q158928) is بندر بوشهر, "the port of Bushehr"; this is fawiki's title (read 5 Dec
        # 2026).
        "139817": "بوشهر",
        # Egkomi: Wikidata's label (Q1343280) is توزلا, Tuzla's name, the Turkish one; this is fawiki's title (read 5
        # Dec 2026).
        "146638": "انکومی",
        # Astara: Wikidata's label (Q266896) is شهر آستارا, "the city of Astara"; this is fawiki's title less what its
        # bracket adds (read 5 Dec 2026).
        "148445": "آستارا",
        # Shirvan (Azerbaijan): Wikidata's label (Q241116) is شیروان, the name of Shirvan in Iran; this is fawiki's
        # title less its bracket (read 5 Dec 2026).
        "148565": "شروان",
        # Zarqa: Wikidata's label (Q148062) is زرقاء; this is fawiki's title less its bracket, as the website named it.
        "250090": "زرقا",
        # Dubai: Wikidata's label (Q612) is شهر دبی; this is fawiki's title, as the website named it.
        "292223": "دبی",
        # Ajman: Wikidata's label (Q530171) is شهر عجمان, "the city of Ajman"; this is fawiki's title (read 5 Dec
        # 2026).
        "292932": "عجمان",
        # Gaziantep: Wikidata's label (Q93338) is غازی عینتاب; this is fawiki's title, as the website named it.
        "314830": "غازی آنتپ",
        # Ismailia: Wikidata's label (Q217156) is شهر اسماعیلیه, "the city of Ismailia"; this is fawiki's title less
        # what its bracket adds (read 5 Dec 2026).
        "361055": "اسماعیلیه",
        # Lviv: Wikidata's label (Q36036) is لووف; the label is Lvov, the Russian form; the title is the Ukrainian
        # one. This is fawiki's title (read 5 Dec 2026).
        "702550": "لویو",
        # Haripur: Wikidata's label (Q520821) is هاپور, Hapur's name; this is fawiki's title less its bracket (read 5
        # Dec 2026).
        "1177107": "هری‌پور",
        # Chattogram: the city's own item (Q376749), matched by its English name (the snapshot's second match), has
        # the label شهرستان چیتاگونگ, which names its county (shahrestan). This is fawiki's title (read 5 Dec 2026).
        "1205733": "چیتاگرام",
        # Banda Aceh: Wikidata's label (Q5779) is باندا آسه; this is fawiki's title, as the website named it.
        "1215502": "باندا آچه",
        # Bokhtar: Wikidata's label (Q648567) is قرغان‌تپه; the label is Qurghonteppa, its former name. This is
        # fawiki's title less what its bracket adds (read 5 Dec 2026).
        "1220747": "باختر",
        # Dushanbe: the only item with its GeoNames id has no label; the city's own item (Q9365) is labelled so,
        # and fawiki titles it دوشنبه (تاجیکستان).
        "1221874": "دوشنبه",
        # Lucknow: the city's own item (Q47916), matched by its English name (the snapshot's second match), has the
        # label لکھنو, which is written with the Urdu heh (do-chashmi). This is fawiki's title (read 5 Dec 2026).
        "1264733": "لکنو",
        # Khajuraho Group of Monuments: Wikidata's label (Q167298) is مجموعه آثار تاریخی خاجوراهو; the label names the
        # monuments; the town is Khajuraho. This is the town's own item (Q178948), whose fawiki title it is (read 5
        # Dec 2026).
        "1267154": "خاجوراهو",
        # Ghaziabad: Wikidata's label (Q207098) is قاضی‌آباد; the label is Qazi-abad (judge), the name is Ghazi. This
        # is fawiki's title (read 5 Dec 2026).
        "1271308": "غازی‌آباد",
        # Etawah: Wikidata's label (Q878237) is اتاوا, Ottawa's Persian name; this is fawiki's title (read 5 Dec
        # 2026).
        "1271987": "اتاوه",
        # Mumbai: Wikidata's label (Q1156) is بمبئی/مومبای, two forms; this is fawiki's title, the first of them (read
        # 5 Dec 2026).
        "1275339": "بمبئی",
        # Prayagraj: Wikidata's label (Q162442) is الله‌آباد; the label is Allahabad, its former name. This is
        # fawiki's title (read 5 Dec 2026).
        "1278994": "پریاگراج",
        # Dharan: Wikidata's label (Q8254) is داران, Daran's name, a town in Iran; this is fawiki's title less its
        # bracket (read 5 Dec 2026).
        "1283460": "دران",
        # Taunggyi: Wikidata's label (Q1075566) is تانجی, Tanji's name, a town in the Gambia; this is fawiki's title
        # (read 5 Dec 2026).
        "1293960": "تاونجی",
        # Istiqlol: Wikidata's label (Q2391218) is تباشر; the label is Taboshar, its former name. This is fawiki's
        # title less what its bracket adds (read 5 Dec 2026).
        "1514829": "استقلال",
        # Buston: Wikidata's label (Q2997217) is چکلاو; the label is Chkalov, its former name. This is fawiki's title
        # less what its bracket adds (read 5 Dec 2026).
        "1538311": "بوستان",
        # Makassar: the items with its GeoNames id give no name here; the city's own item (Q14634) is labelled so
        # and fawiki titles it so.
        "1622786": "ماکاسار",
        # Palembang: Wikidata's label (Q8131) is پالم‌بانگ; this is fawiki's title, as the website named it.
        "1633070": "پالمبانگ",
        # Bandung: the items with its GeoNames id give no name here; the city's own item (Q10389) is labelled so
        # and fawiki titles it so.
        "1650357": "باندونگ",
        # Caloocan: the city's own item (Q1478), matched by its English name (the snapshot's second match), has the
        # label کلوکلن, which reads Kalokalan. This is fawiki's title (read 5 Dec 2026).
        "1720151": "کالوکان",
        # Klang: Wikidata's label (Q856003) is کلانگ سیتی, "Klang City"; this is fawiki's title less what its bracket
        # adds (read 5 Dec 2026).
        "1732905": "کلانگ",
        # George Town: Wikidata's label (Q61092) is جرج تاون پنانگ; this is fawiki's title less its bracket, as the website named it.
        "1735106": "جرج تاون",
        # Chuzhou: Wikidata's label (Q114045) is چاجوا; the label reads Chajua. This is fawiki's title (read 5 Dec
        # 2026).
        "1814757": "چوژوو",
        # Chongqing: the city's own item (Q11725), matched by its English name (the snapshot's second match), has the
        # label چونگ‌کینگ, which reads Chong-king, the pinyin q read as k. This is fawiki's title (read 5 Dec 2026).
        "1814906": "چونگ‌چینگ",
        # Chinju: Wikidata's label (Q42144) is جینگجو; the label reads Jingju. This is fawiki's title less what its
        # bracket adds (read 5 Dec 2026).
        "1846052": "جینجو",
        # Nagoya: the city's own item (Q11751), matched by its English name (the snapshot's second match), has the
        # label ناگویا، آیچی, which adds its prefecture after a comma. This is fawiki's title (read 5 Dec 2026).
        "1856057": "ناگویا",
        # Singapore: the items with its GeoNames id give no name here; the city's own item (Q334) is labelled so
        # and fawiki titles it so.
        "1880252": "سنگاپور",
        # Yanji: Wikidata's label (Q713362) is یانگژی; the label reads Yangzhi. This is fawiki's title (read 5 Dec
        # 2026).
        "2033467": "یانجی",
        # Madang: Wikidata's label (Q586673) is شهر مادانگ, "the city of Madang"; this is fawiki's title less what its
        # bracket adds (read 5 Dec 2026).
        "2091996": "مادانگ",
        # Rosso: Wikidata's label (Q861580) is روسو, Roseau's name; this is fawiki's title (read 5 Dec 2026).
        "2376898": "روصو",
        # Tangier: the items with its GeoNames id give no name here; the city's own item (Q126148) is labelled so
        # and fawiki titles it so.
        "2530335": "طنجه",
        # Islington: Wikidata's label (Q125163) is ایزلینتن; the label leaves out its g. This is fawiki's title (read
        # 5 Dec 2026).
        "2646003": "ایزلینگتون",
        # Gothenburg: Wikidata's label (Q25287) is یوتبری; the label is the Swedish Goteborg; the title is the English
        # name. This is fawiki's title (read 5 Dec 2026).
        "2711537": "گوتنبرگ",
        # Brussels: GeoNames' item (Q239) is the municipality, labelled شهر بروکسل; the Capital Region's item (Q240)
        # writes بروکسل, as fawiki titles it, as the Indonesian and Urdu fixes above take Q240's name.
        "2800866": "بروکسل",
        # Antwerp: the items with its GeoNames id give no name here; the city's own item (Q12892) is labelled so
        # and fawiki titles it so.
        "2803138": "آنتورپ",
        # Pest: Wikidata's label (Q210205) is شهر پست, "the city of Pest"; this is fawiki's title less what its
        # bracket adds (read 5 Dec 2026).
        "3046446": "پشت",
        # Reynosa: Wikidata's label (Q738303) is رینوسا تامائولیپاس; the label and the title add the state,
        # Tamaulipas. This is fawiki's title less the state (read 5 Dec 2026).
        "3520339": "رینوسا",
        # Cali: the city's own item (Q51103), matched by its English name (the snapshot's second match), has the label
        # کالی (شهر), which adds city in brackets. This is fawiki's title less what its bracket adds (read 5 Dec
        # 2026).
        "3687925": "کالی",
        # Lake Butler: Wikidata's label (Q2211304) is لیک باتلر اورنج کانتی, "with its county after it"; this is
        # fawiki's title less what its comma adds (read 5 Dec 2026).
        "4161178": "لیک باتلر",
        # Fairmont: Wikidata's label (Q2001693) is فرمونت, Fremont's name; this is fawiki's title less its bracket
        # (read 5 Dec 2026).
        "4805404": "فرمانت",
        # Brookline: Wikidata's label (Q49142) is بروکلین, Brooklyn's name; this is fawiki's title less its bracket
        # (read 5 Dec 2026).
        "4931482": "بروکلاین",
        # Detroit: Wikidata's label (Q12439) is میشیگان; the label is Michigan's name. This is fawiki's title (read 5
        # Dec 2026).
        "4990729": "دیترویت",
        # Shahr-e Sadra: Wikidata's label (Q4521363) is شهر جدید صدرا; the label adds new (jadid). This is fawiki's
        # title less what its bracket adds (read 5 Dec 2026).
        "6653052": "صدرا",
        # Al Qarara: Wikidata's label (Q1814845) is قراره, the name of Guerara in Algeria; this is fawiki's title
        # (read 5 Dec 2026).
        "6967865": "القرارا",
        # Midway: Wikidata's label (Q6843231) is میدوی سانتا رزا کانتی, "with its county after it"; this is fawiki's
        # title less what its comma adds (read 5 Dec 2026).
        "7315234": "میدوی",
        # South Tangerang: Wikidata's label (Q10128) is جنوب تانگرنگ; the label puts south first as a noun (jonub);
        # the title is the Persian form. This is fawiki's title (read 5 Dec 2026).
        "8581443": "تانگرانگ جنوبی",
    },
    "fr": {
        "359783": "Assiout",  # Assiut: GeoNames had no French name
        "1736376": "Kota Bharu",  # GeoNames had the variant Kota Bahru
    },
    "hi": {
        # Tabuk: Wikidata's label (Q244232) is तबुक, सऊदी अरब, the city less what follows its comma; hiwiki has no article.
        "101628": "तबुक",
        # Buraydah: Wikidata's label (Q259253) is बुरैदह; this is hiwiki's title, as the website named it.
        "107304": "बुरैदाह",
        # Diyarbakır: Wikidata's label (Q83387) is दियारबाकुर; this is hiwiki's title, as the website named it.
        "316541": "दियारबाकिर",
        # Mansoura: Wikidata's label (Q223587) is मंसूरा, लाहौर, the city less what follows its comma; hiwiki has no article.
        "360761": "मंसूरा",
        # Johannesburg: Wikidata's label (Q34647) is जोहानिसबर्ग; this is hiwiki's title, as the website named it.
        "993800": "जोहान्सबर्ग",
        # Durban: Wikidata's label (Q5468) is डर्बन; this is hiwiki's title, as the website named it.
        "1007311": "डरबन",
        # Sylhet: Wikidata's label (Q466221) is सिलेट नगर निगम, "Sylhet City Corporation"; this is hiwiki's title
        # (read 5 Dec 2026).
        "1185099": "सिलहट",
        # Medan: Wikidata's label (Q5972) is मेदन; this is hiwiki's title, as the website named it.
        "1214520": "मेदान",
        # Dushanbe: the only item with its GeoNames id has no label; the city's own item (Q9365) is labelled so,
        # and hiwiki titles it so.
        "1221874": "दुशान्बे",
        # Vaniyambadi: Wikidata's label (Q282212) is वाणीयमबाड़ी; the label misspells it. This is hiwiki's title (read
        # 5 Dec 2026).
        "1253437": "वानियामबाड़ी",
        # Valsad: Wikidata's label (Q302654) is बलसर; the label is Bulsar, its former name. This is hiwiki's title
        # (read 5 Dec 2026).
        "1253468": "वलसाड",
        # Srisailam: Wikidata's label (Q2269015) is श्रीशैल; the label leaves out its m. This is hiwiki's title (read
        # 5 Dec 2026).
        "1255621": "श्रीशैलम",
        # Sirkazhi: Wikidata's label (Q1278427) is शियाली; the label is Shiyali, its former name. This is hiwiki's
        # title (read 5 Dec 2026).
        "1256075": "सीरकाड़ी",
        # Sangamner: Wikidata's label (Q2466083) is संगमनेर तालुक; the label adds taluk. This is hiwiki's title (read
        # 5 Dec 2026).
        "1257436": "संगमनेर",
        # Sanawad: Wikidata's label (Q2465668) is शनाबाद; the label reads Shanabad. This is hiwiki's title (read 5 Dec
        # 2026).
        "1257481": "सनावद",
        # Saugor (Sagar): Wikidata's label (Q1006355) is सागर शहर, "Sagar city"; this is hiwiki's title less what its
        # comma adds (read 5 Dec 2026).
        "1257845": "सागर",
        # Sadri: Wikidata's label (Q2551307) is सादडी; the label leaves out the nukta. This is hiwiki's title (read 5
        # Dec 2026).
        "1257865": "सादड़ी",
        # Rameswaram: Wikidata's label (Q1435144) is रामेश्वरम तीर्थ; the label adds tirth and the title adds shahar;
        # both are its name and a word. This is the name both the label and hiwiki's title (रामेश्वरम शहर) begin with
        # (read 5 Dec 2026).
        "1258698": "रामेश्वरम",
        # Pindwara: Wikidata's label (Q2718702) is पिन्डवाडा; the label leaves out the nukta. This is hiwiki's title
        # (read 5 Dec 2026).
        "1259638": "पिण्डवाड़ा",
        # Panna: Wikidata's label (Q593695) is पन्ना मध्य प्रदेश, "with its state after it"; this is hiwiki's title
        # less what its comma adds (read 5 Dec 2026).
        "1260454": "पन्ना",
        # Nawalgarh: Wikidata's label (Q2233964) is नवलगढ; the label leaves out the nukta. This is hiwiki's title
        # (read 5 Dec 2026).
        "1261613": "नवलगढ़",
        # Moirang: Wikidata's label (Q2625382) is मैराङ; the label reads Mairang. This is hiwiki's title (read 5 Dec
        # 2026).
        "1262863": "मोइरांग",
        # Mahemdavad: Wikidata's label (Q2233469) is माहेमदावाड़; the label ends in a retroflex d. This is hiwiki's
        # title (read 5 Dec 2026).
        "1264398": "महेमदावाद",
        # Lar: Wikidata's label (Q3827036) is लार रोड; the label is Lar Road, its railway station. This is hiwiki's
        # title less what its comma adds (read 5 Dec 2026).
        "1265053": "लार",
        # Kozhikode: Wikidata's label (Q28729) is कोष़िक्कोड; the label carries a nukta on its sh. This is hiwiki's
        # title (read 5 Dec 2026).
        "1265873": "कोड़िकोड",
        # Kotma: Wikidata's label (Q2240936) is बिजुरि; the label is Bijuri, another town. This is hiwiki's title
        # (read 5 Dec 2026).
        "1265964": "कोतमा",
        # Khajuraho Group of Monuments: Wikidata's label (Q167298) is खजुराहो स्मारकों का समूह; the label translates
        # the monuments' name; the town is Khajuraho. This is the town's own item (Q178948), whose hiwiki title it is
        # (read 5 Dec 2026).
        "1267154": "खजुराहो",
        # Jugsalai: Wikidata's label (Q2558165) is जुगसलाई जमशेदपुर; the label adds Jamshedpur. This is hiwiki's title
        # (read 5 Dec 2026).
        "1268799": "जुगसलाई",
        # Hindaun: Wikidata's label (Q1709662) is हिण्डौन सिटी, "Hindaun City"; this is hiwiki's title (read 5 Dec
        # 2026).
        "1270090": "हिण्डौन",
        # Gubbi: Wikidata's label (Q559413) is गुबबि; the label is misspelt (no virama). This is hiwiki's title (read
        # 5 Dec 2026).
        "1270824": "गुब्बी",
        # Farrukhnagar: Wikidata's label (Q1525398) is शादनगर; the label is Shadnagar. This is hiwiki's title (read 5
        # Dec 2026).
        "1271940": "फारूकनगर",
        # Devgarh: Wikidata's label (Q1007981) is देवगढ; the label leaves out the nukta of its last letter. This is
        # hiwiki's title less what its comma adds (read 5 Dec 2026).
        "1273098": "देवगढ़",
        # Medininagar: Wikidata's label (Q936464) is डाल्टेनगंज; the label is Daltonganj, its former name. This is
        # hiwiki's title (read 5 Dec 2026).
        "1273626": "मेदिनीनगर",
        # Bolpur: Wikidata's label (Q858304) is बोलपुर पश्चिम बंगाल; the label adds its state. This is hiwiki's title
        # less what its comma adds (read 5 Dec 2026).
        "1275346": "बोलपुर",
        # Beohari: Wikidata's label (Q2314377) is बेओहरी हिन्दी; the label adds the word Hindi. This is hiwiki's title
        # (read 5 Dec 2026).
        "1276455": "ब्योहरी",
        # Bahjoi: Wikidata's label (Q632831) is बहज़ोई; the label writes z for its j. This is hiwiki's title (read 5
        # Dec 2026).
        "1277808": "बहजोई",
        # Aurangabad: Wikidata's label (Q200713) is संभाजीनगर; the label is Sambhajinagar, not its English name. This
        # is hiwiki's title less what its comma adds (read 5 Dec 2026).
        "1278149": "औरंगाबाद",
        # Amarpur: Wikidata's label (Q1609229) is अमरपुर प्रखण्ड; the label adds block (prakhand). This is hiwiki's
        # title less what its comma adds (read 5 Dec 2026).
        "1278895": "अमरपुर",
        # Patan (Lalitpur): Wikidata's label (Q6647) is ललितपुर, the name of Lalitpur in India; the city's English
        # name is Patan; this is hiwiki's title (read 5 Dec 2026).
        "1282931": "पाटन",
        # Bhimdatta: Wikidata's label (Q1447167) is महेन्द्रनगर; the label is Mahendranagar, its former name. This is
        # hiwiki's title (read 5 Dec 2026).
        "1283095": "भीमदत्त",
        # Makassar: Wikidata's label (Q14634) is माकास्सार; this is hiwiki's title, as the website named it.
        "1622786": "मकास्सर",
        # Bandung: the items with its GeoNames id give no name here; the city's own item (Q10389) is labelled so
        # and hiwiki titles it so.
        "1650357": "बानदुंग",
        # Bandar Seri Begawan: Wikidata's label (Q9279) is बंदर सेरी बेगावान; this is hiwiki's title, as the website named it.
        "1820906": "बंदर सेरी बेगवान",
        # Singapore: the items with its GeoNames id give no name here; the city's own item (Q334) is labelled so
        # and hiwiki titles it so.
        "1880252": "सिंगापुर",
        # Bangui: Wikidata's label (Q3832) is बांगी, the name of Bangi in Malaysia; this is hiwiki's title (read 5 Dec
        # 2026).
        "2389853": "बैंगुई",
        # Tangier: the items with its GeoNames id give no name here; the city's own item (Q126148) is labelled so
        # and hiwiki titles it so.
        "2530335": "टैंजियर",
        # Marrakesh: Wikidata's label (Q101625) is मर्राकेश; this is hiwiki's title, as the website named it.
        "2542997": "मराकेश",
        # Brussels: GeoNames' item (Q239) is the municipality, labelled ब्रसेल्स; the Capital Region's item (Q240)
        # writes ब्रुसेल्स, as hiwiki titles it, as the Indonesian and Urdu fixes above take Q240's name.
        "2800866": "ब्रुसेल्स",
        # Cape Town: Wikidata's label (Q5465) is केप टाउन; this is hiwiki's title, as the website named it.
        "3369157": "केपटाउन",
        # Toronto: Wikidata's label (Q172) is टोरण्टो; this is hiwiki's title, as the website named it.
        "6167865": "टोरोंटो",
        # Saidpur: Wikidata's label (Q3347049) is सय्यदपुर शहर, "Saidpur city"; this is hiwiki's title (read 5 Dec
        # 2026).
        "6545349": "सैदपुर",
        # Bethnal Green: Wikidata's label (Q124204) is ग्लोब टाउन, "Globe Town, a part of it"; this is hiwiki's title
        # (read 5 Dec 2026).
        "6690989": "बेथनल ग्रीन",
        # Gadag-Betageri: Wikidata's label (Q522115) is गडग; the label leaves out Betageri. This is hiwiki's title
        # (read 5 Dec 2026).
        "8740017": "गदग-बेटगेरी",
    },
    "id": {
        "359783": "Asyut",  # Assiut: GeoNames had no Indonesian name
        "1214520": "Medan",  # Medan: GeoNames had Kota Medan
        "1215502": "Banda Aceh",  # Banda Aceh: GeoNames had Kota Banda Aceh
        "1621177": "Yogyakarta",  # Yogyakarta: GeoNames had Daerah Istimewa Yogyakarta
        "1622786": "Makassar",  # Makassar: GeoNames had Kota Makassar
        "1625822": "Surabaya",  # Surabaya: GeoNames had Kota Surabaya
        "1627896": "Semarang",  # Semarang: GeoNames had Kota Semarang
        "1633070": "Palembang",  # Palembang: GeoNames had Kota Palembang
        "1650357": "Bandung",  # Bandung: GeoNames had Kota Bandung
        "1735106": "George Town",  # George Town, Penang: GeoNames had the variant Georgetown
        "1880252": "Singapura",  # Singapore: GeoNames had no Indonesian name
        # Brussels: GeoNames had Brusel. Brussel is idwiki's title on the Capital Region's item (Q240); the
        # city's own item (Q239) is labelled Kota Brussel.
        "2800866": "Brussel",
    },
    "tr": {
        "107304": "Büreyde",  # Buraydah: GeoNames had Burayda
        "250090": "Zerka",  # Zarqa: GeoNames had no Turkish name
        "359783": "Asyut",  # Assiut: GeoNames had no Turkish name
        "360995": "Gize",  # Giza: GeoNames had no Turkish name
        "1642911": "Cakarta",  # Jakarta: GeoNames had Jakarta
        "1880252": "Singapur",  # Singapore: GeoNames had no Turkish name
        "2467454": "Sefakus",  # Sfax: GeoNames had Safakes
        "2553604": "Kazablanka",  # Casablanca: GeoNames had the Ottoman form
        "2561668": "Agadir",  # GeoNames had ğ for its g
        "2803138": "Anvers",  # Antwerp: GeoNames had the English name
    },
    "ur": {
        "101628": "تبوک",  # Tabuk: GeoNames had ", Saudi Arabia" after it
        # Djibouti the city: GeoNames had "region", and Wikidata's label is the country's name; urwiki
        # titles it جبوتی (شہر) and redirects جبوتی شہر there, "city" as in تونس شہر and الجزائر شہر.
        "223817": "جبوتی شہر",
        "250090": "زرقاء",  # Zarqa: GeoNames had no Urdu name
        "286245": "صور",  # Sur: GeoNames had صور، عمان
        "286621": "صلالہ",  # Salalah: GeoNames had سلالہ, with س, which urwiki gives to a village in Iran
        "347497": "طنطا",  # Tanta: GeoNames had no Urdu name
        "358619": "پورٹ سعید",  # Port Said: GeoNames had no Urdu name
        "359783": "اسیوط",  # Assiut: GeoNames had no Urdu name
        "360761": "منصورہ",  # Al Mansurah: GeoNames had no Urdu name
        "360995": "جیزہ",  # Giza: GeoNames had no Urdu name
        "932035": "تئیاتئیانگ",  # Teyateyaneng: GeoNames had تیاتیانeng
        "1214520": "مدان",  # Medan: GeoNames had no Urdu name
        "1215502": "باندا آچے",  # Banda Aceh: GeoNames had no Urdu name
        "1273294": "دہلی",  # Delhi: GeoNames had پرانی دہلی
        "1621177": "یوگیاکارتا",  # Yogyakarta: GeoNames had no Urdu name
        "1622786": "ماکاسار",  # Makassar: GeoNames had no Urdu name
        "1625822": "سورابایا",  # Surabaya: GeoNames had no Urdu name
        "1627896": "سیمارانگ",  # Semarang: GeoNames had no Urdu name
        "1735106": "جارج ٹاؤن",  # George Town: GeoNames had ", Penang" after it
        "1880252": "سنگاپور",  # Singapore: GeoNames had no Urdu name
        "2210247": "طرابلس",  # Tripoli: GeoNames had ", Libya" after it
        "2219905": "خمس",  # Al Khums: GeoNames had ", Libya" after it
        "2530335": "طنجہ",  # Tangier: GeoNames had the English name in Urdu letters
        # Brussels: GeoNames had no Urdu name. urwiki's title and the label on the Capital Region's item (Q240),
        # as Indonesian's Brussel; the city's own item (Q239) writes برسلز شہر, "the City of Brussels".
        "2800866": "برسلز",
        # Antwerp: GeoNames had the Arabic spelling, with ت and ب for ٹ and پ; urwiki's title (Wikidata's label
        # splits it, اینٹ ورپن).
        "2803138": "اینٹورپن",
        # Atlanta: GeoNames had ", Georgia" after it, as Wikidata's label does; urwiki's title is bare.
        "4180439": "اٹلانٹا",
        # Philadelphia: GeoNames had ", Pennsylvania" after it; urwiki's title without the state (Wikidata's
        # label spells it فلاڈلفیا).
        "4560349": "فلاڈیلفیا",
        "4990510": "ڈئربورن",  # Dearborn: GeoNames had ", Michigan" after it
        # From here on: decided on 22 December 2026 by how Urdu writes the name, with nothing fetched, so no Wikidata label
        # or Wikipedia title was read. They rest on Urdu's own spelling, on the city's Arabic or Hindi name in the
        # app's files and on common usage, and wait for a native reader. The letter rule (urdu_name) has already put right
        # every name that one letter decides; these are the ones it cannot.
        # Arabic names that end in a taa marbuta, which Urdu writes as a he: قسطنطینہ, عنابہ, جیزہ.
        "170017": "حماہ",  # Hama: GeoNames had حماة
        "173334": "القنیطرہ",  # Quneitra: GeoNames had القنيطرة
        "173811": "الحسکہ",  # Al Hasakah: GeoNames had الحسكة
        "2477461": "تبسہ",  # Tebessa: GeoNames had تبسة
        "2479536": "سکیکدہ",  # Skikda: GeoNames had سكيكدة
        "2485801": "ورقلہ",  # Ouargla: GeoNames had ورقلة
        "2486690": "المسیلہ",  # M'Sila: GeoNames had المسيلة
        "2491889": "خنشلہ",  # Khenchela: GeoNames had خنشلة
        # The wrong one of Urdu's two he's, after a consonant that can stand before either. In Orhei the r and the h are
        # two sounds, as in its Hindi name ओरहेई; Abha and Sabha are Arabic, أبها and سبها, whose he is always the plain
        # one; and the four Indian names have a breathed consonant in Hindi: माधोपुर, सेंधवा, सेवढ़ा, भैंसदेही.
        "110690": "ابہا",  # Abha: GeoNames had ابھا
        "617638": "اورہیئ",  # Orhei: GeoNames had اورھیئ
        "1256828": "سیوندھا",  # Seondha: GeoNames had سیوندہا
        "1256854": "سیندھوا",  # Sendhwa: GeoNames had سیندہوا
        "1256949": "سوائی مادھوپور",  # Sawai Madhopur: GeoNames had مادہوپور
        "1276265": "بھاینسدیہی",  # Bhainsdehi: GeoNames had بہاینسدیہی
        "2212775": "سبہا",  # Sabha: GeoNames had سبھا
        # Another alphabet's letters, which no one letter of Urdu's stands for.
        "148942": "وواوا",  # Vwawa: GeoNames had it half in Devanagari, ووावا
        "1162959": "عمرکوٹ",  # Umarkot: GeoNames had the Sindhi امرڪوٽ, the town's older name
        "1182122": "بونی",  # Buni: GeoNames had Bunī
        "5554072": "جونیاؤ",  # Juneau: GeoNames had a zero-width non-joiner in it, which nobody types
        # Another city's name: Bahawalpur's, 166 km away, which has it below.
        "1183883": "بہاولنگر",  # Bahawalnagar: GeoNames had بہاولپور
        # Two of India's 50 largest here, spelt with a dental d where Hindi has a retroflex one, वड़ोदरा and डोंबिवली: neither was
        # found by its usual name.
        "1253573": "وڈودرا",  # Vadodara: GeoNames had وادودارا
        "1272423": "ڈومبیولی",  # Dombivali: GeoNames had دومبیولی
        # Cities among the 50 largest here of Pakistan, then of India, that GeoNames has no Urdu name for, so nobody who typed
        # one in Urdu found it. The other Sahiwal in Punjab (1166547) is left without one on purpose: the list puts it before
        # the city of that name, 163 km away, and two rows both reading ساہیوال could not be told apart.
        "1163965": "ٹنڈو الہ یار",  # Tando Allahyar
        "1166652": "صادق آباد",  # Sadiqabad
        "1168718": "اوکاڑہ",  # Okara
        "1169116": "نواب شاہ",  # Nawabshah
        "1172128": "لاڑکانہ",  # Larkana
        "1174625": "قصور",  # Kasur
        "1175088": "کامونکی",  # Kamoke
        "1175748": "چک جھمرہ",  # Chak Jhumra
        "1177384": "حافظ آباد",  # Hafizabad
        "1180281": "ڈیرہ اسماعیل خان",  # Dera Ismail Khan
        "1182092": "بورے والا",  # Burewala
        "1183105": "بٹگرام",  # Battagram
        "1183880": "بہاولپور",  # Bahawalpur
        "1184370": "عارف والا",  # Arifwala
        "1185056": "ایبٹ آباد",  # Abbottabad
        "11785389": "واہ کینٹ",  # Wah Cantt
        "1253133": "ویرار",  # Virar
        "1255364": "سورت",  # Surat
        "1258847": "راجکوٹ",  # Rajkot
        "1264728": "لدھیانہ",  # Ludhiana
        "1267995": "کانپور",  # Kanpur
        "1268295": "کلیان",  # Kalyan
        "1271951": "فرید آباد",  # Faridabad
    },
    # Malay: the eleven names the website's 73 cities carry in site/cities.tsv that are not the English name, each
    # checked on 4 December 2026 against the city's Wikidata label and Wikipedia title (Kaherah, Iskandariah and Singapura
    # are Malay's own names; the rest write the English name without GeoNames' marks or in Malay's spelling). They
    # win over the snapshot, and the snapshot's rule leaves out a label that differs from the English name by marks
    # alone (WIKIDATA_LANGS), so the four marks-only ones are here by hand.
    "ms": {
        "107304": "Buraidah",  # Buraydah
        "107968": "Taif",  # Ta’if
        "286621": "Salalah",  # Şālālah
        "311046": "Izmir",  # İzmir
        "359783": "Asyut",  # Assiut
        "359792": "Aswan",  # Aswān
        "360630": "Kaherah",  # Cairo
        "360761": "Mansoura",  # Al Mansurah
        "361058": "Iskandariah",  # Alexandria
        "1880252": "Singapura",  # Singapore
        "2530335": "Tanjah",  # Tangier
    },
}

# Other names a city is found by in the app's search, by language and geonameId, kept by hand. The app never shows one: a
# search that reaches a city by it lists the city as always, under its own name (CityRepository.search), and nothing else
# reads them, not the website, the watch or the nearest city. The names under "en" work whichever language the app is in,
# as the list's English names do; those of another language only while the app is in it.
#
# A name belongs here when people type it and it is neither the city's name in cities.csv nor its name in the language:
# another spelling in wide use (Mecca, Jiddah), the name on the local signs, in its own letters where they are Latin
# (München, Den Haag), a former official name still in use (Bombay, Kiev), a short one (Pindi, NYC), the island or the
# valley people name a town by (Penang, Swat), and, in the other scripts, the second spelling a reader types. Not here: a
# nickname, a name of history only, and a name by which one side of a dispute denies the other's; in doubt it is left out.
# Nor the well-known name of a place that no row stands at: King Faisal Military City is at Khamis Mushait, the row of that
# name 1,174 km from it, and who took the row would have another place's prayer times.
# A city with no name in a language may have it here: its row still shows the English one, until a native reader has read
# the name and it goes to NAME_FIXES, which the app shows.
#
# check_other_names and CityOtherNamesBundleTest hold the rules: three letters at least, no comma, no name twice in a
# language, and none that the search already reads as its own city's. Nor is a name here that another city of the same country
# is listed under, unless its own city is far larger, five times nearer the top of the list or more: Baroda is Vadodara, but
# Yafa is the town in Galilee and not Jaffa. And typing a city's name never puts another city above it by a name of this
# table, unless that one is far larger. So a name that begins with the whole name of another city (Penang, with Pen's in
# Maharashtra) stands after its own city's: "George Town (Penang)". The search reads it as a later word there: it finds George
# Town all the same, below any city whose name starts with what was typed.
#
# After a change here, write the file again: tools/build-city-db.py --other-only. The names are of 22 December 2026, each held
# that day against the city's names in Wikidata and the article the spelling leads to on Wikipedia; one in seven stands in
# neither, a transliteration or a second spelling the writer knew. No native reader has been over them.
OTHER_NAMES = {
    "en": {
        # Found whichever language the app is in: an English or Latin-letter spelling in wide use, the name on the local signs, a
        # former name people still use, a short one.
        # Saudi Arabia.
        "104515": ["Mecca", "Mekka", "Mekkah", "Makkah al Mukarramah", "Makkah Mukarramah"],  # Makkah
        "109223": ["Medina", "Al Madinah al Munawwarah", "Madinah Munawwarah"],  # Madinah
        "105343": ["Jiddah"],  # Jeddah
        "108410": ["Ar Riyadh", "Al Riyadh", "Riad"],  # Riyadh
        "110336": ["Ad Dammam", "Al Dammam"],  # Dammam
        "107304": ["Buraidah"],  # Buraydah
        "107968": ["At Taif", "Al Taif"],  # Ta’if
        "105072": ["Khamis Mushayt"],  # Khamis Mushait
        "109571": ["Al Hofuf", "Al Ahsa", "Al Hasa"],  # Al Hufūf: the oasis people name the city by
        "106297": ["Hafr al Batin"],  # Hafar Al-Batin
        "107991": ["Thoqbah", "Al Thuqbah"],  # Thuqbah
        "109435": ["Al Jubail", "Jubail"],  # Al Jubayl
        "101732": ["Unayzah", "Onaizah"],  # Unaizah
        "109323": ["Al Khobar", "Al Khubar"],  # Khobar
        "107781": ["Al Zulfi"],  # Az Zulfī
        "105299": ["Jazan", "Gizan"],  # Jizan
        "108648": ["Al Qurayyat"],  # Qurayyat
        "110325": ["Al Dawadmi", "Dawadmi"],  # Ad Dawādimī
        "101554": ["Tarout"],  # Tārūt
        "108435": ["Al Rass"],  # Ar Rass
        "102318": ["Sayhāt (Saihat)"],  # Sayhāt
        "110312": ["Al Diriyah"],  # Ad Dir‘īyah
        "101631": ["Tabarjal"],  # Ţubarjal
        "101516": ["Taima"],  # Taymā’
        "107312": ["Buqayq"],  # Abqaiq
        "102451": ["Samtah"],  # Şāmitah
        "106909": ["Dhuba"],  # Duba
        "108617": ["Al Namas"],  # An Nimas
        "109878": ["Al Bukairiyah"],  # Al Bukayrīyah
        # The Gulf.
        "292968": ["Abu Dabi"],  # Abu Dhabi
        "292672": ["Ash Shariqah"],  # Sharjah
        "292913": ["Al Ayn"],  # Al Ain City
        "292261": ["Deira"],  # Dayrah
        "291074": ["Ras al Khaymah", "RAK"],  # Ras Al Khaimah
        "11524601": ["Jabal Ali"],  # Jebel Ali
        "292878": ["Al Fujairah", "Al Fujayrah"],  # Fujairah
        "290594": ["Umm al Qaywayn", "UAQ"],  # Umm Al Quwain City
        "291696": ["Khor Fakkan"],  # Khawr Fakkān
        "8057551": ["Khalifa City"],  # Khalifah A City
        "13118447": ["MBZ City"],  # Mohammed Bin Zayed City
        "385024": ["Al Satwa"],  # As Saţwah
        "291775": ["Jumeirah"],  # Jumayrā
        "291061": ["Al Rashidiya"],  # Ar Rāshidīyah
        "8226485": ["Naif"],  # Nāyf
        "8201275": ["Hor Al Anz"],  # Hawr al ‘Anz
        "290030": ["Ad Dawhah"],  # Doha
        "289888": ["Al Rayyan"],  # Ar Rayyān
        "289847": ["Al Daayen"],  # Az̧ Z̧a‘āyin
        "289523": ["Umm Salal Mohammed"],  # Umm Şalāl Muḩammad
        "289962": ["Al Khor"],  # Al Khawr
        "411820": ["Al Sadd"],  # As Sadd
        "285629": ["Hawally"],  # Ḩawallī
        "285704": ["Salmiyah", "Al Salmiyah"],  # As Sālimīyah
        "285811": ["Fahaheel", "Al Fahaheel"],  # Al Faḩāḩīl
        "285726": ["Al Rumaithiya"],  # Ar Rumaythīyah
        "285778": ["Al Mangaf"],  # Al Manqaf
        "285782": ["Mahboula"],  # Al Mahbūlah
        "412800": ["Sabah Al Salem"],  # Şabāḩ as Sālim
        "285603": ["South Surra"],  # Janūb as Surrah
        "290340": ["Al Manamah", "Manamah"],  # Manama
        "290247": ["Hamad Town"],  # Madīnat Ḩamad
        "385038": ["Riffa", "Al Riffa"],  # Ar Rifā‘
        "290187": ["Madīnat ‘Īsá (Isa Town)"],  # Madīnat ‘Īsá
        "290215": ["Jidhafs"],  # Jidd Ḩafş
        "287286": ["Masqat", "Maskat"],  # Muscat
        "288967": ["As Sib", "Al Seeb"],  # Seeb
        "288764": ["Bausher", "Bawshar (Bousher)"],  # Bawshar
        "289011": ["Ar Rustaq", "Al Rustaq"],  # Rustaq
        "286282": ["Suhar"],  # Sohar
        "288955": ["Al Suwaiq"],  # As Suwayq
        "289317": ["Buraimi", "Al Buraimi"],  # Al Buraymī
        "286839": ["Quriyat"],  # Qurayyāt
        "70225": ["Taizz"],  # Taiz
        "79415": ["Hodeidah", "Al Hodeidah"],  # Al Ḩudaydah
        "78754": ["Al Mukalla"],  # Mukalla
        "71334": ["Saadah"],  # Sa'dah
        "73560": ["Lahj"],  # Laḩij
        "78751": ["Mokha", "Al Mukha"],  # Mocha
        # Iraq.
        "98182": ["Bagdad"],  # Baghdad
        "99072": ["Al Mawsil"],  # Mosul
        "95446": ["Arbil", "Irbil", "Hewler", "Hawler"],  # Erbil: Kurdish Hewlêr
        "99532": ["Al Basrah"],  # Basrah
        "94824": ["Kerbala"],  # Karbala
        "94787": ["Karkuk", "Kerkuk"],  # Kirkuk
        "100077": ["Abu Ghraib"],  # Abū Ghurayb
        "98463": ["Sulaimaniyah", "Suleimaniyah", "As Sulaymaniyah", "Slemani", "Sulaymaniyah (Silemani)"],  # Sulaymaniyah
        "98854": ["An Nasiriyah"],  # Nasiriyah
        "98860": ["An Najaf", "Al Najaf", "Najaf Ashraf"],  # Najaf
        "96994": ["Duhok", "Dohuk", "Dahuk"],  # Dihok
        "99762": ["Ad Diwaniyah"],  # Al Diwaniyah
        "99131": ["Kut"],  # Al-Kut
        "95005": ["Kalar"],  # Kelar
        "98717": ["Ar Ramadi", "Al Ramadi"],  # Ramadi
        "97783": ["Baiji"],  # Bayjī
        "99062": ["Muqdadiyah", "Al Muqdadiyah"],  # Al Miqdādīyah
        "98530": ["Al Samawah"],  # As Samawah
        "98245": ["Zubair", "Al Zubair", "Az Zubair"],  # Az Zubayr
        "90026": ["Tuz Khormato"],  # Ţūz Khūrmātū
        "99135": ["Al Kufah", "Kufah"],  # Kufa
        "89570": ["Zakho"],  # Zaxo
        "92615": ["Qaladiza"],  # Qeładizê
        "94220": ["Koy Sanjaq", "Koya"],  # Koysinceq
        "445694": ["Akre"],  # 'Ākra
        "96833": ["Khabat"],  # Xebat
        "92430": ["Qaraqosh"],  # Al-Hamdaniya
        "384945": ["Darbandikhan"],  # Derbendîxan
        "448149": ["Shingal"],  # Sinjār
        # Syria, Jordan and Lebanon.
        "170063": ["Halab"],  # Aleppo
        "170654": ["Dimashq", "Ash Sham"],  # Damascus: the name Syrians use
        "169577": ["Hims"],  # Homs
        "173576": ["Lattakia", "Al Ladhiqiyah"],  # Latakia
        "172955": ["Al Raqqah", "Rakka"],  # Ar Raqqah
        "163345": ["Tartous"],  # Ţarţūs
        "173811": ["Hasakeh", "Al Hasakeh", "Hassakeh"],  # Al Ḩasakah
        "170794": ["Dayr az Zawr", "Deir al Zour"],  # Deir ez-Zor
        "173377": ["Qamishlo", "Al Qāmishlī (Kamishli)"],  # Al Qāmishlī
        "169389": ["Idleb", "Edlib"],  # Idlib
        "170592": ["Douma"],  # Dūmā
        "166716": ["Al Yarmouk"],  # al-Yarmūk
        "167357": ["Menbij"],  # Manbij
        "170905": ["Daraa", "Dar‘ā (Deraa)"],  # Dar‘ā
        "164947": ["As Salamīyah (Salamieh)"],  # As Salamīyah
        "172374": ["Al Thawrah"],  # Al-Tabqa
        "170892": ["Daraya"],  # Dārayyā
        "172082": ["Azaz"],  # I‘zāz
        "169304": ["Jableh"],  # Jablah
        "172408": ["Sweida", "Suweida", "Al Suwayda"],  # As-Suwayda
        "174448": ["Ālbū Kamāl (Abu Kamal)"],  # Ālbū Kamāl
        "173480": ["Al Mayadeen"],  # Al Mayādīn
        "163808": ["Palmyra", "Tadmor"],  # Tadmur
        "172256": ["Kobani", "Kobane", "Ain al Arab"],  # ‘Ayn al ‘Arab
        "174186": ["Efrin"],  # ‘Afrīn
        "171830": ["Banias"],  # Bāniyās
        "169023": ["Jisr al Shughur"],  # Jisr ash Shughūr
        "250090": ["Az Zarqa", "Al Zarqa"],  # Zarqa
        "7838895": ["Rusaifa", "Ar Rusayfah"],  # Russeifa
        "250336": ["Al Ramtha"],  # Ar Ramthā
        "13286467": ["Sweileh"],  # Ṣuwayliḥ
        "250258": ["Al Salt"],  # As Salţ
        "250774": ["Al Aqabah"],  # Aqaba
        "250582": ["Al Mafraq"],  # Mafraq
        "248875": ["Jerash"],  # Jarash
        "250198": ["Al Tafilah"],  # Aţ Ţafīlah
        "6946409": ["Kerak", "Al Karak"],  # Karak City
        "246013": ["Wadi al Seer"],  # Wādī as Sīr
        "250799": ["Ajloun"],  # ‘Ajlūn
        "250718": ["Fuheis"],  # Al Fuḩayş
        "276781": ["Beyrouth"],  # Beirut
        "266826": ["Trablous"],  # Tripoli
        "268064": ["Sayda", "Sidon (Saida)"],  # Sidon
        "267008": ["Tyre (Sour)"],  # Tyre
        "278913": ["Nabatieh"],  # Nabatîyé et Tahta
        "266045": ["Zahleh"],  # Zahlé
        "277130": ["Baalbeck"],  # Baalbek
        "273675": ["Arsal"],  # Aarsâl
        "273203": ["Jbeil"],  # Byblos
        # Jerusalem, Palestine and Israel.
        "281184": ["Al Quds", "Quds", "Bayt al Maqdis", "Baitul Maqdis", "Baitul Muqaddas", "Jeruzalem"],  # Jerusalem
        "281133": ["Gaza City", "Ghazzah", "Ghaza"],  # Gaza
        "281124": ["Khan Younis"],  # Khān Yūnis
        "281129": ["Jabalia", "Jabaliya"],  # Jabālyā
        "285066": ["Al Khalil", "Al Khaleel"],  # Hebron
        "281141": ["Deir al Balah", "Deir el Balah"],  # Dayr al Balaḩ
        "281145": ["Beit Lahia", "Beit Lahiya"],  # Bayt Lāhyā
        "281577": ["Tulkarem"],  # Ţūlkarm
        "285108": ["Al Bireh"],  # Al Bīrah
        "281146": ["Beit Hanoun"],  # Bayt Ḩānūn
        "281109": ["Nuseirat", "Al Nuseirat"],  # An Nuşayrāt
        "281161": ["Bureij", "Al Bureij"],  # Al Burayj
        "283506": ["Jenin"],  # Janīn
        "281148": ["Bani Suheila"],  # Banī Suhaylā
        "284315": ["Bayt Lahm", "Beit Lahm"],  # Bethlehem
        "284335": ["Beit Hanina"],  # Bayt Ḩanīnā
        "283806": ["Halhoul"],  # Ḩalḩūl
        "284899": ["Ariha"],  # Jericho
        "285111": ["Al Eizariya"],  # Al ‘Ayzarīyah
        "284324": ["Beit Jala"],  # Bayt Jālā
        "281818": ["Shuafat"],  # Shu‘fāţ
        "293397": ["Tel Aviv-Yafo"],  # Tel Aviv
        "294801": ["Hayfa"],  # Haifa
        "293703": ["Rishon LeZion"],  # Rishon LeTsiyyon
        "293918": ["Petah Tikva"],  # Petaẖ Tiqva
        "295530": ["Beer Sheva", "Bir as Saba"],  # Beersheba
        "293253": ["Yafo"],  # Jaffa
        "295620": ["Asqalan"],  # Ashkelon
        "294098": ["An Nasirah", "Al Nasirah"],  # Nazareth
        "294421": ["Al Lidd", "Lydda"],  # Lod
        "293768": ["Ramleh", "Ar Ramlah"],  # Ramla
        "293286": ["Umm al Fahm"],  # Umm el Faḥm
        "295721": ["Akko", "Akka"],  # Acre
        "293100": ["Safad", "Tzfat"],  # Safed
        "293322": ["Tabariyya"],  # Tiberias
        "295130": ["Tayibe", "Taibe"],  # Eṭ Ṭaiyiba
        "293539": ["Shefa-Amr", "Shfaram"],  # Shefar‘am
        "293655": ["Sakhneen"],  # Sakhnīn
        "295571": ["Baqa al Gharbiyye"],  # Bāqa el Gharbīya
        "295127": ["Tira"],  # Eṭ Ṭīra
        "294604": ["Kafr Qasem", "Kfar Qasim"],  # Kafr Qāsim
        "294610": ["Kfar Kanna"],  # Kafr Kannā
        "295365": ["Daliyat el Carmel"],  # Daliyat al Karmel
        "293825": ["Kiryat Shmona"],  # Qiryat Shmona
        # Egypt.
        "360630": ["Al Qahirah", "El Qahira", "Kairo"],  # Cairo
        "361058": ["Al Iskandariyah", "El Iskandariya"],  # Alexandria
        "360995": ["Al Jizah", "El Giza", "Gizeh"],  # Giza
        "349076": ["Shubra El Kheima", "Shoubra El Kheima"],  # Shubrā al Khaymah
        "358619": ["Bur Said"],  # Port Said
        "359796": ["As Suways", "El Suweis"],  # Suez
        "353225": ["Nasr City"],  # Madīnat an Naşr
        "360761": ["El Mansoura", "Al Mansoura"],  # Al Mansurah
        "360829": ["El Mahalla El Kubra"],  # Al Maḩallah al Kubrá
        "359783": ["Asyut", "Assyout"],  # Assiut
        "361320": ["Faiyum", "Fayoum", "El Fayoum", "Al Fayoum"],  # Al Fayyum
        "360890": ["El Khosous"],  # Al Khuşūş
        "355449": ["Isna"],  # Esna
        "359493": ["Az Zaqaziq", "El Zagazig"],  # Zagazig
        "361055": ["Al Ismailiyah", "Ismailiyah"],  # Ismailia
        "360502": ["Al Uqsur", "El Uqsor"],  # Luxor
        "359792": ["Assuan", "Assouan"],  # Aswān
        "353219": ["6 October City", "Sixth of October City"],  # 6th of October City
        "356436": ["Hadayek El Kobba"],  # Ḩadā’iq al Qubbah
        "358448": ["Damanhour"],  # Damanhur
        "358048": ["Dumyat", "Domiat"],  # Damietta
        "350203": ["Rashid"],  # Rosetta
        "360686": ["Al Minya", "El Minya"],  # Minya
        "359173": ["Bani Sweif", "Banī Suwayf (Beni Suef)"],  # Banī Suwayf
        "349158": ["Shebin El Kom", "Shibin El Kom"],  # Shibīn al Kawm
        "347796": ["Suhaj"],  # Sohag
        "350550": ["Qena"],  # Qina
        "353229": ["10th of Ramadan City", "Tenth of Ramadan City"],  # Al ‘Āshir min Ramaḑān
        "355795": ["Helwan"],  # Ḩalwān
        "361291": ["Al Ghardaqah"],  # Hurghada
        "361546": ["Al Arish", "El Arish"],  # Arīsh
        "354502": ["Kafr El Sheikh"],  # Kafr ash Shaykh
        "358840": ["Belbeis", "Bilbays"],  # Bilbeis
        "359280": ["Benha"],  # Banhā
        "355628": ["Edku"],  # Idkū
        "352733": ["Marsa Matrouh", "Matrouh", "Marsá Maţrūḩ (Mersa Matruh)"],  # Marsá Maţrūḩ
        "350789": ["Qalyoub"],  # Qalyub
        "361179": ["El Hawamdeya"],  # Al Ḩawāmidīyah
        "355026": ["Jirja"],  # Girga
        "358108": ["Desouk"],  # Disūq
        "12451089": ["El Obour", "Al Obour", "Al-'Ubūr (Obour City)"],  # Al-'Ubūr
        "353492": ["Kerdasa"],  # Kirdāsah
        "358821": ["Belqas"],  # Bilqās
        "354775": ["Kafr El Dawwar"],  # Kafr ad Dawwār
        "360754": ["El Manzala"],  # Al Manzalah
        "352354": ["Menouf"],  # Munūf
        "359815": ["El Senbellawein"],  # As Sinbillāwayn
        "346030": ["Zifta"],  # Zefta
        "358269": ["Dairut"],  # Dayrūţ
        "12640364": ["Sheikh Zayed City", "El Sheikh Zayed"],  # Ash-Shaykh Zāyid
        "7799998": ["Shorouk City"],  # El Shorouk
        "349340": ["Sharm ash Shaykh"],  # Sharm el-Sheikh
        "12640357": ["El Kharga", "Kharga"],  # Al-Khārijah
        "347863": ["Siwa Oasis"],  # Sīwah
        # Libya.
        "2210247": ["Tarabulus", "Trablus"],  # Tripoli
        "88319": ["Banghazi", "Bengasi"],  # Benghazi
        "2214846": ["Misurata"],  # Misratah
        "2208485": ["Zlitan"],  # Zliten
        "2219905": ["Khoms", "Al Khoms"],  # Al Khums
        "2218970": ["Al Zawiya", "Zawia"],  # Az Zāwīyah
        "2216349": ["Janzour"],  # Janzūr
        "2212775": ["Sebha"],  # Sabha
        "81302": ["Tubruq", "Tobruq"],  # Tobruk
        "89113": ["Ajdabiyah", "Agedabia"],  # Ajdabiya
        "2219701": ["Al Ajilat"],  # Al Ajaylat
        "89055": ["Al Baida", "Al Beida", "El Beida", "Beida"],  # Al Bayḑā’
        "2210554": ["Sirte (Surt)"],  # Sirte
        "87205": ["Derna"],  # Darnah
        "2210394": ["Tajoura"],  # Tājūrā’
        "2212771": ["Sabratha"],  # Şabrātah
        "2210560": ["Sorman"],  # Şurmān
        "12687313": ["Msallata"],  # Msalātah
        "2210221": ["Tarhouna"],  # Tarhuna
        "88962": ["Kufra", "Al Kufrah"],  # Al Jawf: the oasis people name the city by
        "2218840": ["Beni Walid"],  # Bani Walid
        "2217362": ["Gharian"],  # Gharyan
        "2208425": ["Zwarah"],  # Zuwarah
        "2219235": ["Awbari"],  # Ubari
        "2218963": ["Az Zintan", "Al Zintan"],  # Zintan
        "2215210": ["Brega", "Marsa al Brega"],  # Al Burayqah
        "2214603": ["Murzuq"],  # Murzuk
        "7602388": ["Shahat"],  # Shahhat
        "2208791": ["Yefren"],  # Yafran
        "2216645": ["Houn"],  # Hūn
        "88380": ["Zueitina"],  # Az Zuwaytīnah
        # Algeria, Tunisia and Mauritania.
        "2507480": ["Alger", "Al Jazair", "El Djazair"],  # Algiers
        "2485926": ["Wahran"],  # Oran
        "2501152": ["Qacentina", "Constantine (Qusantinah)"],  # Constantine
        "2475687": ["Tilimsan"],  # Tlemcen
        "2497411": ["Oued Souf"],  # El Oued
        "2503701": ["Borj Bou Arreridj", "BBA"],  # Bordj Bou Arreridj
        "2483668": ["Ghilizane"],  # Relizane
        "2490098": ["Mouaskar", "Muaskar"],  # Mascara
        "2475744": ["Tizi Wezzu"],  # Tizi Ouzou
        "2505329": ["Bgayet"],  # Béjaïa
        "2502385": ["Boussaada"],  # Bou Saâda
        "2485801": ["Wargla"],  # Ouargla
        "2478216": ["Tamanrasset"],  # Tamanghasset
        "2464470": ["Tounes"],  # Tunis
        "2467454": ["Safaqis"],  # Sfax
        "2464915": ["Soussa"],  # Sousse
        "2464960": ["La Soukra"],  # Sukrah
        "2473449": ["Al Qayrawan", "Qairawan"],  # Kairouan
        "2472706": ["Bizerta", "Banzart"],  # Bizerte
        "2473247": ["Ariana"],  # Aryanah
        "2468369": ["Qabis"],  # Gabès
        "7870240": ["Raoued"],  # Rawad
        "2470384": ["Djerba", "Jerba"],  # Houmt Souk: the island people name its main town by
        "2473634": ["Le Kef", "Al Kaf"],  # El Kef
        # Morocco and the Sahara.
        "2553604": ["Dar el Beida", "Ad Dar al Bayda"],  # Casablanca
        "2548885": ["Fez"],  # Fes
        "2530335": ["Tanger", "Tanja"],  # Tangier
        "2542997": ["Marrakech", "Marrakush"],  # Marrakesh
        "2528910": ["Tetuan"],  # Tétouan
        "2558545": ["Alhucemas"],  # Al Hoceïma
        "2537881": ["Asfi"],  # Safi
        "2543549": ["El Araich"],  # Larache
        "2548526": ["Goulimine"],  # Guelmim
        "7280528": ["Rachidia"],  # Errachidia
        "2553455": ["Chaouen"],  # Chefchaouen
        "2549979": ["El Kelaa des Sraghna", "Kelaat Sraghna"],  # El Kelaa des Srarhna
        "2548830": ["Fquih Ben Salah", "Al Fqih Ben Salah"],  # Al Fqih Ben Çalah
        "2529649": ["Taroudannt"],  # Taroudant
        "2462881": ["El Aaiun", "Al Ayoun", "Al Uyun"],  # Laayoune
        # Sudan and the Horn.
        "379252": ["Al Khartum", "Khartum"],  # Khartoum
        "365137": ["Umm Durman", "Um Durman"],  # Omdurman
        "379251": ["Khartoum Bahri", "Bahri"],  # Khartoum North
        "377039": ["Bur Sudan"],  # Port Sudan
        "379003": ["Al Ubayyid", "Al Obeid"],  # El Obeid
        "379062": ["Gedaref", "Al Gadarif", "El Gadarif"],  # Al Qadarif
        "364103": ["Wad Madani"],  # Wad Medani
        "380148": ["Ed Daein", "Al Daein"],  # El Daein
        "379555": ["Al Fashir", "Al Fasher"],  # El Fasher
        "366847": ["Sinjah"],  # Singa
        "380174": ["Ed Damazin", "Al Damazin"],  # Ad-Damazin
        "379303": ["Geneina", "El Geneina", "Al Geneina"],  # Al-Junaynah
        "367644": ["Sennar (Sinnar)"],  # Sennar
        "379149": ["Al Managil", "El Managil"],  # Al Manāqil
        "378699": ["En Nahud"],  # An Nuhūd
        "380173": ["Ed Damer"],  # Ad-Damir
        "373141": ["Kaduqli"],  # Kadugli
        "380129": ["Ed Dueim"],  # Ad Douiem
        "363417": ["Dunqulah"],  # Dongola
        "367544": ["Sawakin"],  # Suakin
        "363885": ["Wau (Waw)"],  # Wau
        "53654": ["Muqdisho", "Mogadiscio", "Xamar"],  # Mogadishu
        "64021": ["Boorama"],  # Borama
        "57289": ["Hargeisa"],  # Hargeysa
        "55671": ["Kismaayo"],  # Kismayo
        "54225": ["Merca"],  # Marka
        "64536": ["Baidoa (Baydhabo)"],  # Baidoa
        "63795": ["Burco"],  # Burao
        "58831": ["Gabiley"],  # Gebiley
        "64013": ["Bossaso", "Bosaso (Boosaaso)"],  # Bosaso
        "12212406": ["Beled Xaawo"],  # Beled Hawo
        "65785": ["Afgoye"],  # Afgooye
        "59611": ["Galkayo", "Galkacyo"],  # Gaalkacyo
        "400769": ["Las Anod"],  # Laascaanood
        "58933": ["Garowe"],  # Garoowe
        "64460": ["Beletweyne"],  # Beledweyne
        "52867": ["Qoryoley"],  # Qoryooley
        "56335": ["Jowhar"],  # Jawhar
        "56399": ["Jamame"],  # Jamaame
        "65170": ["Bardera", "Bardhere"],  # Baardheere
        "62691": ["Erigavo"],  # Ceerigaabo
        "52078": ["Zeila"],  # Saylac
        "63689": ["Bulo Burde"],  # Buulobarde
        "223817": ["Jibuti", "Jabuuti"],  # Djibouti
        "343300": ["Asmera"],  # Asmara
        "330546": ["Mitsiwa"],  # Massawa
        "343386": ["Aseb"],  # Assab
        "344979": ["Addis Abeba"],  # Addis Ababa
        "333795": ["Jigjiga"],  # Jijiga
        "336014": ["Gondar"],  # Gonder
        "331180": ["Mekelle"],  # Mek'ele
        "330186": ["Adama"],  # Nazrēt
        "343137": ["Hawassa", "Awassa"],  # Awasa
        "339219": ["Dese"],  # Dessie
        "328689": ["Shashemene"],  # Shashamane
        "339666": ["Debre Zeit"],  # Bishoftu
        "334609": ["Hosaena", "Hossana"],  # Hosa’ina
        "335035": ["Harer"],  # Harar
        "343370": ["Asella"],  # Āsela
        "7910079": ["Soddo", "Sodo (Wolaita Sodo)"],  # Sodo
        "344420": ["Axum"],  # Aksum
        "326406": ["Woldia"],  # Weldiya
        "339734": ["Debre Berhan"],  # Debre Birhan
        "338998": ["Dilla"],  # Dīla
        "334227": ["Shire"],  # Inda Silasē
        "335288": ["Ambo"],  # Hāgere Hiywet
        "921753": ["Mutsamudu"],  # Moutsamoudou
        # West and East Africa.
        "2427123": ["Njamena"],  # N'Djamena
        "2449067": ["Tombouctou", "Timbuctoo"],  # Timbuktu
        "2458589": ["Jenne"],  # Djenné
        "2246452": ["Ndar"],  # Saint-Louis
        "2411989": ["Serrekunda"],  # Serekunda
        "2325590": ["Osogbo (Oshogbo)"],  # Osogbo
        "2327735": ["Ogbomosho"],  # Ogbomoso
        "2337704": ["Ilesha"],  # Ilesa
        "2323411": ["Sagamu"],  # Shagamu
        "2323390": ["Shaki"],  # Saki
        "2325457": ["Sango Ota", "Otta"],  # Ota
        "2323090": ["Somolu"],  # Shomolu
        "160263": ["Dar es Salam"],  # Dar es Salaam
        "148730": ["Zanzibar City"],  # Zanzibar
        "1070940": ["Tananarive"],  # Antananarivo
        "1053384": ["Toamasina (Tamatave)"],  # Toamasina
        "1062663": ["Majunga"],  # Mahajanga
        "1069129": ["Diego Suarez"],  # Antsiranana
        "1055429": ["Tuléar"],  # Toliara
        # Turkey.
        "314830": ["Antep"],  # Gaziantep
        "298333": ["Urfa"],  # Şanlıurfa
        "310859": ["Maraş"],  # Kahramanmaraş
        "745028": ["Kocaeli"],  # İzmit: the province people name the city by
        "752850": ["Sakarya"],  # Adapazarı: the province people name the city by
        "323779": ["Hatay"],  # Antakya: the province people name the city by
        "304531": ["İçel"],  # Mersin: former name
        # Iran.
        "112931": ["Teheran", "Tihran"],  # Tehran
        "124665": ["Mashad", "Meshed"],  # Mashhad
        "418863": ["Esfahan", "Ispahan"],  # Isfahan
        "119208": ["Qum", "Ghom"],  # Qom
        "144448": ["Ahwaz"],  # Ahvaz
        "128234": ["Kirman"],  # Kerman
        "121801": ["Urmia", "Oroumieh", "Urumiyeh"],  # Orūmīyeh
        "132144": ["Hamedan"],  # Hamadān
        "119505": ["Ghazvin"],  # Qazvin
        "449504": ["Islamshahr"],  # Eslamshahr
        "141681": ["Bandar-e Abbas"],  # Bandar Abbas
        "418710": ["Khomeini Shahr"],  # Khomeynī Shahr
        "140044": ["Boroujerd"],  # Borūjerd
        "122285": ["Nishapur", "Neishabour"],  # Neyshābūr
        "126972": ["Khoy"],  # Khūy
        "139817": ["Bushire"],  # Bushehr
        "120695": ["Ghaemshahr"],  # Qā’em Shahr
        "141679": ["Bandar Anzali"],  # Bandar-e Anzalī
        "141663": ["Bandar Mahshahr"],  # Bandar-e Māhshahr
        # Afghanistan.
        "1138958": ["Kabol"],  # Kabul
        "1133616": ["Mazar-i-Sharif", "Mazar Sharif"],  # Mazār-e Sharīf
        "1138336": ["Qandahar"],  # Kandahār
        "1135689": ["Qunduz", "Konduz"],  # Kunduz
        "1136469": ["Khowst"],  # Khōst
        "1133453": ["Maimana"],  # Maymana
        "1123004": ["Taluqan"],  # Taloqan
        "1147242": ["Bamiyan"],  # Bāmyān
        "1130490": ["Pul-i-Khumri", "Pol-e Khomri"],  # Pul-e Khumrī
        "1125444": ["Sheberghan"],  # Shibirghān
        "1127110": ["Sar-e Pol"],  # Sar-e Pul
        "1127768": ["Aybak"],  # Aībak
        # Pakistan.
        "1166993": ["Pindi"],  # Rawalpindi
        "1179400": ["Lyallpur"],  # Faisalabad: former name, still used in Punjab
        "1165221": ["Sheikhupura"],  # Shekhupura
        "1180281": ["DI Khan"],  # Dera Ismail Khan
        "1180289": ["DG Khan"],  # Dera Ghazi Khan
        "1169116": ["Shaheed Benazirabad", "Benazirabad"],  # Nawabshah
        "1169027": ["Mirpur"],  # New Mirpur City
        "1170395": ["Swat"],  # Mingora: the valley people name the city by
        "1175088": ["Kamoki"],  # Kamoke
        "1166652": ["Sadiqabad"],  # Saddiqabad
        "1162959": ["Umerkot", "Umarkot (Amarkot)"],  # Umarkot
        "1167622": ["Qambar"],  # Kambar
        "11785389": ["Wah Cantonment"],  # Wah Cantt
        "1169145": ["Nowshera Virkan"],  # Naushahra Virkan
        "1180983": ["Farooqabad"],  # Chuhar Kana
        "1346926": ["PECHS"],  # Pakistan Employees Cooperative Housing Society
        # India.
        "1275339": ["Bombay"],  # Mumbai
        "1273294": ["Dilli"],  # Delhi
        "1277333": ["Bangalore"],  # Bengaluru
        "1279233": ["Amdavad"],  # Ahmedabad
        "1264527": ["Madras"],  # Chennai
        "1275004": ["Calcutta"],  # Kolkata
        "1259229": ["Poona"],  # Pune
        "1273865": ["Kovai"],  # Coimbatore
        "1254661": ["Thana"],  # Thāne
        "1253573": ["Baroda"],  # Vadodara
        "1261731": ["Nasik"],  # Nashik
        "1272423": ["Dombivli"],  # Dombivali
        "1253405": ["Banaras", "Benares"],  # Varanasi
        "1278994": ["Allahabad"],  # Prayagraj
        "1253102": ["Vizag", "Vishakhapatnam"],  # Visakhapatnam
        "1270396": ["Haora"],  # Howrah
        "1254388": ["Trichy"],  # Tiruchirappalli
        "1256436": ["Solapur"],  # Sholapur
        "1254348": ["Tirupur"],  # Tiruppur
        "1271476": ["Gauhati"],  # Guwahati
        "1269920": ["Hubli"],  # Hubballi
        "1262321": ["Mysore"],  # Mysuru
        "1270642": ["Gurgaon"],  # Gurugram
        "1268782": ["Jullundur"],  # Jalandhar
        "1254163": ["Trivandrum"],  # Thiruvananthapuram
        "1259425": ["Pondicherry", "Pondy"],  # Puducherry
        "1273874": ["Cochin"],  # Kochi
        "1265873": ["Calicut"],  # Kozhikode
        "1270752": ["Gulbarga"],  # Kalaburagi
        "1263780": ["Mangalore"],  # Mangaluru
        "1276533": ["Belgaum"],  # Belagavi
        "1273368": ["Davanagere"],  # Davangere
        "8629640": ["Tuticorin"],  # Thoothukudi
        "1276509": ["Bellary"],  # Ballari
        "1258932": ["Rajahmundry"],  # Rajamahendravaram
        "1279228": ["Ahmednagar"],  # Ahilyanagar
        "1259091": ["Quilon"],  # Kollam
        "1275198": ["Berhampur"],  # Brahmapur
        "1273800": ["Cuddapah"],  # Kadapa
        "1274693": ["Chandrapur"],  # Chānda
        "1275701": ["Bijapur"],  # Vijayapura
        "1256515": ["Shimoga"],  # Shivamogga
        "1254187": ["Trichur"],  # Thrissur
        "1254089": ["Tumakuru"],  # Tumkūr
        "1270022": ["Hissar"],  # Hisar
        "1277029": ["Burdwan", "Bardhaman"],  # Barddhamān
        "1254649": ["Tanjore"],  # Thanjavur
        "1276070": ["Bhatinda"],  # Bathinda
        "1257845": ["Saugor (Sagar)"],  # Saugor
        "1278985": ["Alleppey"],  # Alappuzha
        "1253993": ["Udhagamandalam"],  # Ooty
        "1262395": ["Katni"],  # Murwāra
        "1262775": ["Morbi"],  # Morvi
        "1269935": ["Hospet"],  # Hosapete
        "1274353": ["Chhapra"],  # Chāpra
        "1264637": ["Masulipatnam"],  # Machilīpatnam
        "1264389": ["Mehsana"],  # Mahesāna
        "1264407": ["Mahabubnagar"],  # Mahbūbnagar
        "1270351": ["Hardwar"],  # Haridwar
        "1277799": ["Bahraich"],  # Bahraigh
        "1277820": ["Berhampore"],  # Baharampur
        "1269910": ["Hooghly"],  # Hugli
        "1269723": ["English Bazar"],  # Malda
        "1256237": ["Simla"],  # Shimla
        "1271976": ["Faizabad"],  # Fyzābād
        "1273581": ["Danapur"],  # Dinapore
        "1275163": ["Badaun"],  # Budaun
        "1279159": ["Ajmer Sharif"],  # Ajmer
        "1260607": ["Panaji"],  # Panjim
        "1264588": ["Margao"],  # Madgaon
        "1274987": ["Cannanore"],  # Kannur
        "1260728": ["Palghat"],  # Palakkad
        "1261012": ["Osmanabad"],  # Dharashiv: former name
        "1269939": ["Hoshangabad"],  # Narmadapuram: former name
        "1271883": ["Ferozepur"],  # Firozpur
        "1274220": ["Chikkamagaluru"],  # Chikmagalūr
        "1275901": ["Bhiwandi Nizampur"],  # Bhiwandi
        "7302826": ["LB Nagar"],  # Lal Bahadur Nagar
        "1273626": ["Medininagar (Daltonganj)"],  # Medininagar
        "1256422": ["Serampore"],  # Shrīrāmpur
        # Bangladesh, Nepal and Sri Lanka.
        "1185241": ["Dacca"],  # Dhaka
        "1205733": ["Chittagong", "Chottogram"],  # Chattogram
        "1185186": ["Cumilla"],  # Comilla
        "1336140": ["Jashore"],  # Jessore
        "1337233": ["Bogura"],  # Bogra
        "1336137": ["Barisal"],  # Barishal
        "1185098": ["Tongi"],  # Tungi
        "1337240": ["Chapai Nawabganj"],  # Nawābganj
        "1195434": ["Noakhali"],  # Maijdi: the district people name the city by
        "1185166": ["Moulvibazar"],  # Maulavi Bāzār
        "1191368": ["Shariatpur"],  # Pālang
        "1196292": ["Laxmipur"],  # Lakshmīpur
        "1185116": ["Netrokona"],  # Netrakona
        "1337249": ["Kishoreganj"],  # Kishorganj
        "1185209": ["Hobiganj"],  # Habiganj
        "1185252": ["Khagrachari"],  # Khagrachhari
        "1185207": ["Ishurdi"],  # Ishwardi
        "1283240": ["Katmandu"],  # Kathmandu
        "1282931": ["Pātan (Lalitpur)"],  # Pātan
        "1238992": ["Sri Jayawardenepura Kotte"],  # Sri Jayewardenepura Kotte
        # Indonesia, Malaysia, Brunei and Singapore.
        "1622786": ["Ujung Pandang"],  # Makassar
        "1621177": ["Jogjakarta"],  # Yogyakarta
        "1625812": ["Solo"],  # Surakarta
        "1624917": ["Tanjung Karang"],  # Bandar Lampung
        "8581443": ["Tangsel"],  # South Tangerang
        "1645528": ["Denpasar (Bali)"],  # Denpasar: the island people name the city by
        "1635882": ["Lombok"],  # Mataram: the island people name the city by
        "1214204": ["Siantar"],  # Pematangsiantar
        "1734759": ["Melaka"],  # Malacca
        "1735106": ["George Town (Penang)", "George Town (Pulau Pinang)"],  # George Town: the island people name the city by
        "1732752": ["Johor Baharu"],  # Johor Bahru
        "1736376": ["Kota Baru", "Kota Baharu"],  # Kota Bharu
        "1736309": ["Alor Star"],  # Alor Setar
        "1732905": ["Kelang"],  # Klang
        "1734705": ["Kuala Trengganu"],  # Kuala Terengganu
        "10063567": ["Nusajaya"],  # Iskandar Puteri
        "1732676": ["Kuala Kubu Bharu"],  # Kuala Kubu Baharu
        "1732945": ["Cukai (Chukai)"],  # Cukai
        "1820906": ["BSB"],  # Bandar Seri Begawan
        "1880252": ["Singapura"],  # Singapore
        # The rest of Asia.
        "1298824": ["Rangoon"],  # Yangon
        "6611854": ["Naypyidaw"],  # Nay Pyi Taw
        "1308465": ["Moulmein"],  # Mawlamyine
        "1295765": ["Akyab"],  # Sittwe
        "1300466": ["Pegu"],  # Bago
        "1328421": ["Bassein"],  # Pathein
        "1609350": ["Krung Thep"],  # Bangkok
        "1608529": ["Korat"],  # Nakhon Ratchasima
        "1566083": ["Saigon", "HCMC"],  # Ho Chi Minh City
        "1715348": ["Davao City"],  # Davao
        "1679432": ["Zamboanga City"],  # Zamboanga
        "1716771": ["Cotabato City"],  # Cotabato
        "1713022": ["General Santos City", "GenSan"],  # General Santos
        "1721080": ["CDO"],  # Cagayan de Oro
        "1816670": ["Peking"],  # Beijing
        "1809858": ["Canton"],  # Guangzhou
        "1799962": ["Nanking"],  # Nanjing
        "1797929": ["Tsingtao"],  # Qingdao
        "1529102": ["Urumchi"],  # Ürümqi
        "1280849": ["Kashi", "Qeshqer"],  # Kashgar
        "1280037": ["Yarkand", "Yarkant"],  # Shache
        "1529484": ["Kumul"],  # Hami
        "1529114": ["Turfan"],  # Turpan
        "2036892": ["Huhhot"],  # Hohhot
        "1821274": ["Macao"],  # Macau
        "1850147": ["Tokio"],  # Tokyo
        "1838524": ["Pusan"],  # Busan
        "1835329": ["Taegu"],  # Daegu
        "1835235": ["Taejon"],  # Daejeon
        "1843564": ["Inchon"],  # Incheon
        "1841811": ["Kwangju"],  # Gwangju
        "2028462": ["Ulaanbaatar"],  # Ulan Bator
        # Central Asia.
        "1526384": ["Alma-Ata"],  # Almaty
        "1526273": ["Nur-Sultan"],  # Astana
        "1518980": ["Chimkent"],  # Shymkent
        "610611": ["Aqtobe", "Aktyubinsk"],  # Aktobe
        "609655": ["Karaganda", "Qaraghandy"],  # Karagandy
        "1516905": ["Zhambyl", "Dzhambul"],  # Taraz: former name
        "1519922": ["Qyzylorda", "Kzyl-Orda"],  # Kyzylorda
        "608668": ["Uralsk"],  # Oral
        "1520316": ["Oskemen"],  # Ust-Kamenogorsk
        "1519422": ["Semipalatinsk"],  # Semey
        "1517945": ["Turkestan"],  # Turkistan
        "1519928": ["Qostanay", "Kustanay"],  # Kostanay
        "1520172": ["Petropavlovsk"],  # Petropavl
        "610612": ["Aqtau"],  # Aktau
        "1518542": ["Taldyqorghan"],  # Taldykorgan
        "1516589": ["Zhezkazgan"],  # Zhezqazghan
        "1525798": ["Balkhash"],  # Balqash
        "1521368": ["Baikonur (Baykonur)"],  # Baikonur
        "1519948": ["Kapchagay", "Qonaev"],  # Konayev
        "1512569": ["Toshkent"],  # Tashkent
        "1514588": ["Andijan", "Andizhan"],  # Andijon
        "1216265": ["Samarqand"],  # Samarkand
        "1514019": ["Ferghana", "Fergana (Farg‘ona)"],  # Fergana
        "1217662": ["Buxoro", "Bukhara (Bokhara)"],  # Bukhara
        "1216311": ["Qarshi (Karshi)"],  # Qarshi
        "1512979": ["Qo‘qon (Kokand)"],  # Qo‘qon
        "1513243": ["Margilan"],  # Marg‘ilon
        "1215957": ["Termiz", "Tirmiz (Termez)"],  # Tirmiz
        "1513886": ["Jizzakh"],  # Jizzax
        "1514210": ["Chirchik"],  # Chirchiq
        "1512473": ["Urgench"],  # Urganch
        "1216187": ["Shakhrisabz"],  # Shahrisabz
        "1513064": ["Olmaliq (Almalyk)"],  # Olmaliq
        "1513604": ["Khiva"],  # Xiva
        "1514402": ["Bekabad"],  # Bekobod
        "1513966": ["Gulistan"],  # Guliston
        "1217474": ["Denau"],  # Denov
        "1216982": ["Kattakurgan"],  # Kattaqo’rg’on Shahri
        "1512296": ["Yunusabad"],  # Yunusobod
        "1514230": ["Chilonzor"],  # Chilanzar
        "1528249": ["Jalal-Abad"],  # Manas: former name, until 2025
        "1527199": ["Tokmok (Tokmak)"],  # Tokmok
        "1222662": ["Isfana"],  # Razzakov
        "1527719": ["Kyzyl-Kiya"],  # Kyzyl-Kyya
        "1514879": ["Khudzhand", "Khojand"],  # Khujand
        "1220747": ["Qurghonteppa", "Kurgan-Tyube"],  # Bokhtar
        "1221194": ["Kulyab"],  # Kŭlob
        "1514891": ["Konibodom (Kanibadam)"],  # Konibodom
        "1220798": ["Penjikent"],  # Panjakent
        "1221328": ["Khorog"],  # Khorugh
        "1282601": ["Tursunzade"],  # Tursunzoda
        "162183": ["Aşgabat", "Ashkhabad"],  # Ashgabat
        "1219649": ["Chardzhou", "Charjew", "Turkmenabad"],  # Türkmenabat
        "601734": ["Dashoguz"],  # Daşoguz
        "601594": ["Turkmenbashi"],  # Türkmenbaşy
        "161931": ["Serdar"],  # Gyzylarbat
        "1219002": ["Atamyrat"],  # Kerki
        # The Caucasus and Russia.
        "587084": ["Bakı"],  # Baku
        "584923": ["Sumqayit", "Sumgait"],  # Sumgayit
        "586523": ["Ganja (Gəncə)"],  # Ganja
        "585915": ["Xırdalan"],  # Khirdalan
        "585514": ["Mingəçevir"],  # Mingachevir
        "584649": ["Yevlax"],  # Yevlakh
        "147429": ["Nakhchivan", "Nakhichevan"],  # Naxçıvan
        "147622": ["Lənkəran"],  # Lankaran
        "585170": ["Şəki"],  # Sheki
        "584717": ["Khachmaz"],  # Xaçmaz
        "585152": ["Şəmkir"],  # Shamkhir
        "587057": ["Bərdə"],  # Barda
        "585156": ["Shamakhi (Şamaxı)"],  # Shamakhi
        "148619": ["Ağdam"],  # Aghdam
        "587384": ["Ağcabədi"],  # Aghjabadi
        "148290": ["Cəlilabad"],  # Jalilabad
        "586427": ["Goychay"],  # Göyçay
        "611717": ["Tiflis"],  # Tbilisi
        "611847": ["Sukhumi"],  # Sokhumi
        "616052": ["Erevan"],  # Yerevan
        "524901": ["Moskva"],  # Moscow
        "498817": ["St Petersburg", "Sankt-Peterburg"],  # Saint Petersburg
        "1486209": ["Ekaterinburg"],  # Yekaterinburg
        "520555": ["Nizhny Novgorod"],  # Nizhniy Novgorod
        "501175": ["Rostov-na-Donu"],  # Rostov-on-Don
        "482283": ["Togliatti"],  # Tolyatti
        "523750": ["Naberezhnye Chelny", "Yar Chally"],  # Naberezhnyye Chelny
        "520494": ["Nizhniy Tagil"],  # Nizhny Tagil
        "519336": ["Veliky Novgorod"],  # Velikiy Novgorod
        "487928": ["Stary Oskol"],  # Staryy Oskol
        "515012": ["Oryol"],  # Orël
        "528293": ["Maikop"],  # Maykop
        "582432": ["Almetevsk"],  # Al’met’yevsk
        "468082": ["Elabuga"],  # Yelabuga
        # Ukraine, Belarus and Moldova.
        "703448": ["Kiev"],  # Kyiv
        "706483": ["Kharkov"],  # Kharkiv
        "698740": ["Odessa"],  # Odesa
        "709930": ["Dnipropetrovsk"],  # Dnipro
        "702550": ["Lvov", "Lwów"],  # Lviv
        "687700": ["Zaporizhzhia", "Zaporozhye"],  # Zaporizhzhya
        "703845": ["Kryvyi Rih", "Krivoy Rog"],  # Kryvyy Rih
        "700569": ["Mykolaiv"],  # Mykolayiv
        "689558": ["Vinnytsia"],  # Vinnytsya
        "702658": ["Lugansk"],  # Luhansk
        "702320": ["Makeevka"],  # Makiyivka
        "705812": ["Kropyvnytskyi (Kirovohrad)"],  # Kropyvnytskyi: former name
        "627907": ["Gomel"],  # Homyel'
        "627904": ["Grodno"],  # Hrodna
        "625665": ["Mogilev"],  # Mahilyow
        "618426": ["Kishinev"],  # Chisinau
        # The Balkans.
        "786714": ["Prishtina", "Prishtinë"],  # Pristina
        "789225": ["Mitrovica"],  # Mitrovicë
        "791646": ["Gjakova"],  # Gjakovë
        "787157": ["Peja"],  # Pejë
        "785238": ["Suhareka", "Suharekë"],  # Suva Reka
        "790701": ["Drenas", "Gllogoc"],  # Glogovac
        "787456": ["Rahovec"],  # Orahovac
        "789228": ["Fushë Kosova", "Fushë Kosovë"],  # Kosovo Polje
        "786950": ["Podujevë"],  # Podujeva
        "789996": ["Istog"],  # Istok
        "3183875": ["Tiranë"],  # Tirana
        "3183719": ["Vlora"],  # Vlorë
        "3184081": ["Shkodra"],  # Shkodër
        "782756": ["Korça"],  # Korçë
        "3185082": ["Kruja"],  # Krujë
        "363243": ["Saranda"],  # Sarandë
        "3184935": ["Lezha"],  # Lezhë
        "783148": ["Gjirokastra"],  # Gjirokastër
        "3184862": ["Lushnja"],  # Lushnjë
        "3185211": ["Kavaja"],  # Kavajë
        "785842": ["Shkup", "Üsküp"],  # Skopje
        "785082": ["Tetova", "Tetovë"],  # Tetovo
        "792578": ["Manastir"],  # Bitola
        "789527": ["Kërçovë"],  # Kičevo
        "785482": ["Štip"],  # Shtip
        "789403": ["Kočani"],  # Kochani
        "791606": ["Dibra"],  # Debar
        "792680": ["Beograd"],  # Belgrade
        "727011": ["Sofiya"],  # Sofia
        "725993": ["Veliko Tarnovo"],  # Veliko Tŭrnovo
        "727523": ["Rousse"],  # Ruse
        "264371": ["Athina"],  # Athens
        "734077": ["Salonica", "Saloniki"],  # Thessaloníki
        "255683": ["Patras"],  # Pátra
        "258576": ["Larissa"],  # Lárisa
        "261745": ["Heraklion", "Iraklio"],  # Irákleion
        "255274": ["Pireas"],  # Piraeus
        "400666": ["Rodos"],  # Rhodes
        "2463679": ["Kerkyra"],  # Corfu
        "146268": ["Lefkosia", "Lefkoşa"],  # Nicosia
        "146384": ["Limassol (Lemesos)"],  # Limassol
        "146400": ["Larnaka"],  # Larnaca
        "146617": ["Ammochostos", "Famagusta (Mağusa)"],  # Famagusta
        "146412": ["Keryneia", "Girne"],  # Kyrenia
        "146214": ["Pafos"],  # Paphos
        "146286": ["Morphou"],  # Mórfou
        # Germany, Austria and Switzerland.
        "2867714": ["München", "Muenchen"],  # Munich
        "2886242": ["Cologne", "Koeln"],  # Köln
        "2934246": ["Duesseldorf"],  # Düsseldorf
        "2861650": ["Nürnberg", "Nuernberg"],  # Nuremberg
        "2910831": ["Hanover"],  # Hannover
        "2867543": ["Muenster"],  # Münster
        "2869894": ["Moenchengladbach"],  # Mönchengladbach
        "2875601": ["Luebeck"],  # Lübeck
        "2842647": ["Saarbruecken"],  # Saarbrücken
        "2867838": ["Muelheim"],  # Mülheim
        "2856883": ["Osnabrueck"],  # Osnabrück
        "2805615": ["Wuerzburg"],  # Würzburg
        "2918632": ["Goettingen"],  # Göttingen
        "2923544": ["Fuerth"],  # Fürth
        "2864695": ["Neukoelln"],  # Neukölln
        "2761369": ["Wien"],  # Vienna
        "2657896": ["Zuerich"],  # Zürich
        "2660646": ["Genève", "Genf"],  # Geneva
        "2661604": ["Basle", "Bâle"],  # Basel
        "2661552": ["Berne"],  # Bern
        "2659811": ["Luzern (Lucerne)"],  # Luzern
        "2658822": ["St. Gallen"],  # Sankt Gallen
        "2658576": ["Sion"],  # Sitten
        # The Low Countries.
        "2747373": ["Den Haag", "'s-Gravenhage"],  # The Hague
        "2747351": ["Den Bosch"],  # 's-Hertogenbosch
        "2800866": ["Bruxelles"],  # Brussels
        "2803138": ["Antwerpen", "Anvers"],  # Antwerp
        "2797656": ["Ghent", "Gand"],  # Gent
        "2792413": ["Luik", "Lüttich"],  # Liège
        "2800931": ["Bruges"],  # Brugge
        "2792482": ["Louvain"],  # Leuven
        "2791537": ["Mechelen (Malines)"],  # Mechelen
        "2794055": ["Courtrai"],  # Kortrijk
        "2787149": ["Schaarbeek"],  # Schaerbeek
        "2791018": ["Sint-Jans-Molenbeek"],  # Molenbeek-Saint-Jean
        "2795011": ["Elsene"],  # Ixelles
        "2785123": ["Ukkel"],  # Uccle
        "2798139": ["Vorst"],  # Forest
        "2787413": ["Sint-Gillis"],  # Saint-Gilles
        "2783476": ["Sint-Lambrechts-Woluwe"],  # Woluwe-Saint-Lambert
        "2789786": ["Oostende"],  # Ostend
        "2790471": ["Namen"],  # Namur
        "2785341": ["Doornik"],  # Tournai
        "2790595": ["Moeskroen"],  # Mouscron
        "2784604": ["Vilvorde"],  # Vilvoorde
        "2960316": ["Luxemburg", "Lëtzebuerg"],  # Luxembourg
        # France, Italy, Spain and Portugal.
        "2995469": ["Marseilles"],  # Marseille
        "2996944": ["Lyons"],  # Lyon
        "3020686": ["Dunkerque"],  # Dunkirk
        "3169070": ["Roma"],  # Rome
        "3173435": ["Milano"],  # Milan
        "3172394": ["Napoli"],  # Naples
        "3165524": ["Torino"],  # Turin
        "3176219": ["Genova"],  # Genoa
        "3176959": ["Firenze"],  # Florence
        "3171728": ["Padova"],  # Padua
        "3164603": ["Venezia"],  # Venice
        "3174051": ["Mantova"],  # Mantua
        "3169522": ["Reggio Emilia"],  # Reggio nell'Emilia
        "3181913": ["Bozen"],  # Bolzano
        "2510911": ["Seville"],  # Sevilla
        "3104324": ["Saragossa"],  # Zaragoza
        "3119841": ["La Coruña"],  # A Coruña
        "2512989": ["Palma de Mallorca", "Mallorca"],  # Palma
        "3104499": ["Vitoria-Gasteiz"],  # Gasteiz / Vitoria
        "3110044": ["San Sebastián"],  # Donostia / San Sebastián
        "3118514": ["Lérida"],  # Lleida
        "3121456": ["Girona (Gerona)"],  # Girona
        "2519752": ["Castellón de la Plana"],  # Castelló de la Plana
        "2521978": ["Alicante (Alacant)"],  # Alicante
        "6362987": ["Sebta"],  # Ceuta
        "2267057": ["Lisboa"],  # Lisbon
        "2735943": ["Oporto"],  # Porto
        # Northern and central Europe.
        "2711537": ["Göteborg"],  # Gothenburg
        "2618425": ["København", "Koebenhavn"],  # Copenhagen
        "2624652": ["Aarhus"],  # Århus
        "2624886": ["Ålborg"],  # Aalborg
        "658225": ["Helsingfors"],  # Helsinki
        "633679": ["Åbo"],  # Turku
        "660158": ["Esbo"],  # Espoo
        "632453": ["Vanda"],  # Vantaa
        "756135": ["Warszawa"],  # Warsaw
        "3094802": ["Cracow"],  # Kraków
        "3067696": ["Praha"],  # Prague
        "3068160": ["Plzeň"],  # Pilsen
        "683506": ["București"],  # Bucharest
        "2653822": ["Caerdydd"],  # Cardiff
        "2964574": ["Baile Átha Cliath"],  # Dublin
        # The Americas.
        "5128581": ["NYC"],  # New York City
        "4560349": ["Philly"],  # Philadelphia
        "4140963": ["Washington DC"],  # Washington
        "5045360": ["St. Paul"],  # Saint Paul
        "6325494": ["Quebec City"],  # Québec
        "3530597": ["Ciudad de México", "CDMX"],  # Mexico City
        "3553478": ["La Habana"],  # Havana
        "3941584": ["Cuzco"],  # Cusco
        "3703443": ["Ciudad de Panamá"],  # Panama City
        "3598132": ["Ciudad de Guatemala"],  # Guatemala City
        # Southern Africa.
        "993800": ["Joburg"],  # Johannesburg
        "3369157": ["Kaapstad"],  # Cape Town
        "964137": ["Tshwane"],  # Pretoria
        "1007311": ["eThekwini"],  # Durban
        "964420": ["Port Elizabeth"],  # Gqeberha
        "939270": ["Witbank"],  # Emalahleni
        "949880": ["Tembisa"],  # Thembisa
        "965301": ["Maritzburg"],  # Pietermaritzburg
        "965289": ["Pietersburg"],  # Polokwane
        "971534": ["Nelspruit"],  # Mbombela
        "946877": ["Uitenhage"],  # Kariega
        "952734": ["Stanger"],  # KwaDukuza
        "1000501": ["Grahamstown (Makhanda)"],  # Grahamstown
        "980595": ["Mahikeng"],  # Mafikeng
        "981827": ["Louis Trichardt (Makhado)"],  # Louis Trichardt
        "964315": ["Potgietersrus"],  # Mokopane
        "946058": ["Umtata"],  # Mthatha
        "1019330": ["Bisho"],  # Bhisho
        "963516": ["Komani"],  # Queenstown
        "981158": ["Mashishing"],  # Lydenburg
        "968665": ["Nylstroom"],  # Modimolle
        "941966": ["Warmbaths"],  # Bela Bela
    },
    "ar": {
        # Arabic: the second spelling a reader types, and the Arabic name of a city that has none in city-names-ar.csv (the row
        # then shows its English one).
        # Arabia and the Gulf.
        "104515": ["مكة المشرفة"],  # Makkah
        "101732": ["عنيزة"],  # Unaizah
        "101760": ["سلطانة"],  # Sulţānah
        "105299": ["جيزان"],  # Jizan
        "109571": ["الأحساء"],  # Al Hufūf
        "106281": ["حايل"],  # Ha'il
        "107968": ["الطايف"],  # Ta’if
        "110325": ["الدوادمي"],  # Ad Dawādimī
        "12495725": ["بارق"],  # Bariq
        "103035": ["رابغ"],  # Rābigh
        "109253": ["الليث"],  # Al Līth
        "101313": ["طريف"],  # Ţurayf
        "109380": ["الخفجي"],  # Al Khafjī
        "102985": ["رحيمة"],  # Raḩīmah
        "101516": ["تيماء"],  # Taymā’
        "13631408": ["حوطة بني تميم"],  # Ḥawṭah Banī Tamīm
        "104716": ["ليلى"],  # Laylá
        "109306": ["الخرمة"],  # Al Khurmah
        "107744": ["بدر حنين"],  # Badr Ḩunayn
        "409682": ["ثول"],  # Thuwal
        "102451": ["صامطة"],  # Şāmitah
        "106102": ["حقل"],  # Ḩaql
        "102744": ["رماح"],  # Rumāḩ
        "108048": ["السليل"],  # As Sulayyil
        "104578": ["مهد الذهب"],  # Mahd adh Dhahab
        "104923": ["خليص"],  # Khulayş
        "8469668": ["المدينة العالمية"],  # International City
        "13118447": ["مدينة محمد بن زايد"],  # Mohammed Bin Zayed City
        "8476509": ["المجاز"],  # Al Majaz
        "6691091": ["الكرامة"],  # Al Karama
        "8469658": ["الورقاء"],  # Al Warqaa
        "13118433": ["القصيص"],  # Al Qusais 1
        "291763": ["كلباء"],  # Kalbā
        "292239": ["دبا الحصن"],  # Dibba Al-Hisn
        "292991": ["أبو هيل"],  # Abū Hayl
        "13118421": ["المطينة"],  # Al Muteena
        "291775": ["الجميرا"],  # Jumayrā
        "13512674": ["لوسيل"],  # Lusail
        "290332": ["المحرق"],  # Al Muharraq
        "286647": ["صحم"],  # Şaḩam
        "287832": ["إبراء"],  # Ibrā’
        "288721": ["بدبد"],  # Bidbid
        "288902": ["بدية"],  # Badīyah
        "286293": ["سفالة سمائل"],  # Sufālat Samā’il
        "78751": ["المخاء"],  # Mocha
        # Iraq, Syria, Jordan, Lebanon and Palestine.
        "99532": ["البصرة"],  # Basrah
        "13631407": ["أبو الخصيب"],  # Abū al-Kahṣīb
        "91812": ["سدة الهندية"],  # Saddat al Hindīyah
        "99759": ["الدجيل"],  # Ad Dujayl
        "98860": ["النجف الأشرف"],  # Najaf
        "98463": ["سليمانية"],  # Sulaymaniyah
        "95446": ["هولير"],  # Erbil
        "170654": ["الشام"],  # Damascus
        "173576": ["اللاذقية"],  # Latakia
        "172374": ["الطبقة", "الثورة"],  # Al-Tabqa
        "172256": ["كوباني"],  # ‘Ayn al ‘Arab
        "164947": ["السلمية"],  # As Salamīyah
        "173480": ["الميادين"],  # Al Mayādīn
        "170959": ["داعل"],  # Dā‘il
        "174448": ["أبو كمال"],  # Ālbū Kamāl
        "248803": ["جديتا"],  # Judita
        "268743": ["رأس بيروت"],  # Ra’s Bayrūt
        "266826": ["طرابلس الشام"],  # Tripoli
        "281184": ["بيت المقدس", "القدس الشريف"],  # Jerusalem
        "284375": ["بتير"],  # Battir
        "281818": ["شعفاط"],  # Shu‘fāţ
        "284446": ["بلاطة"],  # Balāţah
        "295620": ["عسقلان"],  # Ashkelon
        "294946": ["الخضيرة"],  # Hadera
        "294778": ["هرتسليا"],  # Herzliya
        "293725": ["رحوفوت"],  # Reẖovot
        "293703": ["ريشون لتسيون"],  # Rishon LeTsiyyon
        "295629": ["أسدود"],  # Ashdod
        "293322": ["طبريا"],  # Tiberias
        "295127": ["الطيرة"],  # Eṭ Ṭīra
        # Egypt, Libya and Sudan.
        "361058": ["اسكندرية"],  # Alexandria
        "353225": ["مدينة نصر"],  # Madīnat an Naşr
        "360890": ["الخصوص"],  # Al Khuşūş
        "353802": ["كوم أمبو"],  # Kom Ombo
        "353219": ["السادس من أكتوبر", "6 أكتوبر", "مدينة 6 أكتوبر"],  # 6th of October City
        "7799991": ["التجمع الخامس"],  # New Cairo
        "355628": ["إدكو"],  # Idkū
        "361179": ["الحوامدية"],  # Al Ḩawāmidīyah
        "347907": ["سنورس"],  # Sinnūris
        "361473": ["البدرشين"],  # Al Badrashayn
        "362865": ["أبو النمرس"],  # Abū an Numrus
        "356000": ["حوش عيسى"],  # Ḩawsh ‘Īsá
        "360928": ["الخانكة"],  # Al Khānkah
        "352679": ["مشتول السوق"],  # Mashtūl as Sūq
        "358970": ["بسيون"],  # Basyūn
        "347542": ["طامية"],  # Ţāmiyah
        "353223": ["مدينة السادات"],  # Madīnat as Sādāt
        "355595": ["إهناسيا"],  # Ihnāsyā al Madīnah
        "362882": ["أبو المطامير"],  # Abū al Maţāmīr
        "358388": ["دراو"],  # Darāw
        "360464": ["الواسطى"],  # Al Wāsiţah
        "346201": ["الزعفرانة"],  # Zaafarana
        "361495": ["العياط"],  # Al ‘Ayyāţ
        "350207": ["رأس غارب"],  # Ras Gharib
        "347749": ["سمسطا"],  # Sumusţā as Sulţānī
        "354076": ["كفر شكر"],  # Kafr Shukr
        "374290": ["حلايب"],  # Hala'ib
        "359749": ["أطفيح"],  # Aţfīḩ
        "351766": ["موط"],  # Mūţ
        "12640359": ["المنيا الجديدة"],  # Al-Minyā al-Jadīdah
        "2210247": ["طرابلس الغرب"],  # Tripoli
        "2213618": ["قصر بن غشير"],  # Qaşr Bin Ghashīr
        "2210394": ["تاجوراء"],  # Tājūrā’
        "2219356": ["السواني"],  # As Sawānī
        "2210221": ["ترهونة"],  # Tarhuna
        "88562": ["At Tāj (التاج)"],  # At Tāj
        "88962": ["الكفرة"],  # Al Jawf
        "7602388": ["شحات"],  # Shahhat
        "2220153": ["الأصابعة"],  # Al Aşābi‘ah
        "2218983": ["الزهراء"],  # Az Zahrā’
        "2219591": ["الناصرية"],  # An Nāşirīyah
        "12687308": ["وادي عتبة"],  # Wādī 'Utbah
        "2219736": ["القواسم"],  # Al Qawāsim
        "2219471": ["الرياينة"],  # Ar Rayāyinah
        "2219701": ["العجيلات"],  # Al Ajaylat
        "379252": ["الخرطوم"],  # Khartoum
        "379003": ["الأبيض"],  # El Obeid
        "371760": ["كوستي"],  # Kosti
        "364103": ["ود مدني", "مدني"],  # Wad Medani
        "379149": ["المناقل"],  # Al Manāqil
        "377108": ["برام"],  # Burām
        "376450": ["الدلنج"],  # Dilling
        "370181": ["مليط"],  # Mellit
        "379427": ["الحصاحيصا"],  # Al Hasaheisa
        "380757": ["أبو جبيهة"],  # Abu Jibeha
        "373198": ["كبكابية"],  # Kabkābīyah
        "365641": ["تلس"],  # Tullus
        "379102": ["المجلد"],  # Al Mijlad
        "366846": ["سنكات"],  # Sinkat
        "371745": ["كتم"],  # Kutum
        "378271": ["السوكي"],  # As Sūkī
        "377962": ["بابنوسة"],  # Babanūsah
        "366426": ["تندلتي"],  # Tandaltī
        "13132450": ["الفاو"],  # Al-Fāw
        "379416": ["الحواتة"],  # Al Ḩawātah
        "367972": ["رفاعة"],  # Rufā‘a
        "13132451": ["القطينة"],  # Al-Quṭaynah
        "372386": ["كنانة"],  # Kināna
        "377690": ["بربر"],  # Berber
        "379535": ["الفولة"],  # Al Fūlah
        "13132448": ["الدندر"],  # Ad-Dindar
        "368230": ["رهيد البردي"],  # Rahad al Bardi
        "380348": ["أبو زبد"],  # Abū Zabad
        "374866": ["غبيش"],  # Ghubaysh
        "12493849": ["الجزيرة أبا"],  # Al Jazeera Aba
        "371870": ["Kuraymah (كريمة)"],  # Kuraymah
        # The Maghreb.
        "2497411": ["الوادي", "وادي سوف"],  # El Oued
        "2498392": ["العلمة"],  # El Eulma
        "2508287": ["عين البيضاء"],  # Aïn Beïda
        "2487772": ["مسعد"],  # Messaad
        "2508737": ["آفلو"],  # Aflou
        "2504622": ["بني مراد"],  # Beni Mered
        "2497849": ["الخروب"],  # El Khroub
        "2490584": ["مغنية"],  # Maghnia
        "2494610": ["حامة بوزيان"],  # Hamma Bouziane
        "2482886": ["Rouissat (الرويسات)"],  # Rouissat
        "2494073": ["حاسي بحبح"],  # Hassi Bahbah
        "2479247": ["السوقر"],  # Sougueur
        "2503874": ["بئر الجير"],  # Bir el Djir
        "2481246": ["سيدي عيسى"],  # Sidi Aïssa
        "2504072": ["البسباس"],  # Besbes
        "2501404": ["الشريعة"],  # Cheria
        "2508002": ["عين مليلة"],  # Aïn M’Lila
        "2489865": ["المشرية"],  # Mecheria
        "11204500": ["علي منجلي"],  # Ali Mendjeli
        "2491578": ["Kolea (القليعة)"],  # Kolea
        "2479609": ["سيق"],  # Sig
        "2491323": ["قصر البخاري"],  # Ksar el Boukhari
        "2495524": ["Guerara (القرارة)"],  # Guerara
        "2491050": ["الأربعاء"],  # Larbaâ
        "2503181": ["بوفاريك"],  # Boufarik
        "2504099": ["البرواقية"],  # Berrouaghia
        "2507877": ["عين التوتة"],  # Aïn Touta
        "2483757": ["الرغاية"],  # Reghaïa
        "2501541": ["شلغوم العيد"],  # Chelghoum el Aïd
        "2491913": ["خميس الخشنة"],  # Khemis el Khechna
        "2475612": ["طولقة"],  # Tolga
        "2496232": ["فرندة"],  # Frenda
        "2495601": ["قمار"],  # Guemar
        "2497509": ["الميلية"],  # El Milia
        "2482090": ["سدراتة"],  # Sedrata
        "2507943": ["عين الصفراء"],  # Aïn Sefra
        "2507979": ["عين ولمان"],  # Aïn Oulmene
        "2491335": ["قصر الشلالة"],  # Ksar Chellala
        "2473164": ["سيدي حسين"],  # Sīdī Ḥusayn
        "2467243": ["ساقية الدائر"],  # Sakiet ed Daier
        "2467242": ["ساقية الزيت"],  # Sakiet ez Zit
        "11204413": ["المروج"],  # El Mourouj
        "7870240": ["رواد"],  # Rawad
        "2473540": ["La Marsa (المرسى)"],  # La Marsa
        "2473626": ["الكرم"],  # Le Kram
        "13132712": ["حي التضامن", "التضامن"],  # Ettadhamen
        "13132711": ["دوار هيشر"],  # Douar Hicher
        "2464168": ["وادي الليل"],  # Oued Lill
        "2467920": ["قربة"],  # Korba
        "2473483": ["القلعة الكبرى"],  # Kelaa Kebira
        "2473481": ["القلعة الصغرى"],  # Kalaa Srira
        "2473496": ["المكنين"],  # Moknine
        "13132710": ["المنيهلة"],  # Mnihla
        "2468106": ["قصر هلال"],  # Ksar Hellal
        "2471055": ["فوشانة"],  # Fouchana
        "2464953": ["Soliman (سليمان)"],  # Soliman
        "2470579": ["حمام سوسة"],  # Hammam Sousse
        "2471637": ["دار شعبان"],  # Dar Chabanne
        "2469250": ["منزل تميم"],  # Menzel Temime
        "2471287": ["دوز"],  # Douz
        "2468353": ["قفصة"],  # Gafsa
        "2472431": ["بن قردان", "بنقردان"],  # Ben Gardane
        "2470384": ["جربة"],  # Houmt Souk
        "2380670": ["بوتلميت"],  # Boutilimitt
        "6911696": ["الطينطان"],  # Ṭinṭâne
        "2378160": ["مقطع لحجار"],  # Magṭa‘ Laḥjar
        "2377450": ["انواكشوط"],  # Nouakchott
        "2553604": ["كازابلانكا"],  # Casablanca
        "2542051": ["المحمدية"],  # Mohammedia
        "2529013": ["تمارة"],  # Temara
        "10920963": ["سلا الجديدة"],  # Salé Al Jadida
        "10374934": ["أيت ملول"],  # Ait Melloul
        "2552615": ["دار بوعزة"],  # Dar Bouazza
        "2548880": ["فاس البالي"],  # Fès al Bali
        "2556272": ["برشيد"],  # Berrechid
        "2558470": ["الخميسات"],  # Khemisset
        "2545957": ["إنزكان"],  # Inezgane
        "2544001": ["Ksar El Kebir (القصر الكبير)"],  # Ksar El Kebir
        "2530048": ["تاوريرت"],  # Taourirt
        "2554006": ["بوسكورة"],  # Bouskoura
        "2548830": ["الفقيه بن صالح"],  # Al Fqih Ben Çalah
        "10374906": ["الدشيرة الجهادية"],  # Dchira El Jihadia
        "2549979": ["قلعة السراغنة"],  # El Kelaa des Srarhna
        "2532945": ["سيدي سليمان"],  # Sidi Slimane
        "2548489": ["جرسيف"],  # Guercif
        "2539134": ["أولاد تايمة"],  # Oulad Teïma
        "2556018": ["ابن جرير", "بن جرير"],  # Ben Guerir
        "12718669": ["ويسلان"],  # Ouislane
        "2528659": ["تيفلت"],  # Tiflet
        "10375044": ["Lqoliaa (القليعة)"],  # Lqoliaa
        "2537545": ["صفرو"],  # Sefrou
        "2548818": ["الفنيدق"],  # Fnidek
        "12718688": ["سوق الأربعاء"],  # Souk El Arbaa
        "2526488": ["اليوسفية"],  # Youssoufia
        "2542987": ["مرتيل"],  # Martil
        "2560841": ["عين حرودة"],  # Aïn Harrouda
        "2532412": ["سوق السبت"],  # Souq Sebt Oulad Nemma
        "2562055": ["الصخيرات"],  # Skhirate
        "2540810": ["وزان"],  # Ouezzane
        "2555519": ["بنسليمان", "ابن سليمان"],  # Benslimane
        "2555882": ["بني أنصار"],  # Beni Enzar
        "2542898": ["المضيق"],  # Mdiq
        "2536074": ["سيدي بنور"],  # Sidi Bennour
        "2542227": ["ميدلت"],  # Midelt
        "2560939": ["عين العودة"],  # Ain El Aouda
        "2542013": ["العروي"],  # Al Aaroui
        "2544720": ["قصبة تادلة"],  # Kasba Tadla
        "12718663": ["أبي الجعد"],  # Bejaâd
        "2545017": ["جرادة"],  # Jerada
        "2527915": ["تنغير"],  # Tinghir
        "2556657": ["أزمور"],  # Azemmour
        "2526452": ["زاكورة"],  # Zagora
        "2556570": ["أزيلال"],  # Azilal
        "2530155": ["تاونات"],  # Taounate
        "2553751": ["بوزنيقة"],  # Bouznika
        "2550898": ["إمزورن"],  # Imzouren
        "2550252": ["الحاجب"],  # El Hajeb
        "2553455": ["الشاون"],  # Chefchaouen
        "2561668": ["أغادير"],  # Agadir
        # The Horn and West Africa.
        "53654": ["مقديشيو"],  # Mogadishu
        "57289": ["هرجيسا"],  # Hargeysa
        "65785": ["أفجوي"],  # Afgooye
        "65170": ["بارطيري", "بارديرا"],  # Baardheere
        "54715": ["لوق"],  # Luuq
        "63400": ["عابدواق"],  # Cabudwaaq
        "58831": ["Gebiley (جبيلي)"],  # Gebiley
        "12212406": ["Beled Hawo (بلد حواء)"],  # Beled Hawo
        "56166": ["جلب"],  # Jilib
        "333795": ["جيجيغا", "جيجيجا"],  # Jijiga
        "336014": ["غوندار"],  # Gonder
        "331180": ["ميكيلي"],  # Mek'ele
        "343137": ["هواسا", "أواسا"],  # Awasa
        "330186": ["أداما"],  # Nazrēt
        "2427123": ["نجامينا"],  # N'Djamena
        "2244322": ["طوبى"],  # Touba
        "2244802": ["تييس"],  # Thiès
        "2422465": ["كوناكري"],  # Conakry
        "2409306": ["فريتاون"],  # Freetown
        "2347283": ["مدينة بنين"],  # Benin City
        "184622": ["ناكورو"],  # Nakuru
        "198629": ["إلدوريت"],  # Eldoret
        # Turkey, Iran and Afghanistan.
        "745044": ["استنبول", "استانبول"],  # Istanbul
        "304531": ["مرسين"],  # Mersin
        "738329": ["أسكودار"],  # Üsküdar
        "747323": ["Esenyurt (أسنيورت)"],  # Esenyurt
        "751324": ["باغجلار"],  # Bağcılar
        "298333": ["أورفا"],  # Şanlıurfa
        "314830": ["عينتاب", "غازي عينتاب"],  # Gaziantep
        "315368": ["أرزروم"],  # Erzurum
        "128747": ["كرج"],  # Karaj
        "118743": ["رشت"],  # Rasht
        "132144": ["همدان"],  # Hamadān
        "143127": ["أراك"],  # Arāk
        "449504": ["إسلام شهر"],  # Eslamshahr
        "143083": ["أردبيل"],  # Ardabīl
        "111453": ["زنجان"],  # Zanjan
        "117574": ["سنندج"],  # Sanandaj
        "127349": ["خرم آباد"],  # Khorramabad
        "127319": ["خرمشهر"],  # Khorramshahr
        "121801": ["أورمية"],  # Orūmīyeh
        "1138958": ["كابول"],  # Kabul
        "1147513": ["باغرام"],  # Bagrām
        "1134720": ["لشكركاه"],  # Lashkar Gāh
        # South Asia.
        "1177662": ["غوجرانوالا"],  # Gujranwala
        "1169825": ["ملتان"],  # Multan
        "1183460": ["بنو"],  # Bannu
        "1164909": ["سيالكوت"],  # Sialkot
        "1183880": ["بهاولبور"],  # Bahawalpur
        "1180281": ["Dera Ismail Khan (ديرة إسماعيل خان)"],  # Dera Ismail Khan
        "1164408": ["سكهر"],  # Sukkur
        "1255364": ["سورت"],  # Surat
        "1267995": ["كانبور"],  # Kanpur
        "1261731": ["ناشيك"],  # Nashik
        "1264728": ["لوديانا"],  # Ludhiana
        "1275339": ["بومباي"],  # Mumbai
        "1264527": ["مدراس"],  # Chennai
        "1275004": ["كولكاتا"],  # Kolkata
        "1277333": ["بانغلور"],  # Bengaluru
        "1265873": ["كاليكوت"],  # Kozhikode
        "1264733": ["لكناو"],  # Lucknow
        "1185186": ["كوميلا"],  # Comilla
        "1336134": ["كوكس بازار"],  # Cox’s Bāzār
        "1185241": ["داكا"],  # Dhaka
        "1282027": ["ماليه"],  # Male
        "6611854": ["نايبيداو"],  # Nay Pyi Taw
        "1298824": ["رانغون"],  # Yangon
        "1295765": ["أكياب"],  # Sittwe
        # East and south-east Asia.
        "1625084": ["تانغيرانغ"],  # Tangerang
        "1631761": ["بيكانبارو"],  # Pekanbaru
        "1624917": ["بندر لامبونغ"],  # Bandar Lampung
        "1650527": ["باليكبابان"],  # Balikpapan
        "1645528": ["دنباسار"],  # Denpasar
        "1621177": ["جوكجاكرتا"],  # Yogyakarta
        "1735106": ["بينانغ", "بينانق"],  # George Town
        "1735498": ["سونغاي بيتاني"],  # Sungai Petani
        "6697380": ["بوتراجايا"],  # Putrajaya
        "1692192": ["كويزون", "كيزون"],  # Quezon City
        "1679432": ["زامبوانغا"],  # Zamboanga
        "1713022": ["جنرال سانتوس"],  # General Santos
        "1280849": ["قشغر"],  # Kashgar
        "1566083": ["سايغون"],  # Ho Chi Minh City
        # Central Asia, the Caucasus and Russia.
        "1526273": ["أستانا", "نور سلطان"],  # Astana
        "1526384": ["ألما أتا"],  # Almaty
        "1512979": ["خوقند"],  # Qo‘qon
        "1513243": ["مرغيلان"],  # Marg‘ilon
        "1217662": ["بخارا"],  # Bukhara
        "1215957": ["ترمذ"],  # Tirmiz
        "1221874": ["دوشنبه"],  # Dushanbe
        "1220253": ["إستروشن"],  # Istaravshan
        "1221194": ["كولاب"],  # Kŭlob
        "613607": ["كوتايسي"],  # Kutaisi
        "611847": ["سوخومي"],  # Sokhumi
        "472045": ["فورونيج"],  # Voronezh
        "498817": ["سان بطرسبرغ", "سان بطرسبورغ", "بطرسبرغ"],  # Saint Petersburg
        # The Balkans and Europe.
        "787657": ["نيش"],  # Niš
        "3187609": ["فيسوكو"],  # Visoko
        "785842": ["سكوبيه"],  # Skopje
        "3184081": ["شكودر"],  # Shkodër
        "3194494": ["نيكشيتش"],  # Nikšić
        "2886242": ["كولونيا", "كولن"],  # Köln
        "2867714": ["ميونيخ"],  # Munich
        "2857807": ["أوفنباخ"],  # Offenbach
        "2711537": ["يوتوبوري", "جوتنبرج"],  # Gothenburg
        "2624652": ["آرهوس"],  # Århus
        "2618425": ["كوبنهاجن"],  # Copenhagen
        "660158": ["إسبو"],  # Espoo
        "2747373": ["دنهاخ"],  # The Hague
        "2746301": ["تيلبورخ"],  # Tilburg
        "2787149": ["سكاربيك", "سكربيك"],  # Schaerbeek
        "2784821": ["فيرفييه"],  # Verviers
        "2791018": ["Molenbeek-Saint-Jean (مولنبيك)", "Molenbeek-Saint-Jean (مولينبيك)"],  # Molenbeek-Saint-Jean
        "2803138": ["أنفرس"],  # Antwerp
        "2992090": ["Montreuil (مونتروي)"],  # Montreuil
        "3037044": ["أرجنتوي"],  # Argenteuil
        "2995469": ["مارسيليا"],  # Marseille
        "2640354": ["بيتربره"],  # Peterborough
        "2637627": ["سلاو"],  # Slough
        "2655524": ["بلاكبيرن"],  # Blackburn
        "2651817": ["كرويدون"],  # Croydon
        "2639577": ["Reading (ريدينغ)"],  # Reading
        "6362987": ["سبتة"],  # Ceuta
        "2509954": ["فالنسيا"],  # Valencia
        "2512989": ["بالما دي مايوركا"],  # Palma
        "2521978": ["أليكانتي"],  # Alicante
        "2523920": ["باليرمو"],  # Palermo
        "3165185": ["ترييستي"],  # Trieste
        "3164603": ["فينيسيا"],  # Venice
        "3176959": ["فلورانسا"],  # Florence
        "2964180": ["غالواي"],  # Galway
        "2962943": ["ليمريك"],  # Limerick
        "2993458": ["موناكو"],  # Monaco
        "6691831": ["الفاتيكان"],  # Vatican City
        # The Americas and southern Africa.
        "4140963": ["واشنطن"],  # Washington
        "5133273": ["كوينز"],  # Queens
        "5110266": ["برونكس", "البرونكس"],  # The Bronx
        "5139568": ["ستاتن آيلاند"],  # Staten Island
        "3530597": ["مكسيكو سيتي"],  # Mexico City
        "3703443": ["بنما", "مدينة بنما"],  # Panama City
        "3489854": ["كينغستون"],  # Kingston
        "3492908": ["سانتو دومينغو"],  # Santo Domingo
        "2389853": ["بانغي"],  # Bangui
        "426272": ["غيتيغا"],  # Gitega
        "3378644": ["جورج توغن (جورج تاون)"],  # Georgetown
        "933773": ["غابورون"],  # Gaborone
        "993800": ["جوهانسبيرغ"],  # Johannesburg
    },
    "bn": {
        # Arabia and the Gulf.
        "104515": ["মক্কা মুকাররমা", "মক্কা শরীফ"],  # Makkah
        "109223": ["মদিনা মুনাওয়ারা", "মদীনা মুনাওয়ারা"],  # Madinah
        "105343": ["জিদ্দা"],  # Jeddah
        "107968": ["তায়েফ"],  # Ta’if
        "109353": ["আল খারজ"],  # Al Kharj
        "109571": ["হফুফ", "আল আহসা"],  # Al Hufūf
        "109435": ["জুবাইল", "আল জুবাইল"],  # Al Jubayl
        "100425": ["ইয়ানবু"],  # Yanbu
        "109323": ["আল খোবার", "খোবার"],  # Khobar
        "106297": ["হাফার আল-বাতিন"],  # Hafar Al-Batin
        "106281": ["হাইল"],  # Ha'il
        "292913": ["আল আইন"],  # Al Ain City
        "292261": ["দেইরা", "দেরা"],  # Dayrah
        "11524601": ["জেবেল আলী"],  # Jebel Ali
        "292968": ["আবুধাবী"],  # Abu Dhabi
        "13512674": ["লুসাইল"],  # Lusail
        "285787": ["কুয়েত সিটি"],  # Kuwait City
        "285704": ["সালমিয়া"],  # As Sālimīyah
        "285811": ["ফাহাহিল"],  # Al Faḩāḩīl
        "290332": ["মুহাররাক"],  # Al Muharraq
        "287286": ["মাসকাট", "মস্কট", "মাসকট"],  # Muscat
        "288967": ["সীব"],  # Seeb
        "71137": ["সানা", "সানআ"],  # Sanaa
        # Iraq, Jordan and Palestine.
        "99072": ["মসুল"],  # Mosul
        "95446": ["এরবিল"],  # Erbil
        "94787": ["কিরকুক"],  # Kirkuk
        "98860": ["নাজাফ", "নজফ"],  # Najaf
        "98463": ["সুলায়মানিয়া"],  # Sulaymaniyah
        "99454": ["ফালুজা"],  # Al Fallūjah
        "98854": ["নাসিরিয়া"],  # Nasiriyah
        "281184": ["জেরুজালেম", "বায়তুল মুকাদ্দাস", "বাইতুল মুকাদ্দাস", "আল কুদস"],  # Jerusalem
        "7303419": ["পূর্ব জেরুজালেম", "পূর্ব জেরুসালেম"],  # East Jerusalem
        "281124": ["খান ইউনিস", "খান ইউনুস"],  # Khān Yūnis
        "281129": ["জাবালিয়া"],  # Jabālyā
        "282615": ["নাবলুস"],  # Nablus
        "281102": ["রাফাহ"],  # Rafaḩ
        "283506": ["জেনিন"],  # Janīn
        "284315": ["বেথলেহেম", "বেথেলহেম"],  # Bethlehem
        "294801": ["হাইফা"],  # Haifa
        "294098": ["নাজারেথ", "নাসরত"],  # Nazareth
        "248946": ["ইরবিদ"],  # Irbid
        "250774": ["আকাবা"],  # Aqaba
        # Africa.
        "361320": ["ফাইয়ুম"],  # Al Fayyum
        "361055": ["ইসমাইলিয়া"],  # Ismailia
        "361058": ["আলেক্সান্দ্রিয়া"],  # Alexandria
        "88319": ["বেনগাজি"],  # Benghazi
        "379252": ["খার্তুম", "খারতুম"],  # Khartoum
        "2542715": ["মেকনেস"],  # Meknes
        "2528910": ["তেতুয়ান"],  # Tétouan
        "2542997": ["মারাক্কেশ"],  # Marrakesh
        "2553604": ["কাসাব্লাঙ্কা", "ক্যাসাব্লাঙ্কা"],  # Casablanca
        "232422": ["কাম্পালা"],  # Kampala
        "202061": ["কিগালি"],  # Kigali
        "890299": ["হারারে"],  # Harare
        "1040652": ["মাপুতো"],  # Maputo
        "373303": ["জুবা"],  # Juba
        # Turkey, Iran and Central Asia.
        "745044": ["ইস্তানবুল"],  # Istanbul
        "304922": ["মালাতিয়া"],  # Malatya
        "304531": ["মেরসিন"],  # Mersin
        "418863": ["ইসফাহান", "ইস্পাহান"],  # Isfahan
        "113646": ["তাবরিজ", "তাব্রিজ"],  # Tabriz
        "115019": ["শিরাজ"],  # Shiraz
        "119208": ["কোম"],  # Qom
        "128226": ["কেরমানশাহ"],  # Kermanshah
        "118743": ["রাশত"],  # Rasht
        "128234": ["কেরমান"],  # Kerman
        "132144": ["Hamadān (হামাদান)"],  # Hamadān
        "111822": ["ইয়াজদ"],  # Yazd
        "143083": ["আর্দাবিল"],  # Ardabīl
        "119505": ["কাজভিন"],  # Qazvin
        "128747": ["কারাজ"],  # Karaj
        "144448": ["আহভাজ"],  # Ahvaz
        "1526273": ["আস্তানা"],  # Astana
        "1526384": ["আলমাতি"],  # Almaty
        "1221874": ["দুশানবে", "দুশান্‌বে"],  # Dushanbe
        "1216265": ["সমরখন্দ"],  # Samarkand
        "1512569": ["তাসখন্দ"],  # Tashkent
        # Bangladesh.
        "1205733": ["চিটাগং", "চিটাগাং", "চাটগাঁ"],  # Chattogram
        "1185117": ["নরসিংদী"],  # Narsingdi
        "1336142": ["ব্রাহ্মণবাড়িয়া"],  # Brāhmanbāria
        "1185155": ["নারায়ণগঞ্জ"],  # Narayanganj
        "1207337": ["চাঁদপুর"],  # Chāndpur
        "1336143": ["পাবনা"],  # Pābna
        "1336144": ["টাঙ্গাইল"],  # Tangail
        "1195434": ["মাইজদী", "নোয়াখালী"],  # Maijdi
        "1187530": ["সোনারগাঁও"],  # Sonārgaon
        "1185111": ["সাতক্ষীরা"],  # Sātkhira
        "1185920": ["টুঙ্গিপাড়া"],  # Tungipara
        "1203344": ["ফরিদপুর"],  # Farīdpur
        "1337248": ["শেরপুর"],  # Sherpur
        "1337249": ["কিশোরগঞ্জ"],  # Kishorganj
        "1337245": ["মাদারীপুর"],  # Madaripur
        "7696679": ["পল্লবী"],  # Pallabi
        "11395976": ["মিরপুর"],  # Mirpur Model Thana
        "1462674": ["হাটহাজারী"],  # Hāthazāri
        "1192366": ["নওগাঁ"],  # Pār Naogaon
        "7483743": ["পুঠিয়া"],  # Puthia
        "1209106": ["ভাটারা"],  # Bhatara
        "13589478": ["মতিঝিল"],  # Motijheel
        "9827976": ["পল্টন"],  # Paltan
        "1185159": ["নাগরপুর"],  # Nāgarpur
        "1212405": ["আশুগঞ্জ"],  # Ashuganj City
        "8299875": ["কর্ণফুলী"],  # Karnaphuli
        "1199503": ["কাফরুল"],  # Kafrul
        "1185107": ["শিবগঞ্জ"],  # Shibganj
        "1185240": ["রমনা"],  # Ramna Maidan
        "1337240": ["নবাবগঞ্জ"],  # Nawābganj
        # India.
        "1275339": ["মুম্বাই", "বোম্বাই", "বোম্বে"],  # Mumbai
        "1264527": ["মাদ্রাজ"],  # Chennai
        "1277333": ["ব্যাঙ্গালোর", "বেঙ্গালুরু", "বেঙ্গালোর"],  # Bengaluru
        "1269843": ["হায়দরাবাদ", "হায়দারাবাদ"],  # Hyderabad
        "1264733": ["লখনউ", "লখনৌ"],  # Lucknow
        "1253573": ["বরোদা"],  # Vadodara
        "1259229": ["পুনে", "পুনা"],  # Pune
        "1261481": ["নয়াদিল্লি", "নতুন দিল্লি", "নয়া দিল্লি"],  # New Delhi
        "1273294": ["দিল্লী"],  # Delhi
        "1275004": ["কলিকাতা", "কোলকাতা", "ক্যালকাটা"],  # Kolkata
        "1255364": ["সুরাট", "সুরত"],  # Surat
        "1267995": ["কানপুর"],  # Kanpur
        "1273865": ["কোয়েম্বাটুর", "কোয়েম্বাটোর"],  # Coimbatore
        "1254661": ["থানে"],  # Thāne
        "1264728": ["লুধিয়ানা"],  # Ludhiana
        "1264521": ["মাদুরাই"],  # Madurai
        "1279259": ["আগ্রা"],  # Agra
        "1271951": ["ফরিদাবাদ"],  # Faridabad
        "1258847": ["রাজকোট"],  # Rājkot
        "1268295": ["কল্যাণ"],  # Kalyān
        "1263214": ["মিরাট", "মীরাট"],  # Meerut
        "1272979": ["ধানবাদ"],  # Dhanbad
        "1253405": ["বারাণসী", "বেনারস", "কাশী", "বারানসি"],  # Varanasi
        "1278994": ["প্রয়াগরাজ", "এলাহাবাদ"],  # Prayagraj
        "1253102": ["বিশাখাপত্তনম", "ভাইজাগ"],  # Visakhapatnam
        "1270583": ["গোয়ালিয়র"],  # Gwalior
        "1266049": ["কোটা"],  # Kota
        "1256436": ["শোলাপুর", "সোলাপুর"],  # Sholapur
        "1254388": ["তিরুচিরাপল্লী"],  # Tiruchirappalli
        "1279017": ["আলিগড়", "আলীগড়"],  # Alīgarh
        "1277013": ["বেরেলি", "বরেলি"],  # Bareilly
        "1253184": ["বিজয়ওয়াড়া"],  # Vijayawada
        "1262321": ["মাইসোর", "মহীশুর"],  # Mysuru
        "1271476": ["গৌহাটি"],  # Guwahati
        "1270642": ["গুরগাঁও"],  # Gurugram
        "1254163": ["ত্রিবান্দ্রম"],  # Thiruvananthapuram
        "1273874": ["কোচিন"],  # Kochi
        "1259425": ["পুদুচেরি", "পন্ডিচেরি"],  # Puducherry
        "1276058": ["ভাটপাড়া"],  # Bhātpāra
        "1348843": ["মহেশতলা"],  # Maheshtala
        "1260482": ["পানিহাটি"],  # Pānihāti
        "1268257": ["কামারহাটি"],  # Kāmārhāti
        "1277065": ["বারাসাত", "বারাসত"],  # Bārāsat
        "1263220": ["মেদিনীপুর"],  # Medinīpur
        "1277508": ["বালুরঘাট"],  # Bālurghāt
        "1277100": ["ব্যারাকপুর"],  # Bārākpur
        "1272648": ["ডিব্রুগড়"],  # Dibrugarh
        "1276759": ["বসিরহাট"],  # Basirhat City
        "1277264": ["বাঁকুড়া"],  # Bānkura
        "1344377": ["হলদিয়া"],  # Haldia
        "1259009": ["রায়গঞ্জ"],  # Rāiganj
        "1266976": ["খড়গপুর"],  # Kharagpur
        "1269723": ["মালদহ", "ইংরেজবাজার"],  # Malda
        "1273467": ["দার্জিলিং"],  # Dārjiling
        "1266436": ["কোচবিহার"],  # Koch Bihār
        "1269388": ["জলপাইগুড়ি"],  # Jalpāiguri
        # Pakistan, Nepal, the Maldives and Myanmar.
        "1179400": ["ফয়সালাবাদ"],  # Faisalabad
        "1177662": ["গুজরানওয়ালা"],  # Gujranwala
        "1169825": ["মুলতান"],  # Multan
        "1176734": ["হায়দ্রাবাদ"],  # Hyderabad
        "1183880": ["বাহাওয়ালপুর"],  # Bahawalpur
        "1166000": ["সারগোধা"],  # Sargodha
        "1283240": ["কাঠমাণ্ডু"],  # Kathmandu
        "1298824": ["রেঙ্গুন", "ইয়াঙ্গুন"],  # Yangon
        "6611854": ["নেপিডো", "নেপিদো"],  # Nay Pyi Taw
        "1295765": ["আকিয়াব"],  # Sittwe
        "1735158": ["পেটালিং জায়া"],  # Petaling Jaya
        # Europe.
        "264371": ["এথেন্স"],  # Athens
        "734077": ["থেসালোনিকি"],  # Thessaloníki
        "2761369": ["ভিয়েনা"],  # Vienna
        "756135": ["ওয়ারশো"],  # Warsaw
        "792680": ["বেলগ্রেড"],  # Belgrade
        "683506": ["বুখারেস্ট"],  # Bucharest
        "625144": ["মিনস্ক"],  # Minsk
        "786714": ["প্রিস্টিনা"],  # Pristina
        "785842": ["স্কোপিয়ে"],  # Skopje
        "6691831": ["ভ্যাটিকান সিটি"],  # Vatican City
        "2993458": ["মোনাকো"],  # Monaco
        "2655603": ["বার্মিংহাম"],  # Birmingham
        "2654993": ["ব্র্যাডফোর্ড", "ব্রাডফোর্ড"],  # Bradford
        "2644688": ["লিডস"],  # Leeds
        "2644668": ["লেস্টার"],  # Leicester
        "2643339": ["লুটন"],  # Luton
        "2638077": ["শেফিল্ড"],  # Sheffield
        "2654675": ["ব্রিস্টল"],  # Bristol
        "2641170": ["নটিংহ্যাম", "নটিংহাম"],  # Nottingham
        "2641022": ["ওল্ডহাম"],  # Oldham
        "2644210": ["লিভারপুল"],  # Liverpool
        "2652221": ["কভেন্ট্রি"],  # Coventry
        "2886242": ["কোলন"],  # Köln
        "2935517": ["ডর্টমুন্ড"],  # Dortmund
        "2995469": ["মার্সেই"],  # Marseille
        "2996944": ["লিওঁ", "লিয়োঁ"],  # Lyon
        "2972315": ["তুলুজ"],  # Toulouse
        "2998324": ["লিল"],  # Lille
        "2973783": ["স্ট্রাসবুর্গ", "স্ত্রাসবুর"],  # Strasbourg
        "3031582": ["বর্দো"],  # Bordeaux
        "2747891": ["রটারডাম"],  # Rotterdam
        "2747373": ["দ্য হেগ", "হেগ"],  # The Hague
        "2523920": ["পালেরমো"],  # Palermo
        "3164603": ["ভেনিস"],  # Venice
        "3181928": ["Bologna (বোলোনিয়া)"],  # Bologna
        "3176219": ["জেনোয়া"],  # Genoa
        "3181554": ["ব্রেসিয়া", "ব্রেশিয়া"],  # Brescia
        "2509954": ["ভ্যালেন্সিয়া", "বালেনসিয়া"],  # Valencia
        "2510911": ["সেভিয়া", "সেভিল"],  # Sevilla
        "2514256": ["মালাগা"],  # Málaga
        "698740": ["ওদেসা", "ওডেসা"],  # Odesa
        "706483": ["খারকিভ"],  # Kharkiv
        "702550": ["লভিভ"],  # Lviv
        # East Asia and America.
        "1856057": ["নাগোয়া"],  # Nagoya
        "1848354": ["ইয়োকোহামা"],  # Yokohama
        "1821274": ["মাকাও", "ম্যাকাও"],  # Macau
        "2028462": ["উলানবাটর", "উলান বাটর"],  # Ulan Bator
        "4140963": ["ওয়াশিংটন ডিসি"],  # Washington
        "5133273": ["কুইন্স"],  # Queens
        "5125771": ["ম্যানহাটন"],  # Manhattan
        "5110266": ["ব্রঙ্কস"],  # The Bronx
        "5102466": ["প্যাটারসন"],  # Paterson
        "5110629": ["বাফেলো"],  # Buffalo
        "6077243": ["মন্ট্রিয়ল", "মন্ট্রিঅল"],  # Montréal
        "5913490": ["ক্যালগারি"],  # Calgary
        "3652462": ["কিটো"],  # Quito
        "3489854": ["কিংস্টন"],  # Kingston
    },
    "fa": {
        # Iran.
        "124665": ["مشهد مقدس"],  # Mashhad
        "120292": ["شهر قدس"],  # Qods
        "6657205": ["فردیس"],  # Fardīs
        "122285": ["نیشاپور"],  # Neyshābūr
        "117574": ["سنه"],  # Sanandaj
        # Afghanistan.
        "1147540": ["بغلان"],  # Baghlān
        "1137168": ["خان‌آباد"],  # Khanabad
        "1121381": ["یکاولنگ"],  # Bāzār-e Yakāwlang
        "1127110": ["سرپل", "سر پل"],  # Sar-e Pul
        "1142330": ["استالف"],  # Istālif
        "1147489": ["Bahārak (بهارک)"],  # Bahārak
        "1135689": ["قندوز (کندز)", "قندوز (کندوز)"],  # Kunduz
        "1138336": ["کندهار"],  # Kandahār
        # Arabia and the Gulf.
        "104515": ["مکه مکرمه"],  # Makkah
        "109223": ["مدینه منوره"],  # Madinah
        "109571": ["هفوف", "الهفوف", "احساء"],  # Al Hufūf
        "106297": ["حفر الباطن"],  # Hafar Al-Batin
        "109435": ["جبیل"],  # Al Jubayl
        "100425": ["ینبع"],  # Yanbu
        "101732": ["عنیزه"],  # Unaizah
        "291074": ["رأس‌الخیمه", "رأس الخیمه"],  # Ras Al Khaimah
        "292878": ["فجیره"],  # Fujairah
        "11524601": ["جبل علی"],  # Jebel Ali
        "292223": ["دوبی"],  # Dubai
        "285787": ["شهر کویت"],  # Kuwait City
        "13512674": ["لوسیل"],  # Lusail
        # Iraq, Syria and Palestine.
        "281184": ["بیت‌المقدس", "اورشلیم (قدس شریف)"],  # Jerusalem
        "98860": ["نجف اشرف"],  # Najaf
        "94824": ["کربلای معلی"],  # Karbala
        "95005": ["Kelar (کلار)"],  # Kelar
        "169389": ["ادلب"],  # Idlib
        "170017": ["حماه"],  # Ḩamāh
        "273140": ["جونیه"],  # Jounieh
        # Africa.
        "2501152": ["قسنطینه"],  # Constantine
        "2477461": ["تبسه"],  # Tébessa
        "2503826": ["بسکره"],  # Biskra
        "2505329": ["بجایه"],  # Béjaïa
        "2479536": ["سکیکده"],  # Skikda
        "2485801": ["ورقله"],  # Ouargla
        "2505530": ["بشار"],  # Béchar
        "2488835": ["مدیه"],  # Médéa
        "2481007": ["سیدی بلعباس"],  # Sidi Bel Abbes
        "2542051": ["Mohammedia (محمدیه)"],  # Mohammedia
        "2462881": ["العیون"],  # Laayoune
        "148730": ["زنگبار"],  # Zanzibar
        "2335204": ["کانو"],  # Kano
        # Turkey and the Caucasus.
        "314830": ["غازی عینتاب", "غازی‌عنتاب", "عینتاب"],  # Gaziantep
        "747323": ["اسن‌یورت"],  # Esenyurt
        "613607": ["کوتائیسی"],  # Kutaisi
        "613074": ["مارنئولی"],  # Marneuli
        "147611": ["لریک"],  # Lerik
        # Central Asia.
        "1526273": ["نورسلطان", "نور سلطان"],  # Astana
        "1526384": ["آلماتی", "آلما آتا"],  # Almaty
        "610612": ["آکتاو"],  # Aktau
        "610529": ["آتیرائو"],  # Atyrau
        "608668": ["اورال"],  # Oral
        "1517945": ["ترکستان"],  # Turkistan
        "1520240": ["پاولودار"],  # Pavlodar
        "1519928": ["قوستانای"],  # Kostanay
        "1528121": ["قاراقول"],  # Karakol
        "1527592": ["نارین"],  # Naryn
        "1527299": ["تالاس"],  # Talas
        "1528735": ["باتکن"],  # Batken
        "1513131": ["Navoiy (نوایی)"],  # Navoiy
        "1514210": ["چیرچیق"],  # Chirchiq
        "1514581": ["آنگرن"],  # Angren
        "162183": ["اشک‌آباد"],  # Ashgabat
        # South Asia.
        "1164909": ["سیالکوت"],  # Sialkot
        "1183880": ["بهاولپور"],  # Bahawalpur
        "1166548": ["ساهیوال"],  # Sahiwal
        "1183460": ["بنو"],  # Bannu
        "1165221": ["شیخوپوره"],  # Shekhupura
        "1167528": ["کوئته"],  # Quetta
        "1275339": ["مومبای", "بمبیی"],  # Mumbai
        "1264527": ["چنئی", "مدرس"],  # Chennai
        "1275004": ["کلکتا"],  # Kolkata
        "1277333": ["بنگالورو"],  # Bengaluru
        "1278994": ["الله‌آباد"],  # Prayagraj
        "1269843": ["حیدرآباد دکن"],  # Hyderabad
        "1200109": ["غازی‌پور"],  # Gazipur
        "1298824": ["رانگون"],  # Yangon
        # East Asia.
        "1715348": ["داوائو"],  # Davao
        "1717512": ["سبو"],  # Cebu City
        # Europe.
        "703448": ["کیف"],  # Kyiv
        "2886242": ["کلن"],  # Köln
        "2825297": ["اشتوتگارت"],  # Stuttgart
        "2928810": ["اسن"],  # Essen
        "2935517": ["دورتموند"],  # Dortmund
        "2934691": ["دویسبورگ"],  # Duisburg
        "2910831": ["هانوفر"],  # Hannover
        "2861650": ["نورنبرگ"],  # Nuremberg
        "3247449": ["آخن"],  # Aachen
        "2921466": ["گلزنکیرشن"],  # Gelsenkirchen
        "2947416": ["بوخوم"],  # Bochum
        "2805753": ["ووپرتال"],  # Wuppertal
        "2949186": ["بیلفلد"],  # Bielefeld
        "2954172": ["آگسبورگ"],  # Augsburg
        "2891122": ["کیل"],  # Kiel
        "2778067": ["گراتس"],  # Graz
        "2766824": ["سالزبورگ", "زالتسبورگ"],  # Salzburg
        "2775220": ["اینسبروک"],  # Innsbruck
        "2657896": ["زوریخ"],  # Zürich
        "2660646": ["ژنو"],  # Geneva
        "2661604": ["بازل"],  # Basel
        "2659994": ["لوزان"],  # Lausanne
        "3172394": ["ناپل"],  # Naples
        "3165524": ["Turin (تورین)"],  # Turin
        "2523920": ["پالرمو"],  # Palermo
        "3176219": ["جنوا"],  # Genoa
        "3181928": ["Bologna (بولونیا)"],  # Bologna
        "3176959": ["فلورانس"],  # Florence
        "3164603": ["ونیز"],  # Venice
        "3181554": ["برشا"],  # Brescia
        "2509954": ["والنسیا"],  # Valencia
        "2510911": ["سویل", "سویا"],  # Sevilla
        "2514256": ["مالاگا"],  # Málaga
        "2517117": ["گرانادا", "غرناطه"],  # Granada
        "3104324": ["ساراگوسا"],  # Zaragoza
        "2513416": ["مورسیا"],  # Murcia
        "2521886": ["آلمریا"],  # Almería
        "6362987": ["سبته", "سئوتا"],  # Ceuta
        "2513947": ["ملیله"],  # Melilla
        "2735943": ["پورتو"],  # Porto
        "2797656": ["خنت", "گنت"],  # Gent
        "2792413": ["لیژ"],  # Liège
        "2800481": ["شارلروا"],  # Charleroi
        "2745912": ["اوترخت"],  # Utrecht
        "3137115": ["استاوانگر"],  # Stavanger
        "660158": ["اسپو"],  # Espoo
        "634963": ["تامپره"],  # Tampere
        "633679": ["Turku (تورکو)"],  # Turku
        "2639577": ["Reading (ردینگ)"],  # Reading
        "2651347": ["دربی"],  # Derby
        "2639912": ["پرستون"],  # Preston
        "498817": ["سن پترزبورگ"],  # Saint Petersburg
        # America.
        "4140963": ["واشینگتن", "واشنگتن"],  # Washington
        "5392171": ["سن خوزه"],  # San Jose
        "5907364": ["برمپتون"],  # Brampton
    },
    "fr": {
        # Arabia, Iraq and the Levant.
        "108410": ["Ryad"],  # Riyadh
        "101628": ["Tabouk"],  # Tabuk
        "109571": ["Hofouf"],  # Al Hufūf
        "100425": ["Yanbou"],  # Yanbu
        "292223": ["Doubaï"],  # Dubai
        "292968": ["Abou Dhabi"],  # Abu Dhabi
        "98463": ["Souleymaniye"],  # Sulaymaniyah
        "98854": ["Nassiriya"],  # Nasiriyah
        "96994": ["Dohouk"],  # Dihok
        "250774": ["Akaba"],  # Aqaba
        "281184": ["Al-Qods"],  # Jerusalem
        "281124": ["Khan Younès"],  # Khān Yūnis
        "295721": ["Saint-Jean-d'Acre"],  # Acre
        # The Nile and the Maghreb.
        "360686": ["Minieh"],  # Minya
        "349076": ["Choubra El-Kheima"],  # Shubrā al Khaymah
        "360829": ["Mahalla el-Koubra"],  # Al Maḩallah al Kubrá
        "88962": ["Koufra"],  # Al Jawf
        "2218970": ["Zaouïa"],  # Az Zāwīyah
        # Turkey, Iran and Afghanistan.
        "745044": ["Istamboul"],  # Istanbul
        "124665": ["Machhad", "Mechhed"],  # Mashhad
        "128226": ["Kermanchah"],  # Kermanshah
        "1135689": ["Koundouz"],  # Kunduz
        # The rest of Asia.
        "1298824": ["Rangoun"],  # Yangon
        "1796236": ["Changhaï"],  # Shanghai
        "1529102": ["Ouroumtsi"],  # Ürümqi
        "162183": ["Achkhabad"],  # Ashgabat
        "584923": ["Soumgaït"],  # Sumgayit
        "1486209": ["Iekaterinbourg"],  # Yekaterinburg
        "523523": ["Naltchik"],  # Nalchik
        "618426": ["Kichinev"],  # Chisinau
        # Europe and America.
        "734077": ["Salonique"],  # Thessaloníki
        "2512989": ["Palma de Majorque", "Majorque"],  # Palma
        "4335045": ["La Nouvelle-Orléans"],  # New Orleans
    },
    "hi": {
        # Arabia and the Gulf.
        "104515": ["मक्का मुकर्रमा"],  # Makkah
        "109223": ["मदीना मुनव्वरा"],  # Madinah
        "105343": ["जिद्दा"],  # Jeddah
        "108410": ["रियाध"],  # Riyadh
        "106281": ["हाइल"],  # Ha'il
        "103630": ["नजरान"],  # Najrān
        "109571": ["हुफूफ", "अल अहसा"],  # Al Hufūf
        "106297": ["हफर अल-बातिन"],  # Hafar Al-Batin
        "109435": ["जुबैल"],  # Al Jubayl
        "100425": ["यनबू"],  # Yanbu
        "292968": ["अबु धाबी", "आबू धाबी"],  # Abu Dhabi
        "291074": ["रास अल खैमाह"],  # Ras Al Khaimah
        "292878": ["फुजैराह"],  # Fujairah
        "11524601": ["जेबेल अली"],  # Jebel Ali
        "13512674": ["लुसैल"],  # Lusail
        "285787": ["कुवैत सिटी", "कुवैत शहर"],  # Kuwait City
        "287286": ["मस्कत"],  # Muscat
        # Iraq, Syria and Palestine.
        "94824": ["कर्बला"],  # Karbala
        "281184": ["यरूशलम", "जेरूसलम", "येरूशलम", "येरुशलम"],  # Jerusalem
        "169389": ["इदलिब"],  # Idlib
        "170063": ["अलेप्पो"],  # Aleppo
        "281133": ["गाज़ा"],  # Gaza
        "360630": ["कैरो"],  # Cairo
        "361058": ["अलेक्ज़ेंड्रिया"],  # Alexandria
        "379252": ["खारतूम"],  # Khartoum
        "2542997": ["माराकेश"],  # Marrakesh
        "2553604": ["कैसाब्लांका"],  # Casablanca
        # Turkey, Iran and Central Asia.
        "745044": ["इस्तानबुल"],  # Istanbul
        "128747": ["करज"],  # Karaj
        "1512569": ["ताशकंद"],  # Tashkent
        "1216265": ["समरकंद"],  # Samarkand
        "1526384": ["अल्माटी", "अलमाटी"],  # Almaty
        "1138336": ["कंधार", "कन्धार"],  # Kandahār
        # India.
        "1275339": ["मुंबई", "बंबई", "बम्बई", "बॉम्बे"],  # Mumbai
        "1275004": ["कलकत्ता"],  # Kolkata
        "1264527": ["मद्रास", "चेन्नै"],  # Chennai
        "1277333": ["बैंगलोर", "बंगलौर", "बंगलोर", "बेंगलूरु", "बंगलुरु"],  # Bengaluru
        "1261481": ["नयी दिल्ली"],  # New Delhi
        "1278994": ["इलाहाबाद"],  # Prayagraj
        "1253405": ["बनारस", "काशी"],  # Varanasi
        "1253573": ["बड़ौदा"],  # Vadodara
        "1259229": ["पूना"],  # Pune
        "1270642": ["गुड़गांव"],  # Gurugram
        "1254163": ["तिरुवनंतपुरम", "त्रिवेंद्रम", "त्रिवेन्द्रम"],  # Thiruvananthapuram
        "1273874": ["कोचीन", "कोचि"],  # Kochi
        "1265873": ["कोझिकोड", "कालीकट"],  # Kozhikode
        "1263780": ["मंगलुरु", "मंगलौर", "मैंगलोर"],  # Mangaluru
        "1276533": ["बेलगावी", "बेलगाम"],  # Belagavi
        "1270752": ["कलबुर्गी", "गुलबर्गा"],  # Kalaburagi
        "1259425": ["पुडुचेरी", "पांडिचेरी"],  # Puducherry
        "1274746": ["चंडीगढ़"],  # Chandigarh
        "1271476": ["गौहाटी"],  # Guwahati
        "1256436": ["शोलापुर"],  # Sholapur
        "1254388": ["त्रिची"],  # Tiruchirappalli
        "1253102": ["विशाखापट्टनम", "विजाग", "विशाखापटनम"],  # Visakhapatnam
        "1273313": ["देहरादून"],  # Dehradun
        "1269300": ["टाटानगर"],  # Jamshedpur
        "1269743": ["इन्दौर"],  # Indore
        "1268782": ["जालंधर", "जालन्धर"],  # Jalandhar
        "1273865": ["कोयंबटूर", "कोयम्बटूर", "कोयम्बत्तूर"],  # Coimbatore
        "1261731": ["नाशिक"],  # Nashik
        "1262321": ["मैसूरु"],  # Mysuru
        "1269920": ["हुबळी", "हुब्बल्ली"],  # Hubballi
        "1253993": ["उदगमंडलम"],  # Ooty
        "1253914": ["उज्जयिनी"],  # Ujjain
        "1267995": ["कानपूर"],  # Kanpur
        "1254361": ["तिरुनेलवेली"],  # Tirunelveli
        "1258932": ["राजामुंद्री", "राजमहेंद्रवरम"],  # Rajamahendravaram
        "1260607": ["पंजिम"],  # Panjim
        "1276509": ["बेल्लारी"],  # Ballari
        "1254089": ["तुमकुर"],  # Tumkūr
        "1256515": ["शिवमोग्गा"],  # Shivamogga
        "1275701": ["बीजापुर", "विजयपुर"],  # Vijayapura
        "1279159": ["अजमेर शरीफ"],  # Ajmer
        # India's neighbours.
        "1185188": ["रंगपुर"],  # Rangpur
        "1185128": ["राजशाही"],  # Rajshahi
        "1205733": ["चटगांव"],  # Chattogram
        "1336134": ["कॉक्स बाजार"],  # Cox’s Bāzār
        "1174872": ["करांची"],  # Karachi
        "1283240": ["काठमाण्डू", "काठमांडौ", "काठमाण्डौ"],  # Kathmandu
        "1248991": ["कोलम्बो"],  # Colombo
        "1298824": ["रंगून"],  # Yangon
        "6611854": ["नेपीडॉ", "नेपिडो"],  # Nay Pyi Taw
        # The rest of the world.
        "524901": ["मॉस्को"],  # Moscow
        "1816670": ["पेइचिंग"],  # Beijing
        "1735161": ["कुआलालंपुर", "क्वालालंपुर"],  # Kuala Lumpur
        "4140963": ["वॉशिंगटन", "वाशिंगटन डीसी"],  # Washington
        "5128581": ["न्यूयार्क"],  # New York City
        "5392171": ["सैन होज़े"],  # San Jose
        "2643743": ["लन्दन"],  # London
        "2655524": ["ब्लैकबर्न"],  # Blackburn
        "2644668": ["लेस्टर"],  # Leicester
        "2988507": ["पैरिस"],  # Paris
        "2657896": ["ज्यूरिख"],  # Zürich
        "2660646": ["जिनेवा", "Geneva (जेनेवा)"],  # Geneva
        "2661604": ["बासेल"],  # Basel
        "3164603": ["Venice (वेनिस)"],  # Venice
        "3176959": ["फ्लोरेंस"],  # Florence
        "3172394": ["नेपल्स"],  # Naples
        "3165524": ["ट्यूरिन"],  # Turin
        "2886242": ["कोलोन"],  # Köln
        "2825297": ["स्टटगार्ट"],  # Stuttgart
        "2910831": ["हनोवर"],  # Hannover
        "2935517": ["डॉर्टमुंड"],  # Dortmund
        "2861650": ["नूर्नबर्ग"],  # Nuremberg
        "2946447": ["बॉन"],  # Bonn
        "2960316": ["लक्ज़मबर्ग"],  # Luxembourg
        "2509954": ["वालेंसिया"],  # Valencia
        "2510911": ["सेविला"],  # Sevilla
        "2517117": ["ग्रेनाडा"],  # Granada
        "2735943": ["पोर्टो"],  # Porto
        "6325494": ["क्यूबेक सिटी"],  # Québec
        "6324729": ["हैलिफ़ैक्स"],  # Halifax
        "2158177": ["मेलबोर्न", "मेलबर्न"],  # Melbourne
        "2322911": ["सोकोटो"],  # Sokoto
    },
    "id": {
        # Arabia, Iraq and the Levant.
        "104515": ["Mekah"],  # Makkah
        "105343": ["Jedah"],  # Jeddah
        "107968": ["Thaif"],  # Ta’if
        "285787": ["Kota Kuwait"],  # Kuwait City
        "71137": ["Shana'a"],  # Sanaa
        "99532": ["Bashrah"],  # Basrah
        "170654": ["Damsyik"],  # Damascus
        "281133": ["Kota Gaza"],  # Gaza
        # Africa.
        "361058": ["Aleksandria", "Iskandaria"],  # Alexandria
        "360502": ["Luksor"],  # Luxor
        "2553604": ["Kasablanka"],  # Casablanca
        "2542997": ["Marakesh"],  # Marrakesh
        # Turkey, Iran and the rest of Asia.
        "745044": ["Istambul"],  # Istanbul
        "115019": ["Syiraz"],  # Shiraz
        "122285": ["Naisabur"],  # Neyshābūr
        "1275004": ["Kalkuta"],  # Kolkata
        "1809858": ["Kanton"],  # Guangzhou
        "1734759": ["Malaka"],  # Malacca
        "1732752": ["Johor Baru"],  # Johor Bahru
        # Indonesia.
        "1642911": ["DKI Jakarta"],  # Jakarta
        "1641134": ["Krawang"],  # Karawang
        "1214369": ["Sidempuan", "Padangsidimpuan"],  # Padangsidempuan
        "1213547": ["Tanjungbalai (Tanjung Balai Asahan)"],  # Tanjungbalai
        "1214189": ["Percut Sei Tuan"],  # Percut
        "1639850": ["Semarapura"],  # Klungkung
        # Europe and America.
        "524901": ["Moskow"],  # Moscow
        "498817": ["Sankt Petersburg"],  # Saint Petersburg
        "2267057": ["Lisabon"],  # Lisbon
        "2761369": ["Wina"],  # Vienna
        "3530597": ["Kota Meksiko", "Meksiko"],  # Mexico City
    },
    "ms": {
        # Arabia and the Levant.
        "104515": ["Mekah"],  # Makkah
        "105343": ["Jedah"],  # Jeddah
        "284315": ["Baitlahm"],  # Bethlehem
        # The rest of Asia.
        "124665": ["Masyhad"],  # Mashhad
        "1512569": ["Tasykent"],  # Tashkent
        "1809858": ["Kanton"],  # Guangzhou
        "1607978": ["Patani"],  # Pattani
        "1608409": ["Narathiwat (Menara)"],  # Narathiwat
        "1610780": ["Haadyai"],  # Hat Yai
        "1606376": ["Setul"],  # Satun
        "1604870": ["Jala"],  # Yala
        "1215502": ["Bandar Aceh", "Acheh"],  # Banda Aceh
        # Malaysia.
        "1732752": ["Johor Baru"],  # Johor Bahru
        "1732869": ["Muar (Bandar Maharani)"],  # Muar
        "1732687": ["Batu Pahat (Bandar Penggaram)"],  # Batu Pahat
    },
    "tr": {
        # Arabia, Iraq and the Levant.
        "104515": ["Mekke-i Mükerreme"],  # Makkah
        "109223": ["Medine-i Münevvere"],  # Madinah
        "110336": ["Demmam"],  # Dammam
        "292913": ["El Ayn"],  # Al Ain City
        "285787": ["Kuveyt Şehri"],  # Kuwait City
        "79415": ["Hudeyde"],  # Al Ḩudaydah
        "91597": ["Sāmarrā’ (Samerra)"],  # Sāmarrā’
        "89570": ["Zaho"],  # Zaxo
        "173377": ["Al Qāmishlī (Kamışlı)"],  # Al Qāmishlī
        "170794": ["Deyr ez-Zor"],  # Deir ez-Zor
        "174018": ["El Bab"],  # Al Bāb
        "172082": ["Azez"],  # I‘zāz
        "172256": ["Ayn el-Arab"],  # ‘Ayn al ‘Arab
        "163808": ["Tedmür", "Tadmur (Palmira)"],  # Tadmur
        "169023": ["Cisr eş-Şuğur"],  # Jisr ash Shughūr
        "281184": ["Kudüs-ü Şerif"],  # Jerusalem
        "284315": ["Beytüllahim", "Beytlehem"],  # Bethlehem
        "281102": ["Refah"],  # Rafaḩ
        "281124": ["Han Yunus"],  # Khān Yūnis
        "283506": ["Cenin"],  # Janīn
        "293322": ["Taberiye"],  # Tiberias
        # Africa.
        "360502": ["Luksor"],  # Luxor
        "360761": ["Mansure"],  # Al Mansurah
        "350203": ["Reşit"],  # Rosetta
        "349340": ["Şarm El-Şeyh"],  # Sharm el-Sheikh
        "2210247": ["Trablusgarp"],  # Tripoli
        "2485926": ["Vahran"],  # Oran
        "2475687": ["Tlemsen"],  # Tlemcen
        "2467454": ["Sfaks"],  # Sfax
        "2473449": ["Kayrevan"],  # Kairouan
        "2470384": ["Cerbe"],  # Houmt Souk
        "2553604": ["Darülbeyda"],  # Casablanca
        "2542997": ["Merakeş"],  # Marrakesh
        "2542715": ["Miknas"],  # Meknes
        "2528910": ["Tetvan"],  # Tétouan
        # Iran and Afghanistan.
        "111453": ["Zencan"],  # Zanjan
        "132144": ["Hemedan"],  # Hamadān
        "119505": ["Kazvin"],  # Qazvin
        "111822": ["Yezd"],  # Yazd
        "1159301": ["Zahidan"],  # Zahedan
        "126972": ["Hoy"],  # Khūy
        "122285": ["Nişabur"],  # Neyshābūr
        "1133616": ["Mezar-ı Şerif"],  # Mazār-e Sharīf
        "1141269": ["Gazne"],  # Ghazni
        "1125444": ["Şibirgan"],  # Shibirghān
        # South and East Asia.
        "1269843": ["Hyderabad (Haydarabad)"],  # Hyderabad
        "1205733": ["Çittagong"],  # Chattogram
        "1298824": ["Rangun"],  # Yangon
        "1796236": ["Şangay"],  # Shanghai
        "1280037": ["Yarkent"],  # Shache
        # Central Asia, the Caucasus and Russia.
        "1216265": ["Semerkand"],  # Samarkand
        "1513604": ["Hive"],  # Xiva
        "1512979": ["Hokand"],  # Qo‘qon
        "1514879": ["Hocend", "Hucend"],  # Khujand
        "498817": ["Sankt Petersburg"],  # Saint Petersburg
        "532096": ["Mahaçkale"],  # Makhachkala
        "550478": ["Hasavyurt"],  # Khasavyurt
        "706483": ["Harkov", "Harkiv"],  # Kharkiv
        "694423": ["Akyar (Sivastopol)"],  # Sevastopol
        # The Balkans, Greece and Cyprus.
        "730435": ["Hasköy"],  # Haskovo
        "727079": ["İslimye"],  # Sliven
        "725578": ["Yanbolu"],  # Yambol
        "785058": ["Köprülü"],  # Veles
        "785380": ["Ustrumca"],  # Strumica
        "787157": ["İpek"],  # Pejë
        "791646": ["Gjakovë (Yakova)"],  # Gjakovë
        "784759": ["Ferizovik"],  # Ferizaj
        "3185728": ["Dıraç"],  # Durrës
        "3183719": ["Avlonya"],  # Vlorë
        "783148": ["Ergiri"],  # Gjirokastër
        "3204541": ["Banaluka"],  # Banja Luka
        "3193044": ["Podgoritsa"],  # Podgorica
        "3193161": ["Taşlıca"],  # Pljevlja
        "733840": ["İskeçe"],  # Xánthi
        "146384": ["Leymosun"],  # Limassol
        # Western Europe and America.
        "3094802": ["Krakov"],  # Kraków
        "2673730": ["Stokholm"],  # Stockholm
        "4560349": ["Filadelfiya"],  # Philadelphia
        "3530597": ["Meksiko Şehri"],  # Mexico City
        # Turkey.
        "316541": ["Diyarbekir"],  # Diyarbakır
    },
    "ur": {
        # Urdu: the same. With the spellings that a check of the list's Urdu names wrote down as in use beside the one chosen.
        # Arabia and the Gulf.
        "104515": ["مکہ مکرمہ"],  # Makkah
        "108410": ["الریاض"],  # Riyadh
        "109353": ["الخرج"],  # Al Kharj
        "109571": ["الہفوف", "الاحساء"],  # Al Hufūf
        "109101": ["المبرز"],  # Al Mubarraz
        "106297": ["حفر الباطن"],  # Hafar Al-Batin
        "109435": ["الجبیل", "جبیل"],  # Al Jubayl
        "100425": ["ینبع"],  # Yanbu
        "101732": ["عنیزہ"],  # Unaizah
        "107991": ["الثقبہ"],  # Thuqbah
        "292223": ["دوبئی"],  # Dubai
        "292968": ["ابو ظہبی"],  # Abu Dhabi
        "292261": ["دیرہ"],  # Dayrah
        "11524601": ["جبل علی"],  # Jebel Ali
        "12042053": ["مصفح"],  # Musaffah
        "13512674": ["لوسیل"],  # Lusail
        "285787": ["کویت سٹی", "کویت شہر"],  # Kuwait City
        "285704": ["السالمیہ", "سالمیہ"],  # As Sālimīyah
        "285811": ["الفحاحیل", "فحاحیل"],  # Al Faḩāḩīl
        "285778": ["المنقف"],  # Al Manqaf
        "412800": ["صباح السالم"],  # Şabāḩ as Sālim
        "290332": ["محرق", "المحرق"],  # Al Muharraq
        "288764": ["بوشر"],  # Bawshar
        "289011": ["Rustaq (رستاق)"],  # Rustaq
        "287830": ["عبری"],  # ‘Ibrī
        "288789": ["برکاء"],  # Barkā’
        "71137": ["صنعاء"],  # Sanaa
        # Iraq, Syria, Jordan, Lebanon and Palestine.
        "99532": ["بصرہ"],  # Basrah
        "95446": ["اربیل"],  # Erbil
        "98463": ["سلیمانیہ"],  # Sulaymaniyah
        "98854": ["ناصریہ"],  # Nasiriyah
        "99347": ["حلہ"],  # Al Hillah
        "99454": ["فلوجہ"],  # Al Fallūjah
        "96994": ["دہوک"],  # Dihok
        "98860": ["نجف اشرف"],  # Najaf
        "94824": ["کربلائے معلیٰ"],  # Karbala
        "172955": ["رقہ", "الرقہ"],  # Ar Raqqah
        "163345": ["طرطوس"],  # Ţarţūs
        "170592": ["دوما"],  # Dūmā
        "250774": ["عقبہ"],  # Aqaba
        "250258": ["السلط"],  # As Salţ
        "267008": ["Tyre (صور)"],  # Tyre
        "281184": ["بیت المقدس", "القدس"],  # Jerusalem
        "293253": ["یافا"],  # Jaffa
        "295620": ["عسقلان"],  # Ashkelon
        "281124": ["خان یونس"],  # Khān Yūnis
        "281129": ["جبالیہ", "جبالیا"],  # Jabālyā
        "282615": ["Nablus (نابلس)"],  # Nablus
        "281102": ["رفح"],  # Rafaḩ
        "281141": ["دیر البلح"],  # Dayr al Balaḩ
        "283506": ["جنین"],  # Janīn
        "282457": ["قلقیلیہ"],  # Qalqīlyah
        "281145": ["بیت لاہیا"],  # Bayt Lāhyā
        # Africa.
        "361320": ["فیوم", "الفیوم"],  # Al Fayyum
        "358448": ["دمنہور"],  # Damanhur
        "2216885": ["زاویہ"],  # Zawiya
        "2212771": ["صبراتہ"],  # Şabrātah
        "2501152": ["قسنطینہ"],  # Constantine
        "2542715": ["مکناس"],  # Meknes
        "2537763": ["سلا"],  # Salé
        "2558545": ["الحسیمہ"],  # Al Hoceïma
        "2542997": ["مراکش شہر"],  # Marrakesh
        "2462881": ["العیون"],  # Laayoune
        "53654": ["موگادیشو"],  # Mogadishu
        "344979": ["ادیس ابابا", "عدیس ابابا"],  # Addis Ababa
        "2244322": ["طوبیٰ"],  # Touba
        # Turkey, Iran and Afghanistan.
        "745044": ["استانبول"],  # Istanbul
        "304531": ["مرسین"],  # Mersin
        "738329": ["اسکودار"],  # Üsküdar
        "315368": ["ارزروم"],  # Erzurum
        "128747": ["کرج"],  # Karaj
        "128226": ["کرمانشاہ"],  # Kermanshah
        "118743": ["رشت"],  # Rasht
        "128234": ["کرمان"],  # Kerman
        "121801": ["ارومیہ"],  # Orūmīyeh
        "132144": ["ہمدان"],  # Hamadān
        "143127": ["اراک"],  # Arāk
        "143083": ["اردبیل"],  # Ardabīl
        "111453": ["زنجان"],  # Zanjan
        "117574": ["سنندج"],  # Sanandaj
        "127349": ["خرم آباد"],  # Khorramabad
        "128476": ["کاشان"],  # Kashan
        "122285": ["نیشابور"],  # Neyshābūr
        "124665": ["مشہد مقدس"],  # Mashhad
        "119208": ["قم المقدسہ"],  # Qom
        "1147513": ["بگرام"],  # Bagrām
        # Pakistan.
        "1167528": ["کوئٹا", "کویٹہ"],  # Quetta
        "1179400": ["لائلپور"],  # Faisalabad
        "1177662": ["گوجرانوالا", "گجرانوالہ"],  # Gujranwala
        "1166993": ["پنڈی"],  # Rawalpindi
        "1184370": ["عارف والہ"],  # Arifwala
        "1180281": ["ڈیرہ اسمٰعیل خان", "ڈی آئی خان"],  # Dera Ismail Khan
        "1180289": ["ڈی جی خان"],  # Dera Ghazi Khan
        "1168718": ["اوکاڑا"],  # Okara
        "1163965": ["ٹنڈو اللہ یار"],  # Tando Allahyar
        "1172128": ["لاڑکانا"],  # Larkana
        "1169116": ["بینظیر آباد", "بے نظیر آباد"],  # Nawabshah
        "1182092": ["بوریوالا", "بوریوالہ"],  # Burewala
        "1175088": ["کامونکے", "کاموکی"],  # Kamoke
        "1162959": ["امرکوٹ"],  # Umarkot
        "1170395": ["سوات"],  # Mingora
        "1169027": ["میرپور"],  # New Mirpur City
        "1163021": ["اباڑو"],  # Ubauro
        "1171305": ["ملیر چھاؤنی"],  # Malir Cantonment
        "12524485": ["حب چوکی"],  # Hub
        "1163967": ["ٹنڈو آدم خان"],  # Tando Adam
        "11124382": ["نوشہرہ کلاں"],  # Nowshera Kalan
        "1180983": ["چوہڑ کانہ"],  # Chuhar Kana
        "1162868": ["استا محمد"],  # Usta Muhammad
        "1179346": ["فروکہ"],  # Faruka
        "1164419": ["سکھیکے منڈی"],  # Sukheke Mandi
        "1172488": ["لدھیوالہ وڑائچ"],  # Ladhewala Waraich
        "1168889": ["Nok Kundi (نوک کنڈی)"],  # Nok Kundi
        "1341204": ["نوشہرہ چھاؤنی"],  # Nowshera Cantonment
        "1179757": ["دیر بالا", "اپر دیر"],  # Upper Dir
        "1164716": ["رحمانی نگر"],  # Sita Road
        "1170222": ["مٹھا ٹوانہ"],  # Mitha Tiwana
        "1175712": ["جیونی"],  # Jiwani
        "1172779": ["کولاچی"],  # Kulachi
        "1176889": ["ہنگورجہ"],  # Hingorja
        "11467709": ["چکسواڑی"],  # Chaksawari
        "1168652": ["پڈیدن"],  # Pad Idan
        "1346926": ["پی ای سی ایچ ایس"],  # Pakistan Employees Cooperative Housing Society
        "1163595": ["تھارو شاہ"],  # Tharu Shah
        "1180825": ["دھادر"],  # Dadhar
        # India.
        "1264527": ["چنئی", "چنائی", "مدراس"],  # Chennai
        "1275004": ["کولکتہ", "کولکاتا", "کلکتہ"],  # Kolkata
        "1277333": ["بینگلور", "بنگلورو"],  # Bengaluru
        "1275339": ["ممبی", "بمبئی"],  # Mumbai
        "1273294": ["دلی"],  # Delhi
        "1261481": ["نئی دہلی", "نئی دلی"],  # New Delhi
        "1264733": ["لکھنو", "لکھنئو"],  # Lucknow
        "1253573": ["وڈودرہ", "بڑودہ"],  # Vadodara
        "1278994": ["پریاگ راج"],  # Prayagraj
        "1273865": ["کوئمبٹور", "کوئمبتور"],  # Coimbatore
        "1259229": ["پونہ", "پونا"],  # Pune
        "1261731": ["ناشک"],  # Nashik
        "1253184": ["وجے واڑہ", "وجیواڑہ"],  # Vijayawada
        "1253102": ["ویشاکھاپٹنم", "ویزاگ"],  # Visakhapatnam
        "1253405": ["بنارس"],  # Varanasi
        "1254661": ["تھانہ"],  # Thāne
        "1269515": ["جیپور"],  # Jaipur
        "1272423": ["ڈومبیوالی", "ڈومبولی"],  # Dombivali
        "1264521": ["مدورئی", "مدورے"],  # Madurai
        "1254361": ["ترنل ویلی"],  # Tirunelveli
        "1270642": ["گروگرام"],  # Gurugram
        "1254163": ["ترواننت پورم", "تریویندرم"],  # Thiruvananthapuram
        "1273874": ["کوچین"],  # Kochi
        "1259425": ["پانڈیچیری", "پدوچیری", "پانڈچیری"],  # Puducherry
        "1271476": ["گواہاٹی"],  # Guwahati
        "1273313": ["دہرادون"],  # Dehradun
        "1278483": ["آرا"],  # Arrah
        "1253084": ["وزیانگرم"],  # Vizianagaram
        "1266976": ["کھرگپور"],  # Kharagpur
        "8740322": ["ردر پور"],  # Rudrapur
        "1275812": ["بھوج"],  # Bhuj
        "1276393": ["بیتیا"],  # Bettiah
        "1269939": ["نرمداپورم"],  # Narmadapuram
        "1273626": ["میدنی نگر"],  # Medininagar
        "1269217": ["جاورا"],  # Jaora
        "1268761": ["جنیر"],  # Junnar
        "1262510": ["مونڈگوڈ"],  # Mundgod
        "1266049": ["کوٹا"],  # Kota
        "1256436": ["سولاپور", "سولہ پور"],  # Sholapur
        "1269920": ["ہوبلی"],  # Hubballi
        "1275817": ["بھونیشور"],  # Bhubaneswar
        "1272866": ["دھراوی"],  # Dhārāvi
        "1348843": ["مہیش تلہ"],  # Maheshtala
        "1258932": ["راجامنڈری"],  # Rajamahendravaram
        "1275637": ["بیلاسپور"],  # Bilāspur
        "1275960": ["بھیلواڑہ"],  # Bhilwara
        "1273800": ["کڈپہ"],  # Kadapa
        "1256515": ["شیموگا", "شموگا"],  # Shivamogga
        "1254089": ["ٹمکور"],  # Tumkūr
        "1277029": ["بردھمان"],  # Barddhamān
        "1277065": ["باراسات"],  # Bārāsat
        "1269771": ["امفال"],  # Imphal
        "7302826": ["ایل بی نگر"],  # Lal Bahadur Nagar
        "1277082": ["برا نگر"],  # Baranagar
        "1278985": ["الپی"],  # Alappuzha
        "1271685": ["سری گنگا نگر"],  # Sri Ganganagar
        "1259012": ["رائے چور"],  # Rāichūr
        "1256422": ["سیرام پور"],  # Shrīrāmpur
        "1262395": ["مرواڑہ"],  # Murwāra
        "1252797": ["یمنا نگر"],  # Yamuna Nagar
        "1274353": ["چھپرا"],  # Chāpra
        "1267031": ["کھنڈوہ"],  # Khandwa
        "1275899": ["بھیوانی"],  # Bhiwāni
        "1264389": ["مہسانا"],  # Mahesāna
        "1255560": ["سوجان گڑھ"],  # Sūjāngarh
        "1256052": ["سرسہ"],  # Sirsa
        "1256451": ["شوپوری"],  # Shivpuri
        "1269910": ["ہوگلی"],  # Hugli
        "1274304": ["چھندواڑا"],  # Chhindwāra
        # Bangladesh, the Maldives and Myanmar.
        "1185241": ["ڈھاکا"],  # Dhaka
        "1205733": ["چٹوگرام"],  # Chattogram
        "1336134": ["کاکس بازار"],  # Cox’s Bāzār
        "1336140": ["جیسور"],  # Jessore
        "1185155": ["نارائن گنج"],  # Narayanganj
        "1203891": ["دیناج پور"],  # Dinajpur
        "1282027": ["مالے"],  # Male
        "6611854": ["نیپیداو"],  # Nay Pyi Taw
        "1298824": ["رنگون"],  # Yangon
        # The rest of Asia.
        "1701668": ["منیلا"],  # Manila
        "1692192": ["کوئزون سٹی", "کویزون شہر"],  # Quezon City
        "1679432": ["زمبوانگا"],  # Zamboanga
        "1684553": ["ٹیگیٹے"],  # Tagaytay
        "1668341": ["تائی پے", "تائپے"],  # Taipei
        "1850147": ["ٹوکیو", "توکیو"],  # Tokyo
        "1853909": ["اوساکا"],  # Osaka
        "1848354": ["یوکوہاما"],  # Yokohama
        "1856057": ["ناگویا"],  # Nagoya
        "1833747": ["اولسان"],  # Ulsan
        "2028462": ["اولان باتور"],  # Ulan Bator
        "1526273": ["آستانہ", "نور سلطان"],  # Astana
        "1526384": ["الماتے", "الما آتا"],  # Almaty
        "1221874": ["دوشنبہ"],  # Dushanbe
        "1512979": ["خوقند"],  # Qo‘qon
        "1513243": ["مرغیلان"],  # Marg‘ilon
        "1215957": ["ترمذ"],  # Tirmiz
        "611717": ["تبلیسی"],  # Tbilisi
        # Europe.
        "625144": ["منسک", "مینسک"],  # Minsk
        "618426": ["کیشیناو"],  # Chisinau
        "683506": ["بخارسٹ"],  # Bucharest
        "264371": ["ایتھنز"],  # Athens
        "734077": ["تھیسالونیکی"],  # Thessaloníki
        "3067696": ["پراگ"],  # Prague
        "756135": ["وارسا"],  # Warsaw
        "3081368": ["وروتسواف"],  # Wrocław
        "2618425": ["کوپن ہیگن"],  # Copenhagen
        "2624652": ["آرہوس"],  # Århus
        "2950159": ["برلن"],  # Berlin
        "2925533": ["فرینکفرٹ"],  # Frankfurt am Main
        "2935517": ["ڈورٹمنڈ"],  # Dortmund
        "2861650": ["نورنبرگ", "نیورمبرگ"],  # Nuremberg
        "2873891": ["Mannheim (مانہایم)"],  # Mannheim
        "2946447": ["بون"],  # Bonn
        "2947416": ["بوخم"],  # Bochum
        "2886242": ["کولن"],  # Köln
        "2761369": ["ویانا"],  # Vienna
        "2267057": ["لزبن"],  # Lisbon
        "792680": ["بلغراد"],  # Belgrade
        "787487": ["اوہرید"],  # Ohrid
        "6691831": ["ویٹیکن سٹی"],  # Vatican City
        "2655603": ["برمنگھم"],  # Birmingham
        "2643123": ["Manchester (مانچسٹر)"],  # Manchester
        "2644668": ["لیسٹر"],  # Leicester
        "2643339": ["لوٹن"],  # Luton
        "2638077": ["شیفیلڈ"],  # Sheffield
        "2653822": ["کارڈف"],  # Cardiff
        "2654675": ["برسٹل"],  # Bristol
        "2641170": ["نوٹنگھم", "ناٹنگھم"],  # Nottingham
        "2637627": ["سلاؤ"],  # Slough
        "2641022": ["اولڈہم"],  # Oldham
        "2655524": ["بلیک برن"],  # Blackburn
        "2655237": ["Bolton (بولٹن)"],  # Bolton
        "2644210": ["لیورپول", "لیور پول"],  # Liverpool
        "2652221": ["کوونٹری"],  # Coventry
        "2651347": ["ڈربی"],  # Derby
        "2640354": ["پیٹربرو", "پیٹربورو"],  # Peterborough
        "2646458": ["ہڈرزفیلڈ"],  # Huddersfield
        "2642607": ["مڈلزبرو"],  # Middlesbrough
        "2633691": ["وولورہیمپٹن"],  # Wolverhampton
        "2640729": ["اوکسفرڈ", "آکسفورڈ"],  # Oxford
        "2655984": ["بیلفاسٹ"],  # Belfast
        "2641673": ["نیو کیسل"],  # Newcastle upon Tyne
        "2639577": ["ریڈنگ"],  # Reading
        "2634677": ["واٹفورڈ"],  # Watford
        "2747891": ["روٹرڈیم"],  # Rotterdam
        "2747373": ["دی ہیگ", "ہیگ"],  # The Hague
        "3173435": ["میلان"],  # Milan
        "3165524": ["تورینو", "ٹورین"],  # Turin
        "3176219": ["جینوا", "جینووا"],  # Genoa
        "3181928": ["Bologna (بولونیا)"],  # Bologna
        "3181554": ["بریشیا"],  # Brescia
        "3164603": ["وینس"],  # Venice
        "3117735": ["میڈرڈ"],  # Madrid
        "2514256": ["مالاگا"],  # Málaga
        "3104324": ["سرقسطہ"],  # Zaragoza
        "2513416": ["مرسیہ"],  # Murcia
        "6362987": ["سبتہ"],  # Ceuta
        "706483": ["خارکیف"],  # Kharkiv
        # America and Australia.
        "4140963": ["واشنگٹن ڈی سی"],  # Washington
        "5110302": ["بروکلن"],  # Brooklyn
        "5133273": ["کوئینز"],  # Queens
        "5125771": ["مینہیٹن"],  # Manhattan
        "5110266": ["برونکس"],  # The Bronx
        "6077243": ["مونٹریال"],  # Montréal
        "6159905": ["سرے"],  # Surrey
        "3530597": ["میکسیکو شہر", "میکسیکو سٹی"],  # Mexico City
        "2158177": ["میلبورن"],  # Melbourne
    },
}


def clean(field: str) -> str:
    """Strip commas (and surrounding whitespace) so naive CSV split stays safe."""
    return field.replace(",", "").strip()


def fetch_text(url: str) -> str:
    with urllib.request.urlopen(url) as resp:
        return resp.read().decode("utf-8")


def writer(fh):
    """csv.writer that emits LF, matching the bundled files."""
    return csv.writer(fh, lineterminator="\n")


def alt_names_lines(local: str | None):
    """Yield alternateNamesV2.txt lines, from a local file or the download."""
    if local and local.endswith(".txt"):
        with open(local, encoding="utf-8") as fh:
            yield from fh
        return

    if local:
        path, tmp = local, None
    else:
        tmp = tempfile.NamedTemporaryFile(suffix=".zip", delete=False)
        print(f"downloading {ALTNAMES_URL}", file=sys.stderr)
        with urllib.request.urlopen(ALTNAMES_URL) as resp:
            while chunk := resp.read(1 << 20):
                tmp.write(chunk)
        tmp.close()
        path = tmp.name
    try:
        with zipfile.ZipFile(path) as zf, zf.open("alternateNamesV2.txt") as raw:
            yield from io.TextIOWrapper(raw, encoding="utf-8")
    finally:
        if tmp:
            os.unlink(tmp.name)


# Persian, Hindi and Malay names the snapshot would give a city that are not its name, by language and geonameId, each with
# its reason: the build leaves the city with no name in the language, so it shows its English one. A Wikidata label can
# be another city's name (Thai Nguyen labelled with Taiyuan's, Bukama with Nakama's), a former name the city's English
# name no longer is (Manas labelled Jalal-Abad), a part of the city or a place beside it, or a spelling too far from
# the name to read as it. Each was judged on 5 December 2026 from the item's labels, its fawiki or hiwiki title and the
# city's English name; where the right name was certain it is in NAME_FIXES instead. No id may be in both.
NAME_DROPS = {
    "fa": {
        "41428": "Padegan-e Manjil: the label names a marines' training centre",
        "1200109": "Gazipur: its own item's label writes Qazi with qaf; the name is Ghazi",
        "1279228": "Ahilyanagar: the label is Ahmednagar, its former name",
        "1528249": "Manas: the label is Jalal-Abad, the city's former name, not its English name",
        "1580240": "Hue: the label ends in a lone hamza, not how Persian writes the name",
        "1715348": "Davao: the label is Dabaw with a fatha; the title adds City",
        "1785738": "Yuncheng: the label and title read Yangcheng",
        "1796134": "Shangqiu: its own item's label reads Shangkiu, the pinyin q read as k",
        "1805953": "Jiaxing: the label and title read Jishang",
        "1806535": "Huzhou: the label and title read Huja",
        "1817993": "Anqing: the label and title read Anging",
        "2037346": "Fuxin: the label reads Faksin, the pinyin x read as ks",
        "11995100": "Bazhong: its own item's label reads Bazhang",
    },
    "hi": {
        "63795": "Burao: the label writes the letter RRA (U+0931), which Hindi does not use, and NFC keeps it composed",
        "128747": "Karaj: the label and the title read Kairaij",
        "135175": "Eslamabad-e Gharb: the label is Islamabad's name, without the city's Gharb",
        "209228": "Mbuji-Mayi: its own item's label is Gandajika, another city",
        "214481": "Kananga: the label is Mwene-Ditu, another city",
        "217834": "Bukama: the label is Nakama's name",
        "325579": "Ziway: the label is Batu, its other name, shared with Batu in Indonesia",
        "901344": "Ndola: the label is Nola's name",
        "1262783": "Morar: the label adds Cantt, not in its English name",
        "1264557": "Madhuban: the label names its assembly constituency",
        "1267537": "Katangi: the label names its assembly constituency",
        "1275582": "Etawa: the label is Bina, its twin town",
        "1283621": "Siddharthanagar: the label is Bhairahawa, another name",
        "1528249": "Manas: the label is Jalal-Abad, the city's former name, not its English name",
        "1566319": "Thai Nguyen: the label is Taiyuan's name",
        "1580240": "Hue: the label reads as the common Hindi word hue (became)",
        "1715348": "Davao: the label reads Dabau; the title adds City",
        "1733782": "Labuan: the label is Victoria, its town's name, not the city's English name",
        "1777077": "Cheras: the label is Balakong's name, a town beside it",
        "1783557": "Lintan Chengguanzhen: the label (Chengguan) leaves out its county and is Zhouqu's too",
        "1783956": "Zhouqu Chengguanzhen: the label (Chengguan) leaves out its county and is Lintan's too",
        "1789647": "Xichang: the label reads Zicheng",
        "1790353": "Xianyang: the label reads Ksinyang, the pinyin x read as ks",
        "1790923": "Wuxi: the label reads Wuksi",
        "1791388": "Wenzhou: the label reads Vanjau",
        "1793879": "Suizhou: the label (Suzhou) is neither city's name",
        "1794479": "Laixi: the label reads Laiksi, the pinyin x read as ks",
        "1796134": "Shangqiu: its own item's label reads Shangki",
        "1797353": "Quanzhou: the label reads Chinjhou",
        "1804208": "Leiyang: the label (Liyang) is neither Laiyang's nor Leiyang's name",
        "1804586": "Laiyang: the label (Liyang) is neither Laiyang's nor Leiyang's name",
        "1805953": "Jiaxing: the label reads Jiaksing, the pinyin x read as ks",
        "1807566": "Xingyi: the label reads Jingyi",
        "1808198": "Heze: the label reads Haize, a common Hindi word",
        "1845457": "Jeonju: the label reads Jeonyu",
        "2035261": "Qitaihe: the label reads Kavitahai",
        "2036389": "Jixi: the label reads Jikshi",
        "2037346": "Fuxin: the label reads Fuksin, the pinyin x read as ks",
        "2038300": "Benxi: the label reads Banksi",
        "2228373": "Maroua: the label reads Mura",
        "2322911": "Sokoto: the label reads Sikotau",
        "2388873": "Bimbo: the label reads Bimbau",
        "2595778": "Guediawaye: the label reads Gidiyuve",
        "3435103": "Curuzu Cuatia: the label is Goya's name",
        "3838650": "Rojas: the label is Caucete's name",
        "4005492": "Guadalupe: the label reads Gurlupe",
        "6992326": "Mohali: the label is Ajitgarh, another name",
        "10630003": "Xuzhou: the label (Suzhou) is neither city's name",
    },
    # Malay: the label is not the city's name, or the website's own checked name (site/cities.tsv, 4 December 2026)
    # is the English one and the file must not say otherwise. Each was judged on 18 December 2026 from the item's
    # English label, the label and the city's English name, and the accepted names were read beside their English
    # ones; the rest of the file wants a native read before release. Review 1 (19 December 2026) added the labels
    # that are another bundled town's name or a misspelling. A former name (Bangalore, Gulbarga, Port
    # Elizabeth) is kept: Malay uses it as an exonym, and one rule is easier to hold than a list of which. A label a
    # unit or place word already rejects needs no drop here.
    "ms": {
        "109223": "Madinah: the website's name is Madinah; the label is its full name, Madinah al-Munawwarah",
        "2800866": "Brussels: the website's name is Brussels; the label is Brussel, the Dutch form",
        "3439389": "Asuncion: the label names a volcano, Gunung Berapi, not the capital",
        "1563241": "Uong Bi: the label, Uong B, is cut short",
        "1263522": "Mariani: the label is Mariam Ismail's name, another item",
        "1562548": "Vinh Yen: the label is Long Xuyen, another Vietnamese city",
        "3437954": "Ita: the label is Itako, a Japanese city",
        "6822147": "Kasuga: the label is Kasugai, another Japanese city",
        "1265859": "Krishnanagar: the label is Krishnagiri, a city in Tamil Nadu",
        "1261470": "Neyyattinkara: the label reads Neykkarappatti, another place",
        "1255654": "Sri Dungargarh: the label reads Dungamal, another place",
        "2112309": "Katsuura: the label reads Katsura, another town",
        "7626291": "La Rinconada: the label adds Venezolana, the Venezuelan place's name",
        "3583334": "Santa Ana: the label has the unit word Perbandaran glued to it",
        "1268338": "Kalol: the label adds INA, a census code, and is Kalol's other twin's too",
        "1268339": "Kalol: the label adds INA, a census code, and is Kalol's other twin's too",
        "1253559": "Vaghodia: the label adds INA, a census code",
        "1264989": "Lawar Khas: the label adds NP, a census code",
        "1639500": "Kotamobagu: the label adds the place word Kota, which is part of the one-word name",
        "1777077": "Cheras: the label is Cheras Selatan, the Balakong item's name",
        "1771304": "Kampung Baru Balakong: the label is Cheras Selatan, the Balakong item's name",
        "1783557": "Lintan Chengguanzhen: the label (Chengguan) leaves out its county and is the others' too",
        "1783956": "Zhouqu Chengguanzhen: the label (Chengguan) leaves out its county and is the others' too",
        "1806651": "Chengguan: the label (Chengguan) leaves out its county and is the others' too",
        "1184845": "Ahmadpur East: the label puts Timur first; Malay puts a direction after the name",
        "1715348": "Davao: the label is Dabau, a spelling too far from the name; fa and hi drop it too",
        "1275582": "Etawa: the label is Bina Etawa, its twin town",
        "1269406": "Jalgaon Jamod: the label is Jalgaon, another bundled city's name, 101 km away",
        "1257093": "Sawar: the label is Sarwar, a bundled town 55 km away; the item is Sarwar's",
        "1854022": "Ono: the label is Onojo, the name of Onojo, a bundled city in Fukuoka",
        "3985604": "San Luis Rio Colorado: the label reads San Luis Roo Colorado",
        "1271883": "Firozpur: the label reads Fiozpur",
        "2483968": "Ras el Aioun: the label reads Ras Ei Aioun",
        "1261531": "Nellimarla: the label reads Nellimaria",
        "1276416": "Betamcherla: the label reads Bethamcheria",
        "1272375": "Doraha: the label reads Daroha",
        "294098": "Nazareth: the label reads Nazerath",
        "3868626": "Valparaiso: the label reads Balparaiso",
    },
}


# --- Persian, Hindi and Malay: Wikidata's labels, from the snapshots beside this script ---
#
# GeoNames' alternate names hold too few Persian and Hindi names, and too many of them wrong, to serve, so
# city-names-fa.csv and city-names-hi.csv come from Wikidata instead: the Persian and Hindi labels of the
# items that carry each bundled city's GeoNames id (P1566). tools/fetch-city-wikidata.py fetches them into
# WIKIDATA_SNAPSHOT (each label as Wikidata had it, the item's English label and coordinate, and the day
# it was fetched), and this script reads only that file, so a rebuild writes the same names without the
# network until the snapshot is fetched again. A label is a city's name only if it is written as its
# readers write a place name:
#   - Persian in Persian letters, after an Arabic keyboard's yeh (U+064A), alef maksura (U+0649) and kaf
#     (U+0643) are turned into the Persian yeh (U+06CC) and keheh (U+06A9), the zero-width non-joiner kept;
#     Hindi in Devanagari, in Unicode's composed form (NFC), where a nukta letter is the letter and the sign;
#   - with no qualifier: nothing in brackets, nothing after a comma (an ASCII, Arabic or Persian one), no
#     slash and no hyphen between spaces (two names, «तेस्फ़ा - कफ़्र शोक्र»), no word that names another kind of
#     place (a county, a province, a district: WIKIDATA_UNITS), and no word for a city, a town or another kind of
#     place that the city's English name does not hold (PLACE_WORDS);
#   - and not the English name itself.
# An item more than WIKIDATA_FAR_KM from the bundled point, or whose English label names another kind of place
# (EN_NOT_A_TOWN), is set aside as another place, even when it is the only item with the city's GeoNames id.
# Where several items are left (a city and its municipality, or its historic forerunner) and exactly one has the
# city's English name as its English label, that item alone speaks for the city; the labels left must then agree.
# A city with no label left keeps its English name, as a city with no name in GeoNames does in the other six.
# Malay (city-names-ms.csv) takes the same steps from its own snapshot, WIKIDATA_MS_SNAPSHOT (tools/fetch-city-wikidata-ms.py,
# the Malay label of the same items), with these differences: a label is a name only in Latin letters without marks, a
# space, a hyphen and an apostrophe (MALAY_ALLOWED); the unit words and place words are compared in lower case, and
# English place words (city, town, district) count as place words, since the Malay label is often the English one with a
# word added; and "english" is the same conservative comparison, so a marks-only difference is the site's NAME_FIXES job.
# NAME_FIXES' "fa", "hi" and "ms" win over the snapshot, as for the others.
WIKIDATA_LANGS = ["fa", "hi", "ms"]
WIKIDATA_SNAPSHOT = "tools/city-names-wikidata.tsv"
WIKIDATA_MS_SNAPSHOT = "tools/city-names-wikidata-ms.tsv"
WIKIDATA_FAR_KM = 50
# Where none of the items with a city's GeoNames id gives it a Persian or a Hindi name and the city is one of the 300
# most populous or a national capital, the snapshot may also hold the city's own item found another way (its match
# column says how: by its English Wikipedia title or Wikidata's search for its English name, and how far its
# coordinate lies from the bundled point): a settlement within WIKIDATA_SECOND_MATCH_KM, never a district, a
# province or a country of the same name. Shenzhen, Hong Kong, Baku and Madrid are such cities: Wikidata's main
# item for each carries no GeoNames id, or the one that does has no usable label. The same rules take its labels.
WIKIDATA_SECOND_MATCH_KM = 25

# Persian: the letters of the Persian alphabet, with the Arabic letters a Persian place name may keep (the
# hamza forms and teh marbuta), the harakat and the hamza above, the non-joiner, a space and a hyphen.
PERSIAN_ALLOWED = {chr(c) for c in list(range(0x0621, 0x063B)) + list(range(0x0641, 0x0649))} - {chr(0x0643)}
PERSIAN_ALLOWED |= {chr(c) for c in (0x067E, 0x0686, 0x0698, 0x06A9, 0x06AF, 0x06CC, 0x06C0, 0x0654, 0x200C)}
PERSIAN_ALLOWED |= {chr(c) for c in range(0x064B, 0x0653)} | {" ", "-"}
PERSIAN_FOLD = {chr(0x064A): chr(0x06CC), chr(0x0649): chr(0x06CC), chr(0x0643): chr(0x06A9)}
# Hindi: Devanagari's letters, vowel signs and signs (not its danda, digits or abbreviation sign), the
# joiners a conjunct may ask for, a space and a hyphen.
HINDI_ALLOWED = {chr(c) for c in list(range(0x0900, 0x0964)) + list(range(0x0971, 0x0980))}
HINDI_ALLOWED |= {chr(0x200C), chr(0x200D), " ", "-"}
# Malay: Latin letters without marks, a space, a hyphen and an apostrophe (the straight one; Wikidata's curly one is
# not taken, and a name that needs another letter is the English name's job).
MALAY_ALLOWED = set(string.ascii_letters) | {" ", "-", "'"}
WIKIDATA_ALLOWED = {"fa": PERSIAN_ALLOWED, "hi": HINDI_ALLOWED, "ms": MALAY_ALLOWED}
# Invisible direction marks some labels carry; they are left out, not a reason to drop the label.
DIRECTION_MARKS = {chr(c) for c in (0x061C, 0x200E, 0x200F, 0x202A, 0x202B, 0x202C, 0x202D, 0x202E)}
QUALIFIER_MARKS = set("(),/") | {chr(0x060C), chr(0x066C), chr(0xFF0C)}
# Words that make a label another kind of place's name: in Persian county, province, district, rural district,
# district (naahiye), region (mantaqe) and municipality; in Hindi district (both spellings), division, province (both
# spellings), tehsil, municipality and university.
WIKIDATA_UNITS = {
    "fa": {"\u0634\u0647\u0631\u0633\u062a\u0627\u0646", "\u0627\u0633\u062a\u0627\u0646", "\u0628\u062e\u0634", "\u062f\u0647\u0633\u062a\u0627\u0646",
           "\u0646\u0627\u062d\u06cc\u0647", "\u0645\u0646\u0637\u0642\u0647", "\u0634\u0647\u0631\u062f\u0627\u0631\u06cc"},
    "hi": {"\u091c\u093c\u093f\u0932\u093e", "\u091c\u093f\u0932\u093e", "\u092e\u0902\u0921\u0932",
           "\u092a\u094d\u0930\u093e\u0902\u0924", "\u092a\u094d\u0930\u093e\u0928\u094d\u0924", "\u0924\u0939\u0938\u0940\u0932",
           "\u0928\u0917\u0930\u092a\u093e\u0932\u093f\u0915\u093e", "\u0935\u093f\u0936\u094d\u0935\u0935\u093f\u0926\u094d\u092f\u093e\u0932\u092f"},
    # Malay, compared in lower case: district (daerah, jajahan, and Indonesia's kabupaten and kecamatan), state
    # (negeri), territory (wilayah), province (provinsi), council, municipality and university.
    # Also Brunei's mukim, Indonesia's distrik, Korea's kaunti (county), a temple (kuil), a base (pangkalan) and the
    # airport word (lapangan, as in Lapangan Terbang).
    "ms": {"daerah", "jajahan", "negeri", "wilayah", "majlis", "perbandaran", "universiti", "kabupaten", "kecamatan",
           "provinsi", "lapangan", "mukim", "distrik", "kaunti", "kuil", "pangkalan"},
}
# Words in an item's English label that make it another kind of place than a town: such an item is set aside, as a
# far one is (the University of Bandung Raya carries Bandung's GeoNames id).
EN_NOT_A_TOWN = {"university", "college", "school", "hospital", "district", "county", "borough", "arrondissement",
                 "governorate", "province", "prefecture", "region", "division", "subdistrict", "ward", "station",
                 "airport", "municipality", "area", "neighbourhood", "neighborhood", "tehsil", "mandal", "township",
                 "department", "canton", "microdistrict", "okrug", "oblast", "block", "railway", "church", "mosque",
                 "temple", "company", "insurance", "llc"}


def latin_key(name: str) -> str:
    """An English name as a comparison key: no marks, lowercase, no apostrophes, a hyphen as a space."""
    s = unicodedata.normalize("NFD", name)
    s = "".join(c for c in s if not unicodedata.combining(c)).lower()
    s = s.translate({ord(c): None for c in "'\u2019\u2018\u02bb\u02bc"}).replace("-", " ")
    s = s.translate(str.maketrans({"\u0131": "i", "\u0142": "l", "\u00f8": "o", "\u0111": "d", "\u00df": "ss"}))
    return " ".join(s.split())


# Words a label may add to the city's own name: city (shahr, shahrak, kalan-shahr, siti, taun; shahar, nagar, nagari,
# mahanagar, siti, taun), town and village (qasabe, rousta, qarye, komun; kasba, gaon, gram, panchayat, kamyun),
# cantonment (chhavni), county, district, province or state (kaunti, woluswali, welayat, ayalat; kaunti, rajya,
# pradesh), municipality (baladiyye; nigam, palika, mahanagarpalika) and port (bandar, port; bandargah, port). «شهر دبی»
# is "Dubai city" and «मैड्रिड शहर» "Madrid city", where the city is Dubai and Madrid: such a label is not taken
# ("place word") unless the city's English name holds the word too (PLACE_WORDS_LATIN), as Bandar-e Anzali's
# «بندر انزلی», Sadr City's «شهرک صدر» or Kansas City's «کانزاس سیتی» do. A word that is part of one written word
# is not a place word: Shahr-e Kord is «شهرکرد», Bulandshahr «बुलंदशहर». Where the city's fawiki or hiwiki title
# is its bare name, NAME_FIXES takes it (Dubai's «دبی», Bushehr's «بوشهر»).
PLACE_WORDS = {
    "fa": {
        "\u0634\u0647\u0631", "\u0634\u0647\u0631\u06a9", "\u06a9\u0644\u0627\u0646\u200c\u0634\u0647\u0631",
        "\u0633\u06cc\u062a\u06cc", "\u062a\u0627\u0648\u0646", "\u0642\u0635\u0628\u0647",
        "\u0631\u0648\u0633\u062a\u0627", "\u0631\u0648\u0633\u062a\u0627\u06cc", "\u0642\u0631\u06cc\u0647",
        "\u06a9\u0645\u0648\u0646", "\u06a9\u0627\u0646\u062a\u06cc", "\u0648\u0644\u0633\u0648\u0627\u0644\u06cc",
        "\u0648\u0644\u0627\u06cc\u062a", "\u0627\u06cc\u0627\u0644\u062a", "\u0628\u0644\u062f\u06cc\u0647",
        "\u0628\u0646\u062f\u0631", "\u067e\u0648\u0631\u062a",
    },
    "hi": {
        "\u0936\u0939\u0930", "\u0928\u0917\u0930", "\u0928\u0917\u0930\u0940",
        "\u092e\u0939\u093e\u0928\u0917\u0930", "\u0938\u093f\u091f\u0940", "\u091f\u093e\u0909\u0928",
        "\u0915\u0938\u094d\u092c\u093e", "\u0917\u093e\u0901\u0935", "\u0917\u093e\u0902\u0935",
        "\u0917\u094d\u0930\u093e\u092e", "\u092a\u0902\u091a\u093e\u092f\u0924",
        "\u0915\u092e\u094d\u092f\u0942\u0928", "\u091b\u093e\u0935\u0928\u0940",
        "\u0915\u093e\u0909\u0902\u091f\u0940", "\u0930\u093e\u091c\u094d\u092f",
        "\u092a\u094d\u0930\u0926\u0947\u0936", "\u0928\u093f\u0917\u092e", "\u092a\u093e\u0932\u093f\u0915\u093e",
        "\u092e\u0939\u093e\u0928\u0917\u0930\u092a\u093e\u0932\u093f\u0915\u093e",
        "\u092c\u0902\u0926\u0930\u0917\u093e\u0939", "\u092a\u094b\u0930\u094d\u091f",
    },
    # Malay, compared in lower case: city (bandar, bandaraya), town (pekan), village (kampung), fort or city (kota)
    # and port (pelabuhan). "Bandar Seri Begawan" and "Kota Kinabalu" keep their word, as their English names hold it.
    # Wikidata's Malay label is often the English one with a word added ("Zanzibar City", "City of Kisumu"), so the
    # English words count too.
    "ms": {"bandar", "bandaraya", "pekan", "kampung", "kota", "pelabuhan", "city", "town", "district", "county",
           "province", "municipality", "village", "munisipaliti"},
}
PLACE_WORDS_LATIN = ("city", "town", "shahr", "shahar", "nagar", "ciudad", "cite", "madinat", "kasba", "qasba",
                     "village", "gaon", "gram", "panchayat", "commune", "cantonment", "cantt", "county", "district",
                     "province", "pradesh", "state", "municipality", "nigam", "port", "bandar", "pelabuhan", "harbour",
                     "harbor", "bandaraya", "pekan", "kampung", "kota")


def adds_place_word(lang: str, name: str, english: str) -> bool:
    """True if [name] holds a word of PLACE_WORDS that the city's English name does not."""
    words = name.lower().split(" ") if lang == "ms" else name.split(" ")
    if not PLACE_WORDS[lang].intersection(words):
        return False
    key = latin_key(english)
    return not any(word in key for word in PLACE_WORDS_LATIN)


def wikidata_label(lang: str, label: str, english: str) -> tuple[str | None, str]:
    """[label] as the city's name in [lang], or None with the reason it is not one."""
    s = unicodedata.normalize("NFC", "".join(c for c in label if c not in DIRECTION_MARKS))
    if lang == "fa":
        s = s.translate(str.maketrans(PERSIAN_FOLD))
    s = " ".join(s.split())
    if not s:
        return None, "empty"
    if any(c in QUALIFIER_MARKS for c in s) or " - " in s:
        return None, "qualifier"
    if latin_key(s) == latin_key(english):
        return None, "english"
    if any(c not in WIKIDATA_ALLOWED[lang] for c in s):
        return None, "script"
    if any(word in WIKIDATA_UNITS[lang] for word in (s.lower() if lang == "ms" else s).split(" ")):
        return None, "unit"
    return s, "name"


def read_wikidata_snapshot(path: str) -> dict:
    """geonameId -> [{qid, fa, hi, ms, en, lat, lon, fetched, match}] from the snapshot, in its order. The ms cell is the
    item's label in WIKIDATA_MS_SNAPSHOT, empty where that file has none or does not exist."""
    items = {}
    malay = {}
    if os.path.exists(WIKIDATA_MS_SNAPSHOT):
        with open(WIKIDATA_MS_SNAPSHOT, encoding="utf-8") as fh:
            for line in fh:
                cells = line.rstrip("\n").split("\t")
                if not line.startswith("#") and len(cells) > 1 and cells[0] != "qid":
                    malay[cells[0]] = cells[1]
    with open(path, encoding="utf-8") as fh:
        lines = [line.rstrip("\n") for line in fh if not line.startswith("#")]
    header = lines[0].split("\t")
    for line in lines[1:]:
        if not line:
            continue
        row = dict(zip(header, line.split("\t")))
        row["ms"] = malay.get(row["qid"], "")
        items.setdefault(row["geonameId"], []).append(row)
    return items


def wikidata_names(cities: dict) -> tuple[dict, dict]:
    """lang -> geonameId -> name for WIKIDATA_LANGS, for [cities] (geonameId -> (English name, lat, lon)), and
    the count of each reason a label was not taken."""
    snapshot = read_wikidata_snapshot(WIKIDATA_SNAPSHOT)
    names = {lang: {} for lang in WIKIDATA_LANGS}
    reasons = {lang: {} for lang in WIKIDATA_LANGS}

    def far(gid, item, limit=WIKIDATA_FAR_KM):
        if not item["lat"]:
            return limit != WIKIDATA_FAR_KM  # a second match without a coordinate is not taken
        lat, lon = cities[gid][1], cities[gid][2]
        p = math.pi / 180
        a, b = float(item["lat"]), float(item["lon"])
        h = math.sin((a - lat) * p / 2) ** 2 + math.cos(lat * p) * math.cos(a * p) * math.sin((b - lon) * p / 2) ** 2
        return 12742 * math.asin(min(1.0, math.sqrt(h))) > limit

    def count(lang, why):
        reasons[lang][why] = reasons[lang].get(why, 0) + 1

    def take(gid, items, langs):
        """The one name the items' labels give the city in each of [langs], as the rules above take them."""
        english = cities[gid][0]
        near = [item for item in items if not far(gid, item)
                and not EN_NOT_A_TOWN.intersection(latin_key(item["en"]).split(" "))]
        if len(near) < len(items):
            for lang in langs:
                if any(item[lang] for item in items if item not in near):
                    count(lang, "far or not a town")
        if len(near) > 1:
            same = [item for item in near if latin_key(item["en"]) == latin_key(english)]
            if len(same) == 1:
                near = same
        for lang in langs:
            taken = set()
            for item in near:
                if not item[lang]:
                    continue
                name, why = wikidata_label(lang, item[lang], english)
                if name is not None and adds_place_word(lang, name, english):
                    name, why = None, "place word"
                if name is None:
                    count(lang, why)
                else:
                    taken.add(name)
            if len(taken) == 1:
                names[lang][gid] = taken.pop()
            elif len(taken) > 1:
                count(lang, "items disagree")

    for gid, items in snapshot.items():
        if gid not in cities:
            continue
        by_id = [item for item in items if item.get("match", "P1566") == "P1566"]
        take(gid, by_id, WIKIDATA_LANGS)
        # An item matched another way (WIKIDATA_SECOND_MATCH) speaks only for a language the GeoNames id's items left
        # without a name, so it never changes a name they give.
        second = [item for item in items if item not in by_id and not far(gid, item, WIKIDATA_SECOND_MATCH_KM)]
        if second:
            take(gid, second, [lang for lang in WIKIDATA_LANGS if gid not in names[lang]])
    for lang in WIKIDATA_LANGS:
        for gid in NAME_DROPS.get(lang, {}):
            if gid not in cities:
                print(f"name drop {lang} {gid} not applied: the city is not in the bundle", file=sys.stderr)
            elif names[lang].pop(gid, None) is not None:
                reasons[lang]["dropped by hand"] = reasons[lang].get("dropped by hand", 0) + 1
        for gid, name in NAME_FIXES.get(lang, {}).items():
            if gid not in cities:
                print(f"name fix {lang} {gid} ({name}) not applied: the city is not in the bundle", file=sys.stderr)
                continue
            names[lang][gid] = name
    return names, reasons


def write_wikidata_names(cities: dict) -> None:
    names, reasons = wikidata_names(cities)
    for lang in WIKIDATA_LANGS:
        path = f"{OUT_DIR}/city-names-{lang}.csv"
        with open(path, "w", newline="", encoding="utf-8") as fh:
            w = writer(fh)
            w.writerow(["id", "name"])
            for gid in sorted(names[lang], key=int):
                w.writerow([gid, unicodedata.normalize("NFC", names[lang][gid])])
        left = ", ".join(f"{why} {n}" for why, n in sorted(reasons[lang].items()))
        source = WIKIDATA_MS_SNAPSHOT if lang == "ms" else WIKIDATA_SNAPSHOT
        print(f"wrote {len(names[lang])} {lang} names to {path} from {source} (labels not taken: {left})",
              file=sys.stderr)


# --- Urdu's letters ---
# GeoNames' Urdu names are kept by many hands. Some were typed on an Arabic keyboard (پتوكى, with Arabic's kaf and alef
# maksura), some are the Arabic name as Arabic spells it (وهران), and some have the do-chashmi he ھ where the plain he ہ
# belongs: Lahore was لاھور, which nobody types. urdu_name puts right each letter that one letter of Urdu's stands for.
# A letter that needs a decision is not guessed at: finished_names stops the build and names the city, and a person writes
# its name in NAME_FIXES["ur"]. A taa marbuta is one: it is a he at the end of حماہ and a round taa in حومۃ السوق.
URDU_FOLD = {chr(0x064A): chr(0x06CC), chr(0x0649): chr(0x06CC), chr(0x0643): chr(0x06A9), chr(0x0647): chr(0x06C1)}
# What a name may hold: the alphabet, with hamza on its own and on alef, waw, yeh and he, and the round taa; the harakat and
# the superscript alef; a space, a hyphen, a full stop, a digit, and the comma before a state or a country.
URDU_ALLOWED = {chr(c) for c in list(range(0x0621, 0x063B)) + list(range(0x0641, 0x0649))}
URDU_ALLOWED -= {chr(c) for c in (0x0625, 0x0629, 0x0643, 0x0647)}
URDU_ALLOWED |= {chr(c) for c in (0x0679, 0x067E, 0x0686, 0x0688, 0x0691, 0x0698, 0x06A9, 0x06AF, 0x06BA, 0x06BE, 0x06C1,
                                  0x06C2, 0x06C3, 0x06CC, 0x06D2)}
URDU_ALLOWED |= {chr(c) for c in range(0x064B, 0x0653)} | {chr(0x0670), chr(0x060C), " ", "-", "."} | set(string.digits)
# The do-chashmi he only ever breathes on the consonant before it (بھ پھ تھ ٹھ جھ چھ دھ ڈھ رھ ڑھ کھ گھ لھ مھ نھ), with at
# most a haraka between the two. After anything else, and at a word's start, it was typed for the plain he.
URDU_BREATHED = "بپتٹجچدڈرڑکگلمن"
URDU_LONE_HE = re.compile(f"(?<![{URDU_BREATHED}])(?<![{URDU_BREATHED}][\u064B-\u0652])\u06BE")
# Alef with a hamza at a word's start, or after the article: Arabic writes أم البواقي, Urdu ام البواقی. Inside a word (جرأت)
# Urdu writes it too.
URDU_FIRST_ALEF = re.compile("(?<![^ -])(\u0627\u0644)?\u0623")


def urdu_name(name: str) -> str:
    """[name] in Urdu's letters, where another alphabet's letter stands for exactly one of them, with plain spaces."""
    s = unicodedata.normalize("NFC", name).translate(str.maketrans(URDU_FOLD))
    s = URDU_LONE_HE.sub(chr(0x06C1), s)
    s = URDU_FIRST_ALEF.sub(lambda m: (m[1] or "") + chr(0x0627), s)
    return unicodedata.normalize("NFC", " ".join(s.split()))


def finished_names(lang: str, names: dict, bundled) -> dict:
    """[names], geonameId -> the name GeoNames gave, as [lang]'s file holds them: Urdu's in Urdu's letters, then the
    hand-checked names of NAME_FIXES over them, which win over whatever GeoNames offered."""
    out = {gid: urdu_name(name) for gid, name in names.items()} if lang == "ur" else dict(names)
    for gid, name in NAME_FIXES.get(lang, {}).items():
        if gid in bundled:
            out[gid] = name
        else:
            print(f"name fix {lang} {gid} ({name}) not applied: the city is not in the bundle", file=sys.stderr)
    if lang == "ur":
        foreign = [f"{gid} ({out[gid]})" for gid in sorted(out, key=int) if not URDU_ALLOWED.issuperset(out[gid])]
        if foreign:
            sys.exit("a letter Urdu does not write is in these names; decide each in NAME_FIXES[\"ur\"]: " + ", ".join(foreign))
    return out


def write_names(lang: str, names: dict) -> None:
    """Writes [names], geonameId -> name, as the bundle's name file of [lang], a GeoNames language."""
    path = f"{OUT_DIR}/city-names-{lang}.csv"
    with open(path, "w", newline="", encoding="utf-8") as fh:
        w = writer(fh)
        w.writerow(["id", "name"])
        for gid in sorted(names, key=int):
            # In Unicode's composed form (NFC): GeoNames writes some Bengali nukta letters precomposed and
            # some Arabic marks out of their canonical order, and a name in two forms is two strings.
            w.writerow([gid, unicodedata.normalize("NFC", names[gid])])
    print(f"wrote {len(names)} {lang} names to {path}", file=sys.stderr)


# A name fix goes into its file as it stands, not through clean(), so it must already be what clean()
# would write: csv.writer would put a name with a comma in quotes, and the app, which takes everything
# after the id's comma as the name, would show them.
def check_name_fixes() -> None:
    for lang, fixes in NAME_FIXES.items():
        for gid, name in fixes.items():
            if clean(name) != name:
                sys.exit(f"name fix {lang} {gid} ({name!r}) has a comma or surrounding space")
            if unicodedata.normalize("NFC", name) != name:
                sys.exit(f"name fix {lang} {gid} ({name!r}) is not in Unicode's composed form (NFC)")
            if lang in WIKIDATA_LANGS and wikidata_label(lang, name, "")[0] != name:
                sys.exit(f"name fix {lang} {gid} ({name!r}) is not written as WIKIDATA_LANGS' names are")
            if lang == "ur" and (urdu_name(name) != name or not URDU_ALLOWED.issuperset(name)):
                sys.exit(f"name fix {lang} {gid} ({name!r}) is not written in Urdu's letters")
    for lang, drops in NAME_DROPS.items():
        for gid in drops:
            if gid in NAME_FIXES.get(lang, {}):
                sys.exit(f"name drop {lang} {gid} is also a name fix")


def check_other_names() -> None:
    """Stops the build at a line of OTHER_NAMES that its file or the app's search could not hold."""
    english = {(name.casefold(), gid) for gid, names in OTHER_NAMES.get("en", {}).items() for name in names}
    for lang, cities in OTHER_NAMES.items():
        if lang != "en" and lang not in LANGS and lang not in WIKIDATA_LANGS:
            sys.exit(f"other names {lang}: not a language of the app; a name for every language stands under en")
        whose = {}
        for gid, names in cities.items():
            if not gid.isdigit() or not names:
                sys.exit(f"other names {lang} {gid}: " + ("no name" if gid.isdigit() else "not a geonameId"))
            for name in names:
                # "George Town (Penang)" is there for the word in the brackets.
                typed = name[name.rindex("(") + 1:-1] if name.endswith(")") else name
                key = name.casefold()
                if clean(name) != name:
                    wrong = "has a comma or surrounding space"
                elif unicodedata.normalize("NFC", name) != name:
                    wrong = "is not in Unicode's composed form (NFC)"
                elif sum(unicodedata.category(c)[0] in "LM" for c in typed) < 3:
                    wrong = "has not three letters"
                elif key in whose:
                    wrong = f"is there already, for {whose[key]}"
                elif lang != "en" and (key, gid) in english:
                    wrong = "is there under English already, which works in every language"
                elif lang == "ur" and urdu_name(name) != name:
                    wrong = "is not written in Urdu's letters"
                else:
                    whose[key] = gid
                    continue
                sys.exit(f"other name {lang} {gid} ({name!r}) {wrong}")


def write_other_names(bundled) -> None:
    """Writes OTHER_NAMES as the bundle's one file of other names: a row a name, by language, then geonameId."""
    path = f"{OUT_DIR}/city-other-names.csv"
    rows = []
    for lang in sorted(OTHER_NAMES):
        for gid in sorted(OTHER_NAMES[lang], key=int):
            if gid in bundled:
                rows += [(lang, gid, name) for name in OTHER_NAMES[lang][gid]]
            else:
                print(f"other names {lang} {gid} not written: the city is not in the bundle", file=sys.stderr)
    with open(path, "w", newline="", encoding="utf-8") as fh:
        w = writer(fh)
        w.writerow(["language", "id", "name"])
        w.writerows(rows)
    print(f"wrote {len(rows)} other names to {path}", file=sys.stderr)


# Harakat and tatweel. Arabic place names are conventionally written bare, and
# GeoNames carries both spellings for some cities with neither flagged
# preferred: Tripoli had طَرَابُلُس ahead of طرابلس purely by file order. An
# unmarked name therefore beats a marked one whenever the preferred flag does
# not already decide it.
MARKS = re.compile("[\u064B-\u0652\u0670\u0640]")


def is_marked(name: str) -> bool:
    return bool(MARKS.search(name))


def main() -> None:
    check_name_fixes()
    check_other_names()

    # Nothing is downloaded or written on an argument this script does not know: a flag that is not --wikidata-only,
    # --urdu-only or --other-only, or more than one argument, or an alternate-names file that is not there.
    offline = sys.argv[1:] in (["--wikidata-only"], ["--urdu-only"], ["--other-only"])
    if len(sys.argv) > 2 or (len(sys.argv) == 2 and not offline
                             and (sys.argv[1].startswith("-") or not os.path.isfile(sys.argv[1]))):
        sys.exit(__doc__)

    if offline:
        with open(OUT, encoding="utf-8") as fh:
            bundled_rows = list(csv.DictReader(fh))
        if sys.argv[1] == "--wikidata-only":
            write_wikidata_names({r["id"]: (r["name"], float(r["lat"]), float(r["lon"])) for r in bundled_rows})
        elif sys.argv[1] == "--other-only":
            write_other_names({r["id"] for r in bundled_rows})
        else:
            with open(f"{OUT_DIR}/city-names-ur.csv", encoding="utf-8") as fh:
                names = {r["id"]: r["name"] for r in csv.DictReader(fh)}
            write_names("ur", finished_names("ur", names, {r["id"] for r in bundled_rows}))
        sys.exit(0)

    # --- admin1 code -> readable region name, e.g. "GB.ENG" -> "England" ---
    admin1_names = {}
    for line in fetch_text(ADMIN1_URL).splitlines():
        if not line.strip():
            continue
        f = line.split("\t")
        code = f[0]  # "GB.ENG"
        name = f[1]
        admin1_names[code] = name

    # --- ISO country code -> readable country name ---
    country_names = {}
    for line in fetch_text(COUNTRY_URL).splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        f = line.split("\t")
        iso = f[0]
        name = f[4]
        country_names[iso] = name

    with urllib.request.urlopen(CITIES_URL) as resp:
        zf = zipfile.ZipFile(io.BytesIO(resp.read()))
        raw = zf.read("cities15000.txt").decode("utf-8")

    rows = []
    for line in raw.splitlines():
        f = line.split("\t")
        # 0 geonameId, 1 name, 8 country code, 10 admin1 code, 4 lat, 5 lon,
        # 17 timezone, 14 population
        geoname_id = f[0]
        if geoname_id in DROPPED:
            continue
        name = f[1]
        country_code = f[8]
        admin1_code = f[10]
        lat = f[4]
        lon = f[5]
        tz = f[17]
        population = int(f[14] or 0)

        region = admin1_names.get(f"{country_code}.{admin1_code}", "")
        country = country_names.get(country_code, "")

        rows.append((
            geoname_id,
            clean(name),
            clean(region),
            clean(country),
            country_code,
            lat,
            lon,
            tz,
            population,
        ))

    rows.sort(key=lambda r: -r[8])  # population descending: London GB outranks London CA

    with open(OUT, "w", newline="", encoding="utf-8") as fh:
        w = writer(fh)
        w.writerow(["id", "name", "region", "country", "countryCode", "lat", "lon", "tz"])
        for r in rows:
            w.writerow(r[:8])

    print(f"wrote {len(rows)} cities to {OUT} ({len(DROPPED)} dropped by rule: {', '.join(sorted(DROPPED))})", file=sys.stderr)

    # --- alternate names: one file per language, for bundled cities only ---
    bundled = {r[0] for r in rows}
    wanted = set(LANGS)

    # lang -> geonameId -> (name, is_preferred, is_marked). A preferred name wins;
    # among equally preferred candidates an unmarked name wins; otherwise the first
    # non-historic row seen wins.
    picked = {lang: {} for lang in LANGS}

    for line in alt_names_lines(sys.argv[1] if len(sys.argv) > 1 else None):
        # 0 alternateNameId, 1 geonameId, 2 isolanguage, 3 alternate name,
        # 4 isPreferredName, 5 isShortName, 6 isColloquial, 7 isHistoric
        f = line.rstrip("\n").split("\t")
        if len(f) < 4 or f[2] not in wanted or f[1] not in bundled:
            continue
        if len(f) > 7 and f[7] == "1":  # historic name
            continue
        name = clean(f[3])
        if not name:
            continue
        preferred = len(f) > 4 and f[4] == "1"
        marked = is_marked(name)
        seen = picked[f[2]].get(f[1])
        if (
            seen is None
            or (preferred and not seen[1])
            or (preferred == seen[1] and seen[2] and not marked)
        ):
            picked[f[2]][f[1]] = (name, preferred, marked)

    # Every language's names first, then the files: an Urdu name nobody has decided stops the build before any is written.
    # Persian's, Hindi's and Malay's fixes are applied to the Wikidata names below.
    finished = {lang: finished_names(lang, {gid: seen[0] for gid, seen in picked[lang].items()}, bundled) for lang in LANGS}
    for lang in LANGS:
        write_names(lang, finished[lang])

    # --- Persian, Hindi and Malay, from the Wikidata snapshots (WIKIDATA_LANGS above) ---
    write_wikidata_names({r[0]: (r[1], float(r[5]), float(r[6])) for r in rows})

    # --- the other names a city is found by, kept by hand (OTHER_NAMES above) ---
    write_other_names(bundled)


if __name__ == "__main__":
    main()
