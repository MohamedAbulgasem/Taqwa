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
# Two cities may go by one name. The second to have it here has it in brackets too: Bengali «হ্যামিল্টন» is Hamilton in
# Ontario, and "হ্যামিলটন (হ্যামিল্টন)" the one in New Zealand. Where two cities of one country share an English name, a
# name of one in another language is given to both, or typing it would offer the one alone, with its prayer times, to
# whoever means the other; and so is a name that only English writes apart (Secunderabad and Sikandarabad, one word in
# Hindi). Only a city far larger than its namesake has it by itself (Srinagar in Kashmir), and the test names each.
#
# After a change here, write the file again: tools/build-city-db.py --other-only. The names are of 22 and 23 December 2026,
# each held then against the city's names in Wikidata and the article the spelling leads to on Wikipedia. One in five stands
# in neither: a spelling in use on that Wikipedia that nothing there ties to the city, or one the writer knew. No native
# reader has been over them.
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
        "12495725": ["Bareq"],  # Bariq
        "100926": ["Umm Lajj"],  # Umluj
        "13631408": ["Hotat Bani Tamim"],  # Ḥawṭah Banī Tamīm
        "104578": ["Mahd Al Dhahab"],  # Mahd adh Dhahab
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
        "12042053": ["Mussafah"],  # Musaffah
        "11048853": ["Dubai Investment Park"],  # Dubai Investments Park
        "13118439": ["Lahbab (Lehbab)"],  # Lahbab
        "292688": ["Al Ruwais", "Al Dhannah"],  # Ar Ruways
        "292953": ["Al Dhaid"],  # Adh Dhayd
        "292991": ["Abu Hail"],  # Abū Hayl
        "290030": ["Ad Dawhah"],  # Doha
        "289888": ["Al Rayyan"],  # Ar Rayyān
        "289847": ["Al Daayen"],  # Az̧ Z̧a‘āyin
        "289523": ["Umm Salal Mohammed"],  # Umm Şalāl Muḩammad
        "289962": ["Al Khor"],  # Al Khawr
        "411820": ["Al Sadd"],  # As Sadd
        "411752": ["As Salatah al Jadidah"],  # As Sulţah al Jadīdah
        "289698": ["Nuaija"],  # Nu‘ayjah
        "285629": ["Hawally"],  # Ḩawallī
        "285704": ["Salmiyah", "Al Salmiyah"],  # As Sālimīyah
        "285811": ["Fahaheel", "Al Fahaheel"],  # Al Faḩāḩīl
        "285726": ["Al Rumaithiya"],  # Ar Rumaythīyah
        "285778": ["Al Mangaf"],  # Al Manqaf
        "285782": ["Mahboula"],  # Al Mahbūlah
        "412800": ["Sabah Al Salem"],  # Şabāḩ as Sālim
        "285603": ["South Surra"],  # Janūb as Surrah
        "285856": ["Al Dasma"],  # Ad Dasmah
        "290340": ["Al Manamah", "Manamah"],  # Manama
        "290247": ["Hamad Town"],  # Madīnat Ḩamad
        "385038": ["Riffa", "Al Riffa"],  # Ar Rifā‘
        "290187": ["Madīnat ‘Īsá (Isa Town)"],  # Madīnat ‘Īsá
        "290215": ["Jidhafs"],  # Jidd Ḩafş
        "290269": ["Dar Kulaib"],  # Dār Kulayb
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
        "73560": ["Lahj", "Lahej"],  # Laḩij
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
        "92430": ["Qaraqosh", "Bakhdida"],  # Al-Hamdaniya
        "384945": ["Darbandikhan"],  # Derbendîxan
        "448149": ["Shingal"],  # Sinjār
        "99100": ["Mahmoudiyah"],  # Al Maḩmūdīyah
        "98622": ["Al Shatrah"],  # Ash Shaţrah
        "10303650": ["Semel"],  # Simele
        "99039": ["Al Musayyib"],  # Al-Musayab
        "99369": ["Al Hartha"],  # Al Hārithah
        "98459": ["Al Suwaira"],  # Aş Şuwayrah
        "99759": ["Dujail"],  # Ad Dujayl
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
        "172408": ["Sweida", "Suweida", "Al Suwayda", "Swaida"],  # As-Suwayda
        "174448": ["Ālbū Kamāl (Abu Kamal)"],  # Ālbū Kamāl
        "173480": ["Al Mayadeen"],  # Al Mayādīn
        "163808": ["Palmyra", "Tadmor"],  # Tadmur
        "172256": ["Kobani", "Kobane", "Ain al Arab"],  # ‘Ayn al ‘Arab
        "174186": ["Efrin"],  # ‘Afrīn
        "171830": ["Banias"],  # Bāniyās
        "169023": ["Jisr al Shughur", "Jisr al-Shughour"],  # Jisr ash Shughūr
        "172503": ["Al Safira"],  # As Safīrah
        "172349": ["Al Tall"],  # At Tall
        "172946": ["Al Rastan"],  # Ar Rastan
        "173193": ["Al Nabek"],  # An Nabk
        "168661": ["Kafr Nabl"],  # Kafranbel
        "169372": ["Arbin"],  # ‘Irbīn
        "162627": ["Yabroud"],  # Yabrūd
        "163779": ["Talbiseh"],  # Tallbīsah
        "173334": ["Quneitra"],  # Al Qunayţirah
        "163811": ["Tadef"],  # Tādif
        "163533": ["Talkalakh"],  # Tallkalakh
        "170959": ["Da'el"],  # Dā‘il
        "163476": ["Tell Rifaat"],  # Tall Rif‘at
        "173322": ["Al Qusair"],  # Al Quşayr
        "250090": ["Az Zarqa", "Al Zarqa"],  # Zarqa
        "7838895": ["Rusaifa", "Ar Rusayfah"],  # Russeifa
        "250336": ["Al Ramtha"],  # Ar Ramthā
        "13286467": ["Sweileh"],  # Ṣuwayliḥ
        "250258": ["Al Salt"],  # As Salţ
        "250774": ["Al Aqabah"],  # Aqaba
        "250582": ["Al Mafraq"],  # Mafraq
        "248875": ["Jerash"],  # Jarash
        "250198": ["Al Tafilah", "Tafileh"],  # Aţ Ţafīlah
        "6946409": ["Kerak", "Al Karak"],  # Karak City
        "246013": ["Wadi al Seer"],  # Wādī as Sīr
        "250799": ["Ajloun"],  # ‘Ajlūn
        "250718": ["Fuheis"],  # Al Fuḩayş
        "250637": ["Al Jubeiha"],  # Al Jubayhah
        "250461": ["Quweismeh"],  # Ḩayy al Quwaysimah
        "250152": ["Aydoun"],  # Aydūn
        "250267": ["Ghor es-Safi"],  # Safi
        "276781": ["Beyrouth"],  # Beirut
        "266826": ["Trablous"],  # Tripoli
        "268064": ["Sayda", "Sidon (Saida)"],  # Sidon
        "267008": ["Tyre (Sour)"],  # Tyre
        "278913": ["Nabatieh"],  # Nabatîyé et Tahta
        "266045": ["Zahleh"],  # Zahlé
        "277130": ["Baalbeck"],  # Baalbek
        "273675": ["Arsal"],  # Aarsâl
        "273203": ["Jbeil"],  # Byblos
        "268743": ["Ras Beirut"],  # Ra’s Bayrūt
        "280155": ["Ghaziyeh"],  # Ghazieh
        "267305": ["Shmustar"],  # Chmistâr
        "278832": ["An Naqoura"],  # En Nâqoûra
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
        "284486": ["Ad Dhahiriya", "Al Dahiriya"],  # Az̧ Z̧āhirīyah
        "283621": ["Idna"],  # Idhnā
        "6967990": ["Az Zawayda"],  # Az Zuwāydah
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
        "295432": ["Beit Shemesh"],  # Bet Shemesh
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
        "361320": ["Faiyum", "Fayoum", "El Fayoum", "Al Fayoum", "Fayyoum"],  # Al Fayyum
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
        "358840": ["Belbeis", "Bilbays", "Belbis"],  # Bilbeis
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
        "360716": ["El Matareya"],  # Al Maţarīyah
        "362485": ["Abu Kebir"],  # Abū Kabīr
        "358600": ["Nasser"],  # Būsh
        "361473": ["El Badrashin"],  # Al Badrashayn
        "362865": ["Abu El Numrus"],  # Abū an Numrus
        "356000": ["Hosh Essa"],  # Ḩawsh ‘Īsá
        "352679": ["Mashtool El Souk"],  # Mashtūl as Sūq
        "358970": ["Basyoun"],  # Basyūn
        "353223": ["Madīnat as Sādāt (Sadat City)"],  # Madīnat as Sādāt
        "362882": ["Abu El Matamir"],  # Abū al Maţāmīr
        "360464": ["Al Wasta"],  # Al Wāsiţah
        "361495": ["El Ayyat"],  # Al ‘Ayyāţ
        "350207": ["Ras Ghareb"],  # Ras Gharib
        "12640359": ["New Minya"],  # Al-Minyā al-Jadīdah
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
        "2208425": ["Zwarah", "Zuara"],  # Zuwarah
        "2219235": ["Awbari"],  # Ubari
        "2218963": ["Az Zintan", "Al Zintan"],  # Zintan
        "2215210": ["Brega", "Marsa al Brega"],  # Al Burayqah
        "2214603": ["Murzuq"],  # Murzuk
        "7602388": ["Shahat"],  # Shahhat
        "2208791": ["Yefren"],  # Yafran
        "2216645": ["Houn"],  # Hūn
        "88380": ["Zueitina", "Zuwetina"],  # Az Zuwaytīnah
        "2219356": ["Suani Ben Adem"],  # As Sawānī
        "88562": ["El Tag"],  # At Tāj
        "2218983": ["Al Zahra"],  # Az Zahrā’
        "2218562": ["Bin Jawad"],  # Bin Jawwād
        "2213695": ["Garabulli"],  # Qaşr al Qarabūllī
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
        "2491323": ["Ksar Boukhari"],  # Ksar el Boukhari
        "2495524": ["El Guerrara"],  # Guerara
        "2501541": ["Chelghoum Laïd"],  # Chelghoum el Aïd
        "2464470": ["Tounes"],  # Tunis
        "2467454": ["Safaqis"],  # Sfax
        "2464915": ["Soussa"],  # Sousse
        "2464960": ["La Soukra"],  # Sukrah
        "2473449": ["Al Qayrawan", "Qairawan"],  # Kairouan
        "2472706": ["Bizerta", "Banzart"],  # Bizerte
        "2473247": ["Ariana"],  # Aryanah
        "2468369": ["Qabis"],  # Gabès
        "7870240": ["Raoued"],  # Rawad
        "2470384": ["Djerba", "Jerba", "Houmt El Souk"],  # Houmt Souk: the island people name its main town by
        "2473634": ["Le Kef", "Al Kaf"],  # El Kef
        "2473164": ["Sidi Hassine"],  # Sīdī Ḥusayn
        "2472431": ["Ben Guerdane"],  # Ben Gardane
        "2473499": ["Mohamedia"],  # La Mohammedia
        "2464168": ["Oued Ellil"],  # Oued Lill
        "2473483": ["Kalâa Kebira"],  # Kelaa Kebira
        "2470191": ["Jemmal"],  # Djemmal
        "2473639": ["Djedeida"],  # Jedeïda
        "2473481": ["Kalâa Seghira"],  # Kalaa Srira
        "2471637": ["Dar Chaabane"],  # Dar Chabanne
        # Morocco and the Sahara.
        "2553604": ["Dar el Beida", "Ad Dar al Bayda"],  # Casablanca
        "2548885": ["Fez"],  # Fes
        "2530335": ["Tanger", "Tanja", "Tangiers"],  # Tangier
        "2542997": ["Marrakech", "Marrakush"],  # Marrakesh
        "2528910": ["Tetuan"],  # Tétouan
        "2558545": ["Alhucemas"],  # Al Hoceïma
        "2537881": ["Asfi"],  # Safi
        "2543549": ["El Araich"],  # Larache
        "2548526": ["Goulimine"],  # Guelmim
        "7280528": ["Rachidia"],  # Errachidia
        "2553455": ["Chaouen"],  # Chefchaouen
        "2549979": ["El Kelaa des Sraghna", "Kelaat Sraghna", "Kalaat Sraghna"],  # El Kelaa des Srarhna
        "2548830": ["Fquih Ben Salah", "Al Fqih Ben Salah", "Fkih Ben Saleh"],  # Al Fqih Ben Çalah
        "2529649": ["Taroudannt"],  # Taroudant
        "10920963": ["Sala Al Jadida"],  # Salé Al Jadida
        "2548880": ["Fes el Bali"],  # Fès al Bali
        "10374906": ["Dcheira El Jihadia"],  # Dchira El Jihadia
        "10375044": ["Lqliâa"],  # Lqoliaa
        "2548818": ["Fnideq"],  # Fnidek
        "2532412": ["Souk Sebt Ouled Nemma"],  # Souq Sebt Oulad Nemma
        "2540810": ["Ouazzane"],  # Ouezzane
        "2555882": ["Beni Ansar"],  # Beni Enzar
        "2560939": ["Ain Aouda"],  # Ain El Aouda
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
        "379149": ["Al Managil", "El Managil", "El Manaqil"],  # Al Manāqil
        "378699": ["En Nahud"],  # An Nuhūd
        "380173": ["Ed Damer"],  # Ad-Damir
        "373141": ["Kaduqli"],  # Kadugli
        "380129": ["Ed Dueim"],  # Ad Douiem
        "363417": ["Dunqulah"],  # Dongola
        "367544": ["Sawakin"],  # Suakin
        "378231": ["Atbarah"],  # Atbara
        "376450": ["Dalang"],  # Dilling
        "379427": ["Al Hasahisa"],  # Al Hasaheisa
        "372527": ["Khashm el Girba"],  # Khashm al Qirbah
        "373198": ["Kebkabiya"],  # Kabkābīyah
        "379102": ["Al Muglad"],  # Al Mijlad
        "378493": ["Er Rahad"],  # Ar Rahad
        "363533": ["Zalingei"],  # Zalinjay
        "13132450": ["Al Fao"],  # Al-Fāw
        "379416": ["El Hawata"],  # Al Ḩawātah
        "13132451": ["El Geteina"],  # Al-Quṭaynah
        "12493849": ["Aba Island"],  # Al Jazeera Aba
        "371870": ["Kuraymah (Karima)"],  # Kuraymah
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
        "65170": ["Bardera", "Bardhere", "Bardere"],  # Baardheere
        "62691": ["Erigavo"],  # Ceerigaabo
        "52078": ["Zeila"],  # Saylac
        "63689": ["Bulo Burde"],  # Buulobarde
        "63400": ["Cabudwaaq (Abudwak)"],  # Cabudwaaq
        "56055": ["Ras Kamboni"],  # Kaambooni
        "223817": ["Jibuti", "Jabuuti", "Djibouti City"],  # Djibouti
        "225284": ["Ali Sabieh"],  # Ali Sabih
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
        "343370": ["Asella", "Āsela (Assela)"],  # Āsela
        "7910079": ["Soddo", "Sodo (Wolaita Sodo)"],  # Sodo
        "344420": ["Axum"],  # Aksum
        "326406": ["Woldia"],  # Weldiya
        "339734": ["Debre Berhan"],  # Debre Birhan
        "338998": ["Dilla"],  # Dīla
        "334227": ["Shire"],  # Inda Silasē
        "335288": ["Ambo"],  # Hāgere Hiywet
        "326282": ["Werder"],  # Warder
        "339708": ["Debre Marqos"],  # Debre Mark’os
        "921753": ["Mutsamudu"],  # Moutsamoudou
        # West and East Africa.
        "2427123": ["Njamena"],  # N'Djamena
        "2435854": ["Bébédjia"],  # Bébédja
        "2426370": ["Oum Hadjer"],  # Umm Hājar
        "2449067": ["Tombouctou", "Timbuctoo"],  # Timbuktu
        "2458589": ["Jenne"],  # Djenné
        "2452651": ["Nioro du Sahel"],  # Nioro
        "2246452": ["Ndar"],  # Saint-Louis
        "2248698": ["Mbacké"],  # Mbaké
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
        "140380": ["Bojnord"],  # Bojnūrd
        "112646": ["Torbat-e Heydarieh"],  # Torbat-e Ḩeydarīyeh
        "135423": ["Shahroud"],  # Shahrud
        "139223": ["Chalous"],  # Chālūs
        "124082": ["Miyaneh"],  # Mīāneh
        # Afghanistan.
        "1138958": ["Kabol"],  # Kabul
        "1133616": ["Mazar-i-Sharif", "Mazar Sharif"],  # Mazār-e Sharīf
        "1138336": ["Qandahar"],  # Kandahār
        "1135689": ["Qunduz", "Konduz"],  # Kunduz
        "1136469": ["Khowst"],  # Khōst
        "1133453": ["Maimana"],  # Maymana
        "1123004": ["Taluqan"],  # Taloqan
        "1147242": ["Bamiyan"],  # Bāmyān
        "1130490": ["Pul-i-Khumri", "Pol-e Khomri", "Pul-e Khomri"],  # Pul-e Khumrī
        "1125444": ["Sheberghan"],  # Shibirghān
        "1127110": ["Sar-e Pol"],  # Sar-e Pul
        "1127768": ["Aybak"],  # Aībak
        "1136575": ["Kholm"],  # Khulm
        "1141540": ["Grishk", "Girishk"],  # Gereshk
        "1128265": ["Rostaq"],  # Rustāq
        "1137079": ["Khanashin"],  # Khān Neshīn
        "1139085": ["Jorm"],  # Jurm
        "1142404": ["Islam Qala"],  # Eslam Qaleh
        "1133574": ["Mihtarlam"],  # Mehtar Lām
        "1139807": ["Jabal Saraj"],  # Jabal os Saraj
        "1142170": ["Fayzabad (Faizabad)"],  # Fayzabad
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
        "1175892": ["Jhang Sadar"],  # Jhang Sadr
        "1184845": ["Ahmedpur East", "Ahmedpur Sharqia"],  # Ahmadpur East
        "1163967": ["Tando Adam Khan"],  # Tando Adam
        "1174167": ["Khanpur Katora"],  # Khanpur
        "1163724": ["Taunsa Sharif"],  # Taunsa
        "11467709": ["Chakswari"],  # Chaksawari
        "1180825": ["Dhadar"],  # Dadhar
        "1177446": ["Gawadar"],  # Gwadar
        "1165789": ["Sehwan Sharif"],  # Sehwan
        # India.
        "1275339": ["Bombay"],  # Mumbai
        "1273294": ["Dilli"],  # Delhi
        "1277333": ["Bangalore"],  # Bengaluru
        "1279233": ["Amdavad", "Ahmadabad"],  # Ahmedabad
        "1264527": ["Madras"],  # Chennai
        "1275004": ["Calcutta"],  # Kolkata
        "1259229": ["Poona"],  # Pune
        "1273865": ["Kovai"],  # Coimbatore
        "1254661": ["Thana"],  # Thāne
        "1253573": ["Baroda"],  # Vadodara
        "1261731": ["Nasik"],  # Nashik
        "1272423": ["Dombivli"],  # Dombivali
        "1253405": ["Banaras", "Benares", "Benaras"],  # Varanasi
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
        "1269910": ["Hooghly", "Hugli-Chuchura"],  # Hugli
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
        "1277085": ["Baramulla"],  # Bāramūla
        "1255714": ["Sopore"],  # Sopur
        "1253133": ["Vasai-Virar"],  # Virār
        "1261162": ["Nabarangpur"],  # Nowrangapur
        "1275248": ["Borivali"],  # Borivli
        "1256728": ["Shahjahanpur"],  # Shāhjānpur
        "1277539": ["Bally"],  # Bāli
        "1278672": ["Ananthapuram"],  # Anantapur
        "1263220": ["Midnapore"],  # Medinīpur
        "1256639": ["Santipur"],  # Shāntipur
        "1277100": ["Bārākpur (Barrackpore)"],  # Bārākpur
        "1273467": ["Darjeeling"],  # Dārjiling
        "1259163": ["Purulia"],  # Puruliya
        "1261669": ["Nabadwip"],  # Navadwīp
        "1266436": ["Cooch Behar"],  # Koch Bihār
        "1275817": ["Bhubaneshwar"],  # Bhubaneswar
        # Bangladesh, Nepal and Sri Lanka.
        "1185241": ["Dacca"],  # Dhaka
        "1205733": ["Chittagong", "Chottogram"],  # Chattogram
        "1185186": ["Cumilla"],  # Comilla
        "1336140": ["Jashore"],  # Jessore
        "1337233": ["Bogura"],  # Bogra
        "1336137": ["Barisal"],  # Barishal
        "1185098": ["Tongi"],  # Tungi
        "1337240": ["Chapai Nawabganj"],  # Nawābganj
        "1195434": ["Noakhali", "Maijdee"],  # Maijdi: the district people name the city by
        "1185166": ["Moulvibazar", "Maulvi Bazar"],  # Maulavi Bāzār
        "1191368": ["Shariatpur"],  # Pālang
        "1196292": ["Laxmipur"],  # Lakshmīpur
        "1185116": ["Netrokona"],  # Netrakona
        "1337249": ["Kishoreganj"],  # Kishorganj
        "1185209": ["Hobiganj"],  # Habiganj
        "1185252": ["Khagrachari"],  # Khagrachhari
        "1185207": ["Ishurdi"],  # Ishwardi
        "1185121": ["Shahjadpur"],  # Shāhzādpur
        "6414184": ["Fatikchhari"],  # Bibir Hat
        "1185183": ["Laksam"],  # Lākshām
        "1185206": ["Jaipurhat"],  # Joypur Hāt
        "1336134": ["Cox's Bazaar"],  # Cox’s Bāzār
        "1283240": ["Katmandu"],  # Kathmandu
        "1282931": ["Pātan (Lalitpur)"],  # Pātan
        "1283581": ["Birgunj"],  # Birgañj
        "1238992": ["Sri Jayawardenepura Kotte"],  # Sri Jayewardenepura Kotte
        "1240935": ["Katunayake"],  # Katunayaka
        "1225142": ["Valvettithurai"],  # Valvedditturai
        # Indonesia, Malaysia, Brunei and Singapore.
        "1622786": ["Ujung Pandang"],  # Makassar
        "1621177": ["Jogjakarta"],  # Yogyakarta
        "1625812": ["Solo"],  # Surakarta
        "1624917": ["Tanjung Karang"],  # Bandar Lampung
        "8581443": ["Tangsel"],  # South Tangerang
        "1645528": ["Denpasar (Bali)"],  # Denpasar: the island people name the city by
        "1635882": ["Lombok"],  # Mataram: the island people name the city by
        "1214204": ["Siantar"],  # Pematangsiantar
        "1214369": ["Padangsidimpuan"],  # Padangsidempuan
        "1734759": ["Melaka"],  # Malacca
        "1735106": ["George Town (Penang)", "George Town (Pulau Pinang)"],  # George Town: the island people name the city by
        "1732752": ["Johor Baru", "Johor Baharu"],  # Johor Bahru
        "1736376": ["Kota Baru", "Kota Baharu"],  # Kota Bharu
        "1736309": ["Alor Star"],  # Alor Setar
        "1732905": ["Kelang"],  # Klang
        "1734705": ["Kuala Trengganu"],  # Kuala Terengganu
        "10063567": ["Nusajaya"],  # Iskandar Puteri
        "1732676": ["Kuala Kubu Bharu"],  # Kuala Kubu Baharu
        "1732945": ["Cukai (Chukai)"],  # Cukai
        "1732747": ["Plentong"],  # Pelentong
        "7795834": ["Selayang Baru Utara (Bandar Baru Selayang)"],  # Selayang Baru Utara
        "1820906": ["BSB"],  # Bandar Seri Begawan
        "1880252": ["Singapura"],  # Singapore
        # The rest of Asia.
        "1298824": ["Rangoon"],  # Yangon
        "6611854": ["Naypyidaw"],  # Nay Pyi Taw
        "1308465": ["Moulmein"],  # Mawlamyine
        "1295765": ["Akyab"],  # Sittwe
        "1300466": ["Pegu"],  # Bago
        "1328421": ["Bassein"],  # Pathein
        "1321218": ["Kalay"],  # Kalemyo
        "1285693": ["Yawnghwe (Nyaungshwe)"],  # Yawnghwe
        "1316752": ["Kyaukphyu"],  # Kyaukpyu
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
        "1793036": ["Tengzhou"],  # Chengtangcun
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
        "1516589": ["Zhezkazgan", "Jezkazgan"],  # Zhezqazghan
        "1525798": ["Balkhash"],  # Balqash
        "1521368": ["Baikonur (Baykonur)"],  # Baikonur
        "1519948": ["Kapchagay", "Qonaev", "Qonayev"],  # Konayev
        "1519691": ["Sarkand"],  # Sarqant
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
        "1527513": ["Özgön"],  # Uzgen
        "1528124": ["Kara-Köl"],  # Kara-Kul’
        "1527260": ["Tash-Kömür"],  # Tash-Kumyr
        "1514879": ["Khudzhand", "Khojand"],  # Khujand
        "1220747": ["Qurghonteppa", "Kurgan-Tyube"],  # Bokhtar
        "1221194": ["Kulyab"],  # Kŭlob
        "1514891": ["Konibodom (Kanibadam)"],  # Konibodom
        "1220798": ["Penjikent"],  # Panjakent
        "1221328": ["Khorog"],  # Khorugh
        "1282601": ["Tursunzade"],  # Tursunzoda
        "1514883": ["Qayroqqum (Guliston)"],  # Qayroqqum
        "1220981": ["Mujum"],  # Muchun
        "1221614": ["Ishkoshim"],  # Ishqoshim
        "1220571": ["Shahristan"],  # Shahriston
        "1221714": ["Hisor (Hissar)"],  # Hisor
        "162183": ["Aşgabat", "Ashkhabad"],  # Ashgabat
        "1219649": ["Chardzhou", "Charjew", "Turkmenabad"],  # Türkmenabat
        "601734": ["Dashoguz"],  # Daşoguz
        "601594": ["Turkmenbashi"],  # Türkmenbaşy
        "161931": ["Serdar"],  # Gyzylarbat
        "1219002": ["Atamyrat"],  # Kerki
        "162099": ["Büzmeýin"],  # Abadan
        "601608": ["Konye-Urgench"],  # Köneürgenç
        "601432": ["Andalyp"],  # Yylanly
        "162199": ["Anau"],  # Änew
        # The Caucasus and Russia.
        "587084": ["Bakı"],  # Baku
        "584923": ["Sumqayit", "Sumgait"],  # Sumgayit
        "586523": ["Ganja (Gəncə)"],  # Ganja
        "585915": ["Xırdalan", "Khyrdalan"],  # Khirdalan
        "585514": ["Mingəçevir"],  # Mingachevir
        "584649": ["Yevlax"],  # Yevlakh
        "147429": ["Nakhchivan", "Nakhichevan"],  # Naxçıvan
        "147622": ["Lənkəran"],  # Lankaran
        "585170": ["Şəki", "Sheki (Shaki)"],  # Sheki
        "584717": ["Khachmaz"],  # Xaçmaz
        "585152": ["Şəmkir", "Shamkir"],  # Shamkhir
        "587057": ["Bərdə"],  # Barda
        "585156": ["Shamakhi (Şamaxı)"],  # Shamakhi
        "148619": ["Ağdam"],  # Aghdam
        "587384": ["Ağcabədi"],  # Aghjabadi
        "148290": ["Cəlilabad"],  # Jalilabad
        "586427": ["Goychay"],  # Göyçay
        "148565": ["Shirvan"],  # Şirvan
        "824003": ["Bakikhanov"],  # Bakıxanov
        "587078": ["Bilajary"],  # Bilajari
        "585557": ["Mashtagha"],  # Maştağa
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
        "702320": ["Makeevka", "Makiivka"],  # Makiyivka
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
        "788470": ["Llazica"],  # Llazicë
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
        "787607": ["New Belgrade"],  # Novi Beograd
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
        "8310138": ["Ilioupolis"],  # Ilioúpoli
        "260172": ["Khalándrion (Chalandri)"],  # Khalándrion
        "8358544": ["Zografou"],  # Zográfos
        "265533": ["Egaleo"],  # Aigáleo
        "146268": ["Lefkosia", "Lefkoşa"],  # Nicosia
        "146384": ["Limassol (Lemesos)"],  # Limassol
        "146400": ["Larnaka"],  # Larnaca
        "146617": ["Ammochostos", "Famagusta (Mağusa)"],  # Famagusta
        "146412": ["Keryneia", "Girne"],  # Kyrenia
        "146214": ["Pafos"],  # Paphos
        "146286": ["Morphou"],  # Mórfou
        "146523": ["Lakatamia"],  # Káto Lakatámeia
        "146796": ["Aradhippou"],  # Aradíppou
        "146619": ["Aglandjia"],  # Aglantziá
        "146638": ["Enkomi"],  # Égkomi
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
        "2960316": ["Luxemburg", "Lëtzebuerg", "Luxembourg City"],  # Luxembourg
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
        "3576022": ["Saint John’s (St. John's)"],  # Saint John’s
        "3579925": ["St. George's"],  # Saint George's
        "2394092": ["Godomey"],  # Godomè
        "2306079": ["Achiaman"],  # Atsiaman
        "2296606": ["Obuasi"],  # Obuase
        "2294665": ["Teshie"],  # Teshi Old Town
        "2298330": ["Madina"],  # Medina Estates
        "1037390": ["Mozambique (Island of Mozambique)"],  # Mozambique
        "2441217": ["Matameye"],  # Matamey
        "2380954": ["Boghé"],  # Bogué
        "2376115": ["Timbédra"],  # Tembedgha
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
        "1006984": ["KuGompo City"],  # East London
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
        "106909": ["ضباء"],  # Duba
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
        "13118432": ["الخليج التجاري"],  # Business Bay
        "11048853": ["مجمع دبي للاستثمار"],  # Dubai Investments Park
        "13118424": ["واحة دبي للسيليكون"],  # Dubai Silicon Oasis
        "8541977": ["مركز دبي المالي العالمي"],  # Dubai International Financial Centre
        "6691113": ["نخلة جميرا"],  # The Palm Jumeirah
        "8469811": ["مدينة دبي للإنترنت"],  # Dubai Internet City
        "6691096": ["الوصل"],  # Al Wasl
        "6691079": ["الوحيدة"],  # Al Waheda
        "8541937": ["دبي فيستيفال سيتي"],  # Dubai Festival City
        "290680": ["Ţarīf Kalbā (طريف كلباء)"],  # Ţarīf Kalbā
        "13512674": ["لوسيل"],  # Lusail
        "289511": ["العنيزة (عنيزة)"],  # Al ‘Unayzah
        "290332": ["المحرق"],  # Al Muharraq
        "286647": ["صحم"],  # Şaḩam
        "287832": ["إبراء"],  # Ibrā’
        "288721": ["بدبد"],  # Bidbid
        "288902": ["بدية"],  # Badīyah
        "286293": ["سفالة سمائل"],  # Sufālat Samā’il
        "78751": ["المخاء"],  # Mocha
        "76154": ["ذي السفال"],  # Dhī as Sufāl
        "285811": ["الفحيحيل"],  # Al Faḩāḩīl
        # Iraq, Syria, Jordan, Lebanon and Palestine.
        "99532": ["البصرة"],  # Basrah
        "13631407": ["أبو الخصيب"],  # Abū al-Kahṣīb
        "91812": ["سدة الهندية"],  # Saddat al Hindīyah
        "99759": ["الدجيل"],  # Ad Dujayl
        "98860": ["النجف الأشرف"],  # Najaf
        "98463": ["سليمانية"],  # Sulaymaniyah
        "95446": ["هولير"],  # Erbil
        "94824": ["كربلاء المقدسة"],  # Karbala
        "92138": ["حصيبة"],  # Al Qā’im
        "92430": ["بغديدا", "قره قوش"],  # Al-Hamdaniya
        "447022": ["حاجياوة"],  # Hajiawa
        "170654": ["الشام"],  # Damascus
        "173576": ["اللاذقية"],  # Latakia
        "172374": ["الطبقة", "الثورة"],  # Al-Tabqa
        "172256": ["كوباني"],  # ‘Ayn al ‘Arab
        "164947": ["السلمية"],  # As Salamīyah
        "173480": ["الميادين"],  # Al Mayādīn
        "170959": ["داعل"],  # Dā‘il
        "174448": ["أبو كمال"],  # Ālbū Kamāl
        "166833": ["المعضمية"],  # Muadamiyat al-Sham
        "248803": ["جديتا"],  # Judita
        "268743": ["رأس بيروت"],  # Ra’s Bayrūt
        "266826": ["طرابلس الشام"],  # Tripoli
        "281184": ["بيت المقدس", "القدس الشريف"],  # Jerusalem
        "284375": ["بتير"],  # Battir
        "281818": ["شعفاط"],  # Shu‘fāţ
        "284446": ["بلاطة"],  # Balāţah
        "281146": ["بيت حانون"],  # Bayt Ḩānūn
        "6945291": ["البلدة القديمة"],  # Old City
        "295620": ["عسقلان"],  # Ashkelon
        "294946": ["الخضيرة"],  # Hadera
        "294778": ["هرتسليا"],  # Herzliya
        "293725": ["رحوفوت"],  # Reẖovot
        "293703": ["ريشون لتسيون"],  # Rishon LeTsiyyon
        "295629": ["أسدود"],  # Ashdod
        "293322": ["طبريا"],  # Tiberias
        "295127": ["الطيرة"],  # Eṭ Ṭīra
        "294577": ["كرميئيل"],  # Karmi’el
        # Egypt, Libya and Sudan.
        "361058": ["اسكندرية"],  # Alexandria
        "353225": ["مدينة نصر"],  # Madīnat an Naşr
        "360890": ["الخصوص"],  # Al Khuşūş
        "353802": ["كوم أمبو"],  # Kom Ombo
        "353219": ["السادس من أكتوبر", "6 أكتوبر", "مدينة 6 أكتوبر", "مدينة السادس من أكتوبر"],  # 6th of October City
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
        "353229": ["مدينة العاشر من رمضان"],  # Al ‘Āshir min Ramaḑān
        "12451089": ["مدينة العبور"],  # Al-'Ubūr
        "12640364": ["مدينة الشيخ زايد"],  # Ash-Shaykh Zāyid
        "7799998": ["مدينة الشروق"],  # El Shorouk
        "2210247": ["طرابلس الغرب"],  # Tripoli
        "2213618": ["قصر بن غشير"],  # Qaşr Bin Ghashīr
        "2210394": ["تاجوراء"],  # Tājūrā’
        "2219356": ["السواني", "As Sawānī (سواني بن آدم)"],  # As Sawānī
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
        "2213695": ["القربوللي"],  # Qaşr al Qarabūllī
        "2215210": ["مرسى البريقة"],  # Al Burayqah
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
        "12493849": ["الجزيرة أبا", "جزيرة أبا"],  # Al Jazeera Aba
        "371870": ["Kuraymah (كريمة)"],  # Kuraymah
        "379251": ["الخرطوم بحري"],  # Khartoum North
        "373141": ["كادوقلي"],  # Kadugli
        "13132452": ["أردمتا"],  # 'Ārdamatā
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
        "2473499": ["La Mohammedia (المحمدية)"],  # La Mohammedia
        "2467246": ["صقانس"],  # Skanes
        "2473639": ["الجديدة"],  # Jedeïda
        "2473835": ["العين"],  # El Ain
        "2380670": ["بوتلميت"],  # Boutilimitt
        "6911696": ["الطينطان", "طينطان"],  # Ṭinṭâne
        "2378160": ["مقطع لحجار", "مقطع الحجار"],  # Magṭa‘ Laḥjar
        "2377450": ["انواكشوط"],  # Nouakchott
        "2595352": ["لكصر", "Ksar (القصر)"],  # Ksar
        "2375558": ["الزويرات"],  # Zouérat
        "2380817": ["بوكادوم"],  # Bougadoum
        "2376719": ["سيليبابي"],  # Sélibaby
        "2381291": ["عيون العتروس", "العيون"],  # Ayoun El Atrous
        "2376189": ["تيكان"],  # Tékane
        "2380954": ["بوغي (بوكي)"],  # Bogué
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
        "12718688": ["سوق الأربعاء", "سوق أربعاء الغرب", "سوق الأربعاء الغرب"],  # Souk El Arbaa
        "2526488": ["اليوسفية"],  # Youssoufia
        "2542987": ["مرتيل"],  # Martil
        "2560841": ["عين حرودة"],  # Aïn Harrouda
        "2532412": ["سوق السبت", "سوق السبت أولاد النمة"],  # Souq Sebt Oulad Nemma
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
        # The Horn, West and East Africa.
        "53654": ["مقديشيو"],  # Mogadishu
        "57289": ["هرجيسا"],  # Hargeysa
        "65785": ["أفجوي"],  # Afgooye
        "65170": ["بارطيري", "بارديرا"],  # Baardheere
        "54715": ["لوق"],  # Luuq
        "63400": ["عابدواق"],  # Cabudwaaq
        "58831": ["Gebiley (جبيلي)"],  # Gebiley
        "12212406": ["Beled Hawo (بلد حواء)"],  # Beled Hawo
        "56166": ["جلب"],  # Jilib
        "55671": ["كيسمايو"],  # Kismayo
        "54225": ["مركا"],  # Marka
        "56055": ["رأس كامبوني"],  # Kaambooni
        "58933": ["جروي"],  # Garoowe
        "52867": ["قوريولي"],  # Qoryooley
        "56399": ["جمامة"],  # Jamaame
        "60149": ["الدبير"],  # El Dibir
        "63689": ["بولبردي"],  # Buulobarde
        "333795": ["جيجيغا", "جيجيجا"],  # Jijiga
        "336014": ["غوندار", "جوندر", "غوندر"],  # Gonder
        "331180": ["ميكيلي", "مقلي"],  # Mek'ele
        "343137": ["هواسا", "أواسا"],  # Awasa
        "330186": ["أداما"],  # Nazrēt
        "2427123": ["نجامينا", "انجامينا"],  # N'Djamena
        "2244322": ["طوبى"],  # Touba
        "2244802": ["تييس"],  # Thiès
        "2253354": ["دكار"],  # Dakar
        "2246678": ["بيكين"],  # Pikine
        "2422465": ["كوناكري"],  # Conakry
        "2416969": ["نزيريكوري"],  # Nzérékoré
        "2419992": ["Kankan (كانكان)", "كنكان"],  # Kankan
        "2419533": ["كينديا", "كنديا"],  # Kindia
        "2422924": ["بوكي"],  # Boké
        "2409306": ["فريتاون"],  # Freetown
        "2347283": ["مدينة بنين"],  # Benin City
        "2335204": ["كنو"],  # Kano
        "2331447": ["مايدوغوري"],  # Maiduguri
        "2337639": ["إلورين"],  # Ilorin
        "2322911": ["صكتو"],  # Sokoto
        "2334802": ["كتسينا"],  # Katsina
        "2325590": ["أوسوغبو"],  # Osogbo
        "2340451": ["غومبي"],  # Gombe
        "2326016": ["أونيتشا"],  # Onitsha
        "2338900": ["إيفي"],  # Ile-Ife
        "184622": ["ناكورو"],  # Nakuru
        "198629": ["إلدوريت"],  # Eldoret
        "2389853": ["بانغي", "بنغي"],  # Bangui
        "426272": ["غيتيغا"],  # Gitega
        "425378": ["بوجمبورا"],  # Bujumbura
        "232422": ["كامبالا"],  # Kampala
        "2293521": ["Abobo (أبوبو)"],  # Abobo
        "2285853": ["كوماسي"],  # Koumassi
        "202061": ["كيجالي"],  # Kigali
        "343300": ["أسمرا"],  # Asmara
        "344783": ["أفعبت"],  # Af’abet
        "2294877": ["Tamale (تامالي)"],  # Tamale
        "2454268": ["كوتيالا"],  # Koutiala
        "2458589": ["جينيه"],  # Djenné
        "2413753": ["Brikama (بريكاما)"],  # Brikama
        "220782": ["تاجورة"],  # Tadjoura
        "221527": ["أبخ"],  # Obock
        "2229798": ["كوسيري"],  # Kousséri
        # Turkey, Iran and Afghanistan.
        "745044": ["استنبول", "استانبول"],  # Istanbul
        "304531": ["مرسين"],  # Mersin
        "738329": ["أسكودار", "أوسكودار", "أسكدار"],  # Üsküdar
        "747323": ["Esenyurt (أسنيورت)"],  # Esenyurt
        "751324": ["باغجلار"],  # Bağcılar
        "298333": ["أورفا", "شانلي أورفا"],  # Şanlıurfa
        "314830": ["عينتاب", "غازي عينتاب"],  # Gaziantep
        "315368": ["أرزروم"],  # Erzurum
        "323777": ["أنطالية"],  # Antalya
        "315202": ["إسكي شهير"],  # Eskişehir
        "6955677": ["تشانكايا"],  # Çankaya
        "742394": ["كوجك جكمجة"],  # Küçükçekmece
        "7627067": ["بهتشلي إيفلر", "بهجلي إيفلر"],  # Bahçelievler
        "738377": ["عمرانية"],  # Umraniye
        "10346824": ["نيلوفر"],  # Nilüfer
        "298117": ["فان"],  # Van
        "747340": ["إسنلر"],  # Esenler
        "7628420": ["سنجق تبة"],  # Sancaktepe
        "320857": ["بورنوفا"],  # Bornova
        "321836": ["باتمان"],  # Batman
        "8074174": ["مراد باشا"],  # Muratpaşa
        "7628416": ["سلطان غازي"],  # Sultangazi
        "741763": ["مالتبه"],  # Maltepe
        "6947640": ["بيليك دوزو"],  # Beylikdüzü
        "323779": ["أنطاكيا"],  # Antakya
        "310859": ["كهرمان مرعش", "قهرمان مرعش"],  # Kahramanmaraş
        "6947637": ["أتاشهير"],  # Ataşehir
        "7628419": ["سلطان بيلي"],  # Sultanbeyli
        "747158": ["الفاتح"],  # Fatih
        "324496": ["أكسراي"],  # Aksaray
        "739549": ["شيشلي"],  # Şişli
        "317109": ["دينيزلي"],  # Denizli
        "752850": ["صقاريا"],  # Adapazarı
        "747014": ["غبزة"],  # Gebze
        "737071": ["زيتون بورنو"],  # Zeytinburnu
        "748879": ["تشوروم"],  # Çorum
        "738648": ["ترابزون"],  # Trabzon
        "304827": ["Manisa (مانيسا)"],  # Manisa
        "751868": ["أرناؤوط كوي"],  # Arnavutköy
        "745028": ["كوجالي"],  # İzmit
        "6947639": ["باشاك شهير"],  # Başakşehir
        "307864": ["كلس (كيليس)"],  # Kilis
        "318675": ["جيحان"],  # Ceyhan
        "302355": ["ريحانلي"],  # Reyhanlı
        "739634": ["سيليفري"],  # Silivri
        "308988": ["كارشياكا"],  # Karşıyaka
        "306641": ["كوناك"],  # Konak
        "442301": ["باتيكنت"],  # Batikent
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
        "143860": ["شهريار"],  # Shahrīār
        "128476": ["كاشان"],  # Kashan
        "418710": ["خميني شهر"],  # Khomeynī Shahr
        "124877": ["مراغة"],  # Marāgheh
        "140044": ["Borūjerd (بروجرد)"],  # Borūjerd
        "132892": ["Gorgān (جرجان)"],  # Gorgān
        "143534": ["آمل"],  # Āmol
        "418606": ["نجف آباد"],  # Najafābād
        "112214": ["ورامين"],  # Varāmīn
        "116667": ["ساوة"],  # Sāveh
        "120695": ["قائم شهر"],  # Qā’em Shahr
        "126972": ["خوي"],  # Khūy
        "140463": ["بيرجند"],  # Bīrjand
        "139889": ["بوكان"],  # Būkān
        "140380": ["بجنورد"],  # Bojnūrd
        "125185": ["ملاير"],  # Malāyer
        "125446": ["مهاباد"],  # Mahābād
        "139817": ["بوشهر"],  # Bushehr
        "135423": ["شاهرود"],  # Shahrud
        "141663": ["ماهشهر"],  # Bandar-e Māhshahr
        "118994": ["رفسنجان"],  # Rafsanjān
        "130531": ["جهرم"],  # Jahrom
        "130802": ["عيلام", "إيلام"],  # Īlām
        "112646": ["تربت حيدرية"],  # Torbat-e Ḩeydarīyeh
        "124778": ["مريوان"],  # Marīvān
        "143420": ["أنديمشك"],  # Andīmeshk
        "115770": ["شهركرد"],  # Shahr-e Kord
        "116402": ["سمنان"],  # Semnan
        "140951": ["بهبهان"],  # Behbahān
        "1113217": ["زابل"],  # Zābol
        "141679": ["بندر أنزلي"],  # Bandar-e Anzalī
        "128321": ["كازرون"],  # Kāzerūn
        "130697": ["إيذه", "إيذج"],  # Īz̄eh
        "1138958": ["كابول"],  # Kabul
        "1147513": ["باغرام", "بغرام"],  # Bagrām
        "1134720": ["لشكركاه", "لشكر غاه"],  # Lashkar Gāh
        "1141857": ["غرديز"],  # Gardez
        "1131316": ["بغمان"],  # Paghmān
        "1148311": ["أسعد آباد"],  # Asadābād
        "1142404": ["إسلام قلعة"],  # Eslam Qaleh
        "1136863": ["خاش"],  # Khāsh
        # South Asia.
        "1177662": ["غوجرانوالا", "جوجرانوالا"],  # Gujranwala
        "1169825": ["ملتان"],  # Multan
        "1183460": ["بنو", "بانو"],  # Bannu
        "1164909": ["سيالكوت"],  # Sialkot
        "1183880": ["بهاولبور"],  # Bahawalpur
        "1180281": ["Dera Ismail Khan (ديرة إسماعيل خان)"],  # Dera Ismail Khan
        "1164408": ["سكهر", "سوكور"],  # Sukkur
        "1166000": ["سرغودها", "سرغودا"],  # Sargodha
        "1165221": ["شيخوبورا"],  # Shekhupura
        "1177654": ["كجرات"],  # Gujrat
        "1166548": ["ساهيوال"],  # Sahiwal
        "1168718": ["Okara (أوكارا)"],  # Okara
        "1174625": ["قصور"],  # Kasur
        "1180289": ["Dera Ghazi Khan (ديرة غازي خان)"],  # Dera Ghazi Khan
        "1172128": ["لاركانا"],  # Larkana
        "1169116": ["نواب شاه"],  # Nawabshah
        "1170395": ["مينغورا"],  # Mingora
        "1177384": ["حافظ آباد"],  # Hafizabad
        "1170880": ["مردان"],  # Mardan
        "1185056": ["أبوت آباد"],  # Abbottabad
        "1166652": ["صادق آباد"],  # Saddiqabad
        "1170295": ["ميربور خاص"],  # Mirpur Khas
        "1164709": ["سكردو"],  # Skardu
        "1176515": ["جاكوب آباد"],  # Jacobabad
        "1173664": ["خضدار"],  # Khuzdar
        "1178338": ["غلغت", "جلجت"],  # Gilgit
        "1165108": ["شيكاربور"],  # Shikarpur
        "1175864": ["جهلم"],  # Jhelum
        "1173491": ["كوهات"],  # Kohat
        "1181611": ["شمن"],  # Chaman
        "1170425": ["ميانوالي"],  # Mianwali
        "1169027": ["ميربور"],  # New Mirpur City
        "1181439": ["تشارسادا"],  # Charsadda
        "11124382": ["Nowshera Kalan (نوشهرة)"],  # Nowshera Kalan
        "1184370": ["عارف والا"],  # Arifwala
        "1183105": ["بتغرام"],  # Battagram
        "1255364": ["سورت"],  # Surat
        "1267995": ["كانبور"],  # Kanpur
        "1261731": ["ناشيك", "ناشك"],  # Nashik
        "1264728": ["لوديانا", "لودهيانا"],  # Ludhiana
        "1275339": ["بومباي"],  # Mumbai
        "1264527": ["مدراس"],  # Chennai
        "1275004": ["كولكاتا"],  # Kolkata
        "1277333": ["بانغلور"],  # Bengaluru
        "1265873": ["كاليكوت", "قاليقوط"],  # Kozhikode
        "1264733": ["لكناو", "لكنو"],  # Lucknow
        "1269515": ["جيبور"],  # Jaipur
        "6619347": ["نافي مومباي"],  # Navi Mumbai
        "1275841": ["بهوبال"],  # Bhopal
        "1279259": ["أغرا"],  # Agra
        "1271951": ["فريد آباد"],  # Faridabad
        "1258847": ["راجكوت"],  # Rājkot
        "1263214": ["ميرت"],  # Meerut
        "1255634": ["سريناغار", "سريناجار"],  # Srinagar
        "1271308": ["غازي آباد"],  # Ghāziābād
        "1278149": ["أورنغ آباد"],  # Aurangabad
        "1253405": ["فاراناسي"],  # Varanasi
        "1278710": ["أمرتسر"],  # Amritsar
        "1253184": ["فيجاياوادا"],  # Vijayawada
        "1278994": ["الله آباد"],  # Prayagraj
        "1253102": ["فيساخاباتنام"],  # Visakhapatnam
        "1270583": ["غواليور"],  # Gwalior
        "1270396": ["هاورا"],  # Howrah
        "1266049": ["كوتا"],  # Kota
        "1256436": ["سولابور"],  # Sholapur
        "1274746": ["شانديغار"],  # Chandigarh
        "1271476": ["غواهاتي"],  # Guwahati
        "1269920": ["هوبلي"],  # Hubballi
        "1262321": ["ميسور"],  # Mysuru
        "1275817": ["بوبانسوار"],  # Bhubaneswar
        "1275901": ["بيواندي"],  # Bhiwandi
        "1268782": ["جلندر"],  # Jalandhar
        "1254163": ["تريفاندروم"],  # Thiruvananthapuram
        "1279017": ["عليكرة"],  # Alīgarh
        "1277013": ["بريلي"],  # Bareilly
        "1262801": ["مراد آباد"],  # Morādābād
        "1270668": ["جونتور"],  # Guntur
        "1259425": ["Puducherry (بونديشيري)"],  # Puducherry
        "1273874": ["كوتشي"],  # Kochi
        "1269321": ["جامو"],  # Jammu
        "1266285": ["كولهابور"],  # Kolhāpur
        "1263780": ["منغلور"],  # Mangaluru
        "1276533": ["بيلغام"],  # Belagavi
        "1257806": ["سهارنبور"],  # Sahāranpur
        "1262332": ["مظفر نكر"],  # Muzaffarnagar
        "1263364": ["ماثورا"],  # Mathura
        "1275701": ["بيجابور"],  # Vijayapura
        "1256728": ["شاهجهانبور"],  # Shāhjānpur
        "1261481": ["نيو دلهي"],  # New Delhi
        "1261258": ["نظام آباد"],  # Nizāmābād
        "1258599": ["رامبور"],  # Rāmpur
        "7279746": ["نويدا"],  # Noida
        "1260607": ["بنجيم"],  # Panjim
        "1270022": ["Hisar (حصار)"],  # Hisar
        "1271976": ["Fyzābād (فيض آباد)"],  # Fyzābād
        "7626690": ["بيمبري تشينشواد"],  # Pimpri-Chinchwad
        "1185186": ["كوميلا"],  # Comilla
        "1336134": ["كوكس بازار"],  # Cox’s Bāzār
        "1185241": ["داكا"],  # Dhaka
        "1336135": ["كهولنا"],  # Khulna
        "1185188": ["رانغبور"],  # Rangpur
        "1185098": ["تونغي"],  # Tungi
        "1336140": ["جيسور"],  # Jessore
        "1185099": ["سلهت"],  # Sylhet
        "1185155": ["نارايانغانج"],  # Narayanganj
        "1337233": ["بوغرا"],  # Bogra
        "1336137": ["باريسال"],  # Barishal
        "1462674": ["هاتهزاري"],  # Hāthazāri
        "1282027": ["ماليه"],  # Male
        "6611854": ["نايبيداو"],  # Nay Pyi Taw
        "1298824": ["رانغون"],  # Yangon
        "1295765": ["أكياب"],  # Sittwe
        "1283240": ["كاتمندو", "كتمندو"],  # Kathmandu
        "1238992": ["سري جاياواردنابورا كوتي"],  # Sri Jayewardenepura Kotte
        "1252416": ["ثيمفو"],  # Thimphu
        # East and south-east Asia.
        "1625084": ["تانغيرانغ"],  # Tangerang
        "1631761": ["بيكانبارو"],  # Pekanbaru
        "1624917": ["بندر لامبونغ"],  # Bandar Lampung
        "1650527": ["باليكبابان"],  # Balikpapan
        "1645528": ["دنباسار", "دينباسار"],  # Denpasar
        "1621177": ["جوكجاكرتا", "يوغياكارتا"],  # Yogyakarta
        "1642911": ["جاكرتا"],  # Jakarta
        "1650357": ["باندونغ"],  # Bandung
        "1645524": ["ديبوك"],  # Depok
        "1633070": ["باليمبانغ", "فلمبان"],  # Palembang
        "1627896": ["سمارانغ"],  # Semarang
        "8581443": ["تانغيرانغ الجنوبية"],  # South Tangerang
        "1648473": ["بوغور"],  # Bogor
        "1633419": ["بادنغ"],  # Padang
        "1627549": ["سيرانغ"],  # Serang
        "1650213": ["بنجرماسين"],  # Banjarmasin
        "1642858": ["جمبي"],  # Jambi City
        "1636544": ["Manado (مانادو)"],  # Manado
        "2082600": ["جايابورا"],  # Jayapura
        "1649150": ["بنغكولو"],  # Bengkulu
        "1640344": ["كنداري"],  # Kendari
        "1215502": ["باندا آتشه"],  # Banda Aceh
        "1735106": ["بينانغ", "بينانق"],  # George Town
        "1735498": ["سونغاي بيتاني"],  # Sungai Petani
        "6697380": ["بوتراجايا"],  # Putrajaya
        "1732752": ["جوهور باهرو"],  # Johor Bahru
        "1734759": ["مالاكا"],  # Malacca
        "10063567": ["إسكندر بوتري"],  # Iskandar Puteri
        "1734705": ["كوالا ترينغانو", "كوالا ترغكانو"],  # Kuala Terengganu
        "1734199": ["تاواو"],  # Tawau
        "1735166": ["كهوف باتو"],  # Batu Caves
        "1732905": ["كلانج"],  # Klang
        "10941913": ["كاجانغ"],  # Kajang
        "1732722": ["باسير جودانج", "باسير غودانغ"],  # Pasir Gudang
        "1692192": ["كويزون", "كيزون"],  # Quezon City
        "1679432": ["زامبوانغا", "زامبوانجا"],  # Zamboanga
        "1713022": ["جنرال سانتوس"],  # General Santos
        "1280849": ["قشغر"],  # Kashgar
        "1796236": ["شنغهاي"],  # Shanghai
        "1816670": ["بيجين"],  # Beijing
        "1809858": ["قوانغتشو", "جوانزو", "غوانزو (غوانغجو)"],  # Guangzhou
        "1795565": ["شنجن", "شنتشن"],  # Shenzhen
        "2037013": ["هاربين"],  # Harbin
        "1814870": ["ييوو"],  # Yiwu
        "1566083": ["سايغون", "هو تشي منه", "هوشي منه"],  # Ho Chi Minh City
        "1835848": ["سول"],  # Seoul
        "1819729": ["هونج كونج"],  # Hong Kong
        "1819609": ["كولون"],  # Kowloon
        "1651944": ["فيانتيان"],  # Vientiane
        "1614295": ["باتايا"],  # Pattaya
        "1151254": ["بوكيت"],  # Phuket
        "1820906": ["بندر سيري بيغاوان"],  # Bandar Seri Begawan
        # Central Asia, the Caucasus and Russia.
        "1526273": ["أستانا", "نور سلطان", "أستانة"],  # Astana
        "1526384": ["ألما أتا"],  # Almaty
        "609655": ["قراغندة (كاراغندا)"],  # Karagandy
        "1516905": ["تاراز"],  # Taraz
        "1519928": ["كوستاناي"],  # Kostanay
        "1519843": ["رودني"],  # Rudnyy
        "1524325": ["إيكيباستوز"],  # Ekibastuz
        "607610": ["Zhanaozen (جاناوزن)"],  # Zhanaozen
        "1525798": ["بلقاش"],  # Balqash
        "1512979": ["خوقند", "قوقند"],  # Qo‘qon
        "1513243": ["مرغيلان"],  # Marg‘ilon
        "1217662": ["بخارا"],  # Bukhara
        "1215957": ["ترمذ"],  # Tirmiz
        "1512473": ["أورغينتش"],  # Urganch
        "1512296": ["يونس آباد"],  # Yunusobod
        "1514581": ["أنجرين"],  # Angren
        "1514192": ["تشوست", "شوست"],  # Chust
        "1221874": ["دوشنبه", "دوشنبيه"],  # Dushanbe
        "1220253": ["إستروشن", "استرافشان"],  # Istaravshan
        "1221194": ["كولاب"],  # Kŭlob
        "1514879": ["خجندة"],  # Khujand
        "1221328": ["خاروغ"],  # Khorugh
        "1221714": ["حصار"],  # Hisor
        "1221965": ["دنغره"],  # Danghara
        "1220826": ["فرخار"],  # Farkhor
        "1514883": ["جوليستون"],  # Qayroqqum
        "613607": ["كوتايسي"],  # Kutaisi
        "611847": ["سوخومي"],  # Sokhumi
        "611717": ["تفليس", "تبيليسي"],  # Tbilisi
        "614455": ["Gori (غوري)"],  # Gori
        "612366": ["Poti (بوتي)"],  # Poti
        "472045": ["فورونيج"],  # Voronezh
        "498817": ["سان بطرسبرغ", "سان بطرسبورغ", "بطرسبرغ", "سان بطرسبرج", "سانت بطرسبورغ"],  # Saint Petersburg
        "1486209": ["يكاترينبورغ", "إيكاترينبورغ"],  # Yekaterinburg
        "551487": ["كازان"],  # Kazan
        "1508291": ["تشيليابينسك"],  # Chelyabinsk
        "501175": ["روستوف على نهر الدون"],  # Rostov-on-Don
        "532096": ["محج قلعة"],  # Makhachkala
        "491422": ["سوتشي"],  # Sochi
        "473249": ["فلاديكافكاز"],  # Vladikavkaz
        "582432": ["ألميتيفسك"],  # Al’met’yevsk
        "550478": ["خاسافيورت"],  # Khasavyurt
        "1528675": ["بشكيك"],  # Bishkek
        "1527513": ["أوزغين"],  # Uzgen
        "1528182": ["قره بالتا"],  # Kara-Balta
        "1527690": ["ليبيدينوفكا"],  # Lebedinovka
        "1538648": ["توقتوغول"],  # Toktogul
        "584923": ["سومقاييت"],  # Sumgayit
        "586523": ["غنجة"],  # Ganja
        "147429": ["نخجوان"],  # Naxçıvan
        "147622": ["لنكران"],  # Lankaran
        "148565": ["شيروان"],  # Şirvan
        "587057": ["بردعة"],  # Barda
        "585557": ["مشتى آقا"],  # Maştağa
        "585145": ["ساراي"],  # Saray
        "1219762": ["بايرام علي"],  # Bayramaly
        "1218239": ["تيجين"],  # Tejen
        "601608": ["كهنه غرغانج"],  # Köneürgenç
        "161901": ["كاكا"],  # Kaka
        "1219002": ["كيركي"],  # Kerki
        "1218456": ["سرخس"],  # Sarahs
        # The Balkans and Europe.
        "787657": ["نيش"],  # Niš
        "792680": ["بلجراد"],  # Belgrade
        "3189595": ["Subotica (سوبوتيتسا)"],  # Subotica
        "787237": ["بانتشيفو"],  # Pančevo
        "3187609": ["فيسوكو"],  # Visoko
        "3204541": ["بنيا لوكا"],  # Banja Luka
        "3203099": ["بوغوينو"],  # Bugojno
        "3188893": ["تريبينيي"],  # Trebinje
        "3200396": ["غورازده"],  # Goražde
        "3196079": ["لوكافاتس"],  # Lukavac
        "3202822": ["تسازين"],  # Cazin
        "3188225": ["فيليكا كلادوشا"],  # Velika Kladuša
        "3337476": ["كونيتس"],  # Konjic
        "3199779": ["غراتشانيتسا"],  # Gračanica
        "3199744": ["غراداتشاتس"],  # Gradačac
        "3203653": ["بوسانسكا كروبا"],  # Bosanska Krupa
        "785842": ["سكوبيه"],  # Skopje
        "787487": ["أوهريد"],  # Ohrid
        "785380": ["ستروميكا"],  # Strumica
        "3184081": ["شكودر"],  # Shkodër
        "3185728": ["دراس (دوريس)"],  # Durrës
        "783263": ["إلباسان"],  # Elbasan
        "782661": ["كوكس"],  # Kukës
        "3194494": ["نيكشيتش"],  # Nikšić
        "2886242": ["كولونيا", "كولن"],  # Köln
        "2867714": ["ميونيخ"],  # Munich
        "2857807": ["أوفنباخ"],  # Offenbach
        "2911298": ["هامبورج"],  # Hamburg
        "2825297": ["شتوتجارت"],  # Stuttgart
        "2928810": ["إيسن"],  # Essen
        "2935022": ["درسدن"],  # Dresden
        "2861650": ["نورمبرغ"],  # Nuremberg
        "2879139": ["لايبزيج"],  # Leipzig
        "2873891": ["منهايم"],  # Mannheim
        "2921466": ["غلزنكيرشن"],  # Gelsenkirchen
        "2874545": ["ماغدبورغ"],  # Magdeburg
        "2884509": ["كريفيلد"],  # Krefeld
        "2874225": ["ماينز"],  # Mainz
        "2875601": ["لوبيك"],  # Lübeck
        "2842647": ["زاربروكن"],  # Saarbrücken
        "2856883": ["أوسنابروك"],  # Osnabrück
        "2918632": ["غوتنغن"],  # Göttingen
        "2895992": ["إنغولشتات"],  # Ingolstadt
        "2911293": ["إيمسبوتل"],  # Eimsbüttel
        "2711537": ["يوتوبوري", "جوتنبرج"],  # Gothenburg
        "2686657": ["أوريبرو"],  # Örebro
        "2712414": ["يافله"],  # Gävle
        "2663536": ["فيكخو"],  # Växjö
        "2666199": ["أبسالة"],  # Uppsala
        "2624652": ["آرهوس"],  # Århus
        "2618425": ["كوبنهاجن"],  # Copenhagen
        "660158": ["إسبو"],  # Espoo
        "2747373": ["دنهاخ"],  # The Hague
        "2746301": ["تيلبورخ", "تيلبورغ", "تلبرغ"],  # Tilburg
        "2745912": ["أوتريخت"],  # Utrecht
        "2755251": ["خرونينغن"],  # Groningen
        "2750053": ["نايميخن (نيميغن)"],  # Nijmegen
        "2759661": ["أرنهيم"],  # Arnhem
        "2756071": ["أنسخديه"],  # Enschede
        "2751283": ["ماستريخت"],  # Maastricht
        "2751773": ["ليدن"],  # Leiden
        "2756669": ["دوردريخت"],  # Dordrecht
        "2757345": ["دلفت"],  # Delft
        "2744118": ["زاندام"],  # Zaandam
        "2787149": ["سكاربيك", "سكربيك", "سخربيك"],  # Schaerbeek
        "2784821": ["فيرفييه"],  # Verviers
        "2791018": ["Molenbeek-Saint-Jean (مولنبيك)", "Molenbeek-Saint-Jean (مولينبيك)"],  # Molenbeek-Saint-Jean
        "2803138": ["أنفرس", "أنتفيرب"],  # Antwerp
        "2800866": ["بروكسيل"],  # Brussels
        "2797656": ["خنت", "غينت"],  # Gent
        "2800481": ["شارلروا"],  # Charleroi
        "2792482": ["لوفين", "لوفان"],  # Leuven
        "2803448": ["ألست"],  # Aalst
        "2791537": ["ميخيلين"],  # Mechelen
        "2992090": ["Montreuil (مونتروي)"],  # Montreuil
        "3037044": ["أرجنتوي"],  # Argenteuil
        "2995469": ["مارسيليا"],  # Marseille
        "2973783": ["ستراسبورج"],  # Strasbourg
        "2992166": ["مونبيلييه"],  # Montpellier
        "3014728": ["جرينوبل"],  # Grenoble
        "3033123": ["بيزنسون (بيزانسون)"],  # Besançon
        "2987914": ["بربينيان"],  # Perpignan
        "2640354": ["بيتربره", "بيتربورو"],  # Peterborough
        "2637627": ["سلاو"],  # Slough
        "2655524": ["بلاكبيرن", "بلاكبرن"],  # Blackburn
        "2651817": ["كرويدون"],  # Croydon
        "2639577": ["Reading (ريدينغ)", "ريدنغ"],  # Reading
        "2655603": ["برمنغهام", "برمنجهام"],  # Birmingham
        "2648579": ["جلاسكو", "جلاسجو"],  # Glasgow
        "2638077": ["شيفيلد"],  # Sheffield
        "2654675": ["بريستول (برستول)", "بريستول (برستل)"],  # Bristol
        "2655613": ["بيركنهيد", "بيركينهيد"],  # Birkenhead
        "2641170": ["نوتينغهام"],  # Nottingham
        "2646003": ["إزلنغتون", "إيزلينغتون"],  # Islington
        "2645425": ["Kingston upon Hull (كينغستون أبون هال)"],  # Kingston upon Hull
        "2636432": ["سوانسي", "سونزي"],  # Swansea
        "2637433": ["ساوثند أون سي"],  # Southend-on-Sea
        "2651347": ["دربي"],  # Derby
        "2637487": ["ساوثامبتون"],  # Southampton
        "2633691": ["ولفرهامبتون", "ولفرهامبتن"],  # Wolverhampton
        "2643339": ["لوتن (لوتون)"],  # Luton
        "2657832": ["أبيردين"],  # Aberdeen
        "2634853": ["والسال", "والسول"],  # Walsall
        "2646277": ["إيلفورد", "إلفورد"],  # Ilford
        "2654264": ["بيرنلي"],  # Burnley
        "2647425": ["هارو"],  # Harrow
        "2653941": ["كامبردج"],  # Cambridge
        "2642607": ["ميدلسبره"],  # Middlesbrough
        "2655237": ["بولتون"],  # Bolton
        "2646914": ["هاي ويكومب"],  # High Wycombe
        "2649808": ["إكستر"],  # Exeter
        "2634677": ["واتفورد"],  # Watford
        "2633709": ["ووكينغ"],  # Woking
        "2639272": ["روتشديل"],  # Rochdale
        "2634549": ["ويمبلي"],  # Wembley
        "2647632": ["هاليفاكس"],  # Halifax
        "2651286": ["ديوسبري"],  # Dewsbury
        "2638664": ["ساليسبري (سالزبوري)"],  # Salisbury
        "2639912": ["برسطن"],  # Preston
        "2641022": ["أولدم"],  # Oldham
        "6362987": ["سبتة"],  # Ceuta
        "2509954": ["فالنسيا"],  # Valencia
        "2512989": ["بالما دي مايوركا"],  # Palma
        "2521978": ["أليكانتي"],  # Alicante
        "2523920": ["باليرمو"],  # Palermo
        "3165185": ["ترييستي"],  # Trieste
        "3164603": ["فينيسيا"],  # Venice
        "3176959": ["فلورانسا"],  # Florence
        "3173435": ["ميلانو"],  # Milan
        "3176219": ["جنوى"],  # Genoa
        "3182164": ["برغامو"],  # Bergamo
        "2525068": ["قطانية"],  # Catania
        "2964180": ["غالواي"],  # Galway
        "2962943": ["ليمريك"],  # Limerick
        "6697759": ["جنوب دبلن"],  # South Dublin
        "2993458": ["موناكو"],  # Monaco
        "6691831": ["الفاتيكان"],  # Vatican City
        "706483": ["خاركيف"],  # Kharkiv
        "709930": ["دنبرو"],  # Dnipro
        "3093133": ["لودز"],  # Łódź
        "618426": ["تشيسيناو"],  # Chisinau
        "786714": ["برشتينا"],  # Pristina
        "786712": ["بريزرين"],  # Prizren
        "785238": ["سوفا ريكا"],  # Suva Reka
        "789996": ["إستوغ"],  # Istok
        "786950": ["Podujeva (بودوييفو)"],  # Podujeva
        "791580": ["ديشاني"],  # Deçan
        "784372": ["فيتينا"],  # Vitina
        "791122": ["دراغاش"],  # Dragash
        "784097": ["فوشتري"],  # Vushtrri
        "787456": ["أوراخوفاتش"],  # Orahovac
        "783770": ["زفيتشان"],  # Zvečan
        "789228": ["فوشا كوسوفا"],  # Kosovo Polje
        "2657896": ["زيوريخ"],  # Zürich
        "2659811": ["لوتسيرن"],  # Luzern
        "3161732": ["بيرغن"],  # Bergen
        "3137115": ["ستافانغر"],  # Stavanger
        "732770": ["بورغاس (بورجاس)"],  # Burgas
        "732263": ["ديميتروفغراد"],  # Dimitrovgrad
        "2772400": ["لينتس", "لينز"],  # Linz
        "2766824": ["زالتسبورغ"],  # Salzburg
        "255683": ["باتراس"],  # Pátra
        "258576": ["Lárisa (لاريسا)"],  # Lárisa
        "261745": ["هيراكليون"],  # Irákleion
        "2960316": ["لوكسمبورج"],  # Luxembourg
        "3042030": ["فادوتس", "فادوز"],  # Vaduz
        # The Americas, southern Africa and the Pacific.
        "4140963": ["واشنطن", "واشنطن العاصمة", "واشنطن دي سي"],  # Washington
        "5133273": ["كوينز"],  # Queens
        "5110266": ["برونكس", "البرونكس", "ذا برونكس"],  # The Bronx
        "5139568": ["ستاتن آيلاند", "جزيرة ستاتن"],  # Staten Island
        "5368361": ["لوس أنجلس", "لوس أنجليس"],  # Los Angeles
        "4887398": ["شيكاجو"],  # Chicago
        "4699066": ["هيوستون"],  # Houston
        "5308655": ["فينكس"],  # Phoenix
        "4726206": ["سان أنتونيو"],  # San Antonio
        "5392171": ["سان هوزيه (سان خوسيه)"],  # San Jose
        "4460243": ["شارلوت"],  # Charlotte
        "5506956": ["لاس فيجاس"],  # Las Vegas
        "5454711": ["ألبوكيركي"],  # Albuquerque
        "5318313": ["توكسون", "توسان"],  # Tucson
        "5417598": ["كولورادو سبرينغز"],  # Colorado Springs
        "4553433": ["تولسا", "تلسا"],  # Tulsa
        "5037649": ["مينيابوليس", "منيابولس"],  # Minneapolis
        "4335045": ["نيو أورليانز"],  # New Orleans
        "5206379": ["بيتسبرج"],  # Pittsburgh
        "4920423": ["فورت وين"],  # Fort Wayne
        "5110629": ["بافالو"],  # Buffalo
        "4155966": ["فورت لودرديل"],  # Fort Lauderdale
        "5402405": ["ثاوزند أوكس"],  # Thousand Oaks
        "4984247": ["آن أربور"],  # Ann Arbor
        "5383465": ["بيتسبورغ (بيتسبرج)"],  # Pittsburg
        "4995197": ["هامترامك"],  # Hamtramck
        "4277241": ["بيتسبرغ (بيتسبرج)"],  # Pittsburg
        "4259418": ["إنديانابولس"],  # Indianapolis
        "4347778": ["بلتيمور"],  # Baltimore
        "4951305": ["جنوب بوسطن"],  # South Boston
        "5072006": ["لنكن (لينكون)"],  # Lincoln
        "4719457": ["بلينو"],  # Plano
        "3530597": ["مكسيكو سيتي"],  # Mexico City
        "3998655": ["León de los Aldama (ليون)"],  # León de los Aldama
        "3703443": ["بنما", "مدينة بنما"],  # Panama City
        "3489854": ["كينغستون", "كنغستون"],  # Kingston
        "3492908": ["سانتو دومينغو", "سانتو دومينجو"],  # Santo Domingo
        "3378644": ["جورج توغن (جورج تاون)"],  # Georgetown
        "933773": ["غابورون"],  # Gaborone
        "993800": ["جوهانسبيرغ", "جوهانسبورغ", "جوهانسبرج"],  # Johannesburg
        "1007311": ["دوربان"],  # Durban
        "965301": ["بيترماريتسبورغ"],  # Pietermaritzburg
        "949880": ["Thembisa (تمبيسا)"],  # Thembisa
        "1017780": ["بوكسبورغ"],  # Boksburg
        "940909": ["ويلكوم"],  # Welkom
        "971421": ["نيوكاسل"],  # Newcastle
        "986822": ["كروغرسدورب"],  # Krugersdorp
        "939270": ["وايت بانك"],  # Emalahleni
        "1016670": ["بوتشابلو"],  # Botshabelo
        "3688689": ["بوجوتا"],  # Bogotá
        "2147714": ["سدني"],  # Sydney
        "2158177": ["ميلبورن"],  # Melbourne
        "2174003": ["بريزبان", "بريسبان"],  # Brisbane
        "2063523": ["برث"],  # Perth
        "2078025": ["أديلايد"],  # Adelaide
        "2165087": ["غولد كوست"],  # Gold Coast
        "2172517": ["كانبيرا"],  # Canberra
        "8310663": ["سنترال كوست"],  # Central Coast
        "2165798": ["جيلونغ"],  # Geelong
        "2175411": ["بلاكتاون"],  # Blacktown
        "2176947": ["بانكستاون"],  # Bankstown
        "2168943": ["ديفونبورت"],  # Devonport
        "3646738": ["كراكاس"],  # Caracas
        "3625549": ["بلنسية (فالنسيا)"],  # Valencia
        "6167865": ["تورونتو"],  # Toronto
        "5913490": ["كالجاري"],  # Calgary
        "6075357": ["ميسيسوغا"],  # Mississauga
        "6325494": ["كيبيك"],  # Québec
        "5950268": ["إيتوبيكوك"],  # Etobicoke
        "6066513": ["ماركهام"],  # Markham
        "6173577": ["فوغان"],  # Vaughan
        "5911606": ["بورنبي (برنابي)"],  # Burnaby
        "5964700": ["سودبري"],  # Greater Sudbury
        "1070940": ["أنتانانريفو"],  # Antananarivo
        "3441575": ["مونتيفيديو"],  # Montevideo
        "3718426": ["بورت أو برنس"],  # Port-au-Prince
        "2192362": ["كرايستشيرش"],  # Christchurch
        "2179537": ["ولينغتون"],  # Wellington
        "934154": ["بورت لويس"],  # Port Louis
        "935264": ["Saint-Denis (سان دوني)", "سان ديني"],  # Saint-Denis
        "934985": ["مباباني"],  # Mbabane
        "921815": ["مامودزو"],  # Mamoudzou
        "3576022": ["سانت جونز"],  # Saint John’s
        "2110257": ["Tarawa (تاراوا)"],  # Tarawa
        "2135171": ["بورت فيلا"],  # Port-Vila
        "2113779": ["ماجورو"],  # Majuro
        "241131": ["فكتوريا"],  # Victoria
        "4032402": ["Nuku‘alofa (نوكو ألوفا)"],  # Nuku‘alofa
        "3579925": ["سانت جورجز"],  # Saint George's
        "2081986": ["باليكير"],  # Palikir
        "2110394": ["فونافوتي"],  # Funafuti
        "8063361": ["نغيرولمود"],  # Ngerulmud
        "3860259": ["كوردوبا (قرطبة)"],  # Córdoba
        "3598132": ["غواتيمالا العاصمة"],  # Guatemala City
    },
    "bn": {
        # Arabia and the Gulf.
        "104515": ["মক্কা মুকাররমা", "মক্কা শরীফ"],  # Makkah
        "109223": ["মদিনা মুনাওয়ারা", "মদীনা মুনাওয়ারা"],  # Madinah
        "105343": ["জিদ্দা"],  # Jeddah
        "107968": ["তায়েফ"],  # Ta’if
        "109353": ["আল খারজ"],  # Al Kharj
        "109571": ["হফুফ", "আল আহসা", "হুফুফ", "আল হাসা"],  # Al Hufūf
        "109435": ["জুবাইল", "আল জুবাইল"],  # Al Jubayl
        "100425": ["ইয়ানবু"],  # Yanbu
        "109323": ["আল খোবার", "খোবার"],  # Khobar
        "106297": ["হাফার আল-বাতিন"],  # Hafar Al-Batin
        "106281": ["হাইল"],  # Ha'il
        "110336": ["দামাম"],  # Dammam
        "109101": ["আল মুবাররাজ"],  # Al Mubarraz
        "101732": ["উনাইজা", "উনাইজাহ"],  # Unaizah
        "105299": ["জাযান"],  # Jizan
        "107797": ["দাহরান"],  # Dhahran
        "108927": ["কাতিফ", "আল কাতিফ"],  # Al Qaţīf
        "103035": ["রাবিগ"],  # Rābigh
        "102891": ["রাস তানুরা"],  # Ras Tanura
        "109380": ["খাফজি"],  # Al Khafjī
        "103369": ["বিশা"],  # Bīshah
        "108648": ["Qurayyat (কুরাইয়াত)"],  # Qurayyat
        "102318": ["সাইহাট"],  # Sayhāt
        "109878": ["বুকাইরিয়া"],  # Al Bukayrīyah
        "107744": ["বদর"],  # Badr Ḩunayn
        "292913": ["আল আইন"],  # Al Ain City
        "292261": ["দেইরা", "দেরা"],  # Dayrah
        "11524601": ["জেবেল আলী"],  # Jebel Ali
        "292968": ["আবুধাবী"],  # Abu Dhabi
        "12042053": ["মুসাফফাহ"],  # Musaffah
        "292878": ["ফুজাইরাহ"],  # Fujairah
        "290594": ["উম্ম আল কুয়াইন", "উম্ম আল কোয়াইন"],  # Umm Al Quwain City
        "291696": ["খোর ফাক্কান"],  # Khawr Fakkān
        "6691091": ["আল কারামা"],  # Al Karama
        "6691113": ["পাম জুমেইরাহ"],  # The Palm Jumeirah
        "8469811": ["দুবাই ইন্টারনেট সিটি"],  # Dubai Internet City
        "7289825": ["বুর দুবাই"],  # Bur Dubai
        "13512674": ["লুসাইল"],  # Lusail
        "289888": ["আল রাইয়ান", "রাইয়ান"],  # Ar Rayyān
        "289915": ["আল ওয়াকরাহ"],  # Al Wakrah
        "289962": ["আল খোর"],  # Al Khawr
        "285787": ["কুয়েত সিটি", "কুয়েত শহর"],  # Kuwait City
        "285704": ["সালমিয়া"],  # As Sālimīyah
        "285811": ["ফাহাহিল"],  # Al Faḩāḩīl
        "285778": ["মাঙ্গাফ"],  # Al Manqaf
        "285782": ["মাহবৌলা"],  # Al Mahbūlah
        "412800": ["সাবাহ আল সালেম"],  # Şabāḩ as Sālim
        "285663": ["বেয়ান"],  # Bayān
        "285856": ["দাসমা"],  # Ad Dasmah
        "290332": ["মুহাররাক"],  # Al Muharraq
        "290247": ["হামাদ টাউন"],  # Madīnat Ḩamad
        "290104": ["সিত্রা"],  # Sitrah
        "290187": ["ইসা টাউন"],  # Madīnat ‘Īsá
        "290269": ["দার কুলাইব"],  # Dār Kulayb
        "287286": ["মাসকাট", "মস্কট", "মাসকট", "মাস্কট"],  # Muscat
        "288967": ["সীব", "সিব"],  # Seeb
        "287830": ["ইব্রি"],  # ‘Ibrī
        "286647": ["সাহাম"],  # Şaḩam
        "289011": ["Rustaq (রুস্তাক)"],  # Rustaq
        "286282": ["সুহার"],  # Sohar
        "288789": ["Barkā’ (বার্কা)"],  # Barkā’
        "286590": ["সামাইল"],  # Samā’il
        "288955": ["সোয়েক", "সুয়াইক"],  # As Suwayq
        "288899": ["বাহলা"],  # Bahlā’
        "287814": ["ইজকি"],  # Izkī
        "288721": ["বিদবিদ"],  # Bidbid
        "71137": ["সানা", "সানআ"],  # Sanaa
        "415189": ["এডেন", "আদেন"],  # Aden
        "79415": ["আল হোদাইদা"],  # Al Ḩudaydah
        "69500": ["জাবিদ", "যাবিদ"],  # Zabīd
        # Iraq, Syria, Jordan, Lebanon and Palestine.
        "99072": ["মসুল", "মোসুল"],  # Mosul
        "95446": ["এরবিল", "আরবিল", "ইরবিল"],  # Erbil
        "94787": ["কিরকুক"],  # Kirkuk
        "98860": ["নাজাফ", "নজফ"],  # Najaf
        "98463": ["সুলায়মানিয়া", "সুলাইমানিয়া"],  # Sulaymaniyah
        "99454": ["ফালুজা"],  # Al Fallūjah
        "98854": ["নাসিরিয়া"],  # Nasiriyah
        "7802746": ["সদর সিটি"],  # Sadr City
        "99347": ["হিল্লা"],  # Al Hillah
        "96994": ["দোহুক"],  # Dihok
        "99762": ["দিওয়ানিয়া"],  # Al Diwaniyah
        "99131": ["কুত"],  # Al-Kut
        "98717": ["রামাদি"],  # Ramadi
        "91597": ["সামাররা"],  # Sāmarrā’
        "97990": ["বাকুবা"],  # Baqubah
        "90150": ["তিকরিত"],  # Tikrīt
        "100077": ["আবু গারিব"],  # Abū Ghurayb
        "99608": ["আমারাহ"],  # Al ‘Amārah
        "95005": ["কালার"],  # Kelar
        "98622": ["আশ শাত্রাহ"],  # Ash Shaţrah
        "281184": ["জেরুজালেম", "বায়তুল মুকাদ্দাস", "বাইতুল মুকাদ্দাস", "আল কুদস"],  # Jerusalem
        "7303419": ["পূর্ব জেরুজালেম", "পূর্ব জেরুসালেম"],  # East Jerusalem
        "281124": ["খান ইউনিস", "খান ইউনুস"],  # Khān Yūnis
        "281129": ["জাবালিয়া"],  # Jabālyā
        "282615": ["নাবলুস", "নাবুলুস"],  # Nablus
        "281102": ["রাফাহ"],  # Rafaḩ
        "283506": ["জেনিন"],  # Janīn
        "284315": ["বেথলেহেম", "বেথেলহেম"],  # Bethlehem
        "281133": ["গাজা শহর"],  # Gaza
        "281141": ["দেইর আল-বালাহ"],  # Dayr al Balaḩ
        "281145": ["বেইত লাহিয়া"],  # Bayt Lāhyā
        "282457": ["কালকিলিয়া"],  # Qalqīlyah
        "281146": ["বেইত হানুন"],  # Bayt Ḩānūn
        "281109": ["নুসেইরাত"],  # An Nuşayrāt
        "284375": ["বাত্তির"],  # Battir
        "6945291": ["জেরুজালেমের পুরাতন শহর"],  # Old City
        "281148": ["বনি সুহেইলা"],  # Banī Suhaylā
        "294801": ["হাইফা"],  # Haifa
        "294098": ["নাজারেথ", "নাসরত"],  # Nazareth
        "293397": ["তেল আবিব"],  # Tel Aviv
        "295629": ["আশদোদ"],  # Ashdod
        "295530": ["বীরশেবা", "বিরশেবা"],  # Beersheba
        "295620": ["আশকেলন", "আসকালান"],  # Ashkelon
        "293253": ["জাফা", "ইয়াফা"],  # Jaffa
        "295721": ["আক্রে"],  # Acre
        "248946": ["ইরবিদ"],  # Irbid
        "250774": ["আকাবা"],  # Aqaba
        "248370": ["মাদাবা"],  # Mādabā
        "250582": ["মাফরাক"],  # Mafraq
        "248382": ["মাআন"],  # Ma'an
        "248875": ["জেরাশ"],  # Jarash
        "6946409": ["কারাক"],  # Karak City
        "247105": ["সাহাব"],  # Saḩāb
        "170063": ["হালাব"],  # Aleppo
        "170654": ["দামেশক"],  # Damascus
        "169577": ["হিমস"],  # Homs
        "173576": ["লাতাকিয়া"],  # Latakia
        "173377": ["কামিশলি"],  # Al Qāmishlī
        "166716": ["ইয়ারমুক শিবির"],  # al-Yarmūk
        "167357": ["মানবিজ"],  # Manbij
        "172408": ["সুয়াইদা", "সুয়েইদা"],  # As-Suwayda
        "163808": ["পালমিরা"],  # Tadmur
        "172256": ["কোবানি"],  # ‘Ayn al ‘Arab
        "169174": ["জারামানা"],  # Jaramānā
        "172374": ["তাবকা"],  # Al-Tabqa
        "266826": ["ত্রিপোলি (ত্রিপলি)"],  # Tripoli
        "267008": ["টায়ার"],  # Tyre
        "277130": ["বালবেক"],  # Baalbek
        "278832": ["নাকুরা"],  # En Nâqoûra
        "273203": ["Byblos (জুবাইল)"],  # Byblos
        # Africa.
        "361320": ["ফাইয়ুম"],  # Al Fayyum
        "361055": ["ইসমাইলিয়া"],  # Ismailia
        "361058": ["আলেক্সান্দ্রিয়া"],  # Alexandria
        "349076": ["শুবরা এল খেইমা"],  # Shubrā al Khaymah
        "358619": ["পোর্ট সাইদ", "পোর্ট সৈয়দ"],  # Port Said
        "360761": ["মানসুরা"],  # Al Mansurah
        "347497": ["তানতা"],  # Tanta
        "359493": ["জাগাজিগ"],  # Zagazig
        "360502": ["লুক্সোর"],  # Luxor
        "358448": ["দামানহুর"],  # Damanhur
        "7799991": ["নিউ কায়রো"],  # New Cairo
        "358048": ["দামিয়েত্তা"],  # Damietta
        "350203": ["রোসেটা"],  # Rosetta
        "360686": ["মিনিয়া"],  # Minya
        "359173": ["বেনি সুয়েফ"],  # Banī Suwayf
        "347796": ["সোহাগ"],  # Sohag
        "355795": ["হেলওয়ান"],  # Ḩalwān
        "361291": ["হুরগাদা"],  # Hurghada
        "361546": ["আল আরিশ"],  # Arīsh
        "349340": ["শারম আল শেখ", "শার্ম আল শেখ", "শারম এল শেখ"],  # Sharm el-Sheikh
        "360829": ["এল মাহাল্লা এল কুবরা"],  # Al Maḩallah al Kubrá
        "88319": ["বেনগাজি", "বেনগাজী"],  # Benghazi
        "2210247": ["ত্রিপলি"],  # Tripoli
        "2216885": ["জাবিয়া", "জাওয়িয়া"],  # Zawiya
        "81302": ["তোবরুক", "তবরুক"],  # Tobruk
        "2210554": ["সিরতে"],  # Sirte
        "87205": ["দেরনা", "দারনা"],  # Darnah
        "2212771": ["সাব্রাতা"],  # Şabrātah
        "2218840": ["বনি ওয়ালিদ"],  # Bani Walid
        "2208425": ["জুয়ারা"],  # Zuwarah
        "2208485": ["যলিতেন"],  # Zliten
        "379252": ["খার্তুম", "খারতুম"],  # Khartoum
        "365137": ["ওমদুরমান"],  # Omdurman
        "377039": ["পোর্ট সুদান"],  # Port Sudan
        "379555": ["আল ফাশির"],  # El Fasher
        "371760": ["কস্টি"],  # Kosti
        "378231": ["আটবারা"],  # Atbara
        "380129": ["আদ দুয়িম"],  # Ad Douiem
        "2542715": ["মেকনেস"],  # Meknes
        "2528910": ["তেতুয়ান"],  # Tétouan
        "2542997": ["মারাক্কেশ", "মারাকেচ"],  # Marrakesh
        "2553604": ["কাসাব্লাঙ্কা", "ক্যাসাব্লাঙ্কা"],  # Casablanca
        "2548885": ["ফেজ"],  # Fes
        "2530335": ["তানজিয়ার", "তানজাহ"],  # Tangier
        "2537763": ["সালে"],  # Salé
        "2541479": ["নাদোর"],  # Nador
        "2558545": ["আল হসেইমা"],  # Al Hoceïma
        "2529013": ["তেমারা"],  # Temara
        "2537881": ["সাফি"],  # Safi
        "2544248": ["খুরিবাগ"],  # Khouribga
        "2529317": ["তাজা"],  # Taza
        "232422": ["কাম্পালা"],  # Kampala
        "233508": ["এন্টেবে", "এনটেবে", "এন্টেবি"],  # Entebbe
        "202061": ["কিগালি"],  # Kigali
        "890299": ["হারারে"],  # Harare
        "894701": ["বুলাওয়ে", "বুলাওয়েও"],  # Bulawayo
        "1040652": ["মাপুতো"],  # Maputo
        "373303": ["জুবা"],  # Juba
        "2332459": ["লাগোস"],  # Lagos
        "2335727": ["কাদুনা"],  # Kaduna
        "2331447": ["মাইদুগুরি"],  # Maiduguri
        "2322911": ["সোকোতো"],  # Sokoto
        "2335953": ["জোস"],  # Jos
        "2317765": ["জারিয়া"],  # Zaria
        "2326016": ["ওনিৎসাঁ"],  # Onitsha
        "2353151": ["আবা"],  # Aba
        "2319133": ["ওয়ারি"],  # Warri
        "2338900": ["ইফে"],  # Ile-Ife
        "993800": ["জোহান্সবার্গ"],  # Johannesburg
        "953781": ["সোয়েটো"],  # Soweto
        "964420": ["পোর্ট এলিজাবেথ", "গকেবেরহা"],  # Gqeberha
        "965301": ["পিটারমারিৎজবার্গ"],  # Pietermaritzburg
        "1018725": ["ব্লুমফন্টেইন"],  # Bloemfontein
        "1006984": ["ইস্ট লন্ডন"],  # East London
        "1105777": ["সেঞ্চুরিয়ন"],  # Centurion
        "964349": ["পচেফস্ট্রুম"],  # Potchefstroom
        "990930": ["কিম্বার্লি"],  # Kimberley
        "944385": ["ভেরেনিজিং"],  # Vereeniging
        "940909": ["ওয়েলকম"],  # Welkom
        "971421": ["নিউক্যাসল"],  # Newcastle
        "958724": ["রাসটেনবার্গ"],  # Rustenburg
        "1016670": ["বতশাবেলো"],  # Botshabelo
        "986822": ["ক্রুগার্সডর্প"],  # Krugersdorp
        "2293538": ["আবিদজান"],  # Abidjan
        "2279755": ["ইয়ামুসুক্রো"],  # Yamoussoukro
        "160263": ["দারুস সালাম", "দার-উস-সালাম"],  # Dar es Salaam
        "160196": ["দোদোমা"],  # Dodoma
        "148730": ["জানজিবার"],  # Zanzibar
        "2460596": ["বামাকো"],  # Bamako
        "2449067": ["টিম্বাকটু"],  # Timbuktu
        "2298890": ["কুমাসি"],  # Kumasi
        "2294877": ["তামালে"],  # Tamale
        "2357048": ["ওয়াগাদুগু", "উয়াগাদুগু"],  # Ouagadougou
        "2365267": ["লোমে"],  # Lomé
        "2260535": ["ব্রাজাভিল"],  # Brazzaville
        "2422465": ["কোনাক্রি"],  # Conakry
        "2427123": ["এনজামেনা"],  # N'Djamena
        "1070940": ["আন্তানানারিভো"],  # Antananarivo
        "2220957": ["ইয়াউন্দে"],  # Yaoundé
        "186301": ["মোম্বাসা"],  # Mombasa
        "184622": ["নাকুরু"],  # Nakuru
        "191245": ["কিসুমু"],  # Kisumu
        "927967": ["লিলংগুয়ে"],  # Lilongwe
        "2399697": ["লিব্রেভিল", "লিব্রভিল"],  # Libreville
        "2389853": ["বাঙ্গুই", "বাংগুই"],  # Bangui
        "2409306": ["ফ্রিটাউন"],  # Freetown
        "2394819": ["কোটোনো"],  # Cotonou
        "2392087": ["পর্তো নোভো", "Porto-Novo (পোর্তো নোভো)"],  # Porto-Novo
        "343300": ["আসমারা"],  # Asmara
        "331180": ["মেকেলে"],  # Mek'ele
        "335035": ["হারার"],  # Harar
        "2501152": ["কনস্টান্টিন (কনস্টান্টাইন)"],  # Constantine
        "2503769": ["ব্লিদা"],  # Blida
        "2475687": ["তলেমসেন"],  # Tlemcen
        "3352136": ["উইন্ডহুক", "উইন্ডহোক"],  # Windhoek
        "932505": ["মাসেরু"],  # Maseru
        "2467454": ["স্ফ্যাক্স"],  # Sfax
        "2464915": ["সুসে"],  # Sousse
        "2473449": ["কাইরুয়ান"],  # Kairouan
        "2472706": ["বিজের্তে"],  # Bizerte
        "2473493": ["মোনাস্তির"],  # Monastir
        "933773": ["গাবোরোন"],  # Gaborone
        "64435": ["বেরবেরা"],  # Berbera
        "64536": ["বাইদোয়া"],  # Baidoa
        "64021": ["Borama (বোরামা)"],  # Borama
        "65785": ["আফগোয়ে"],  # Afgooye
        "56166": ["জিলিব"],  # Jilib
        "56399": ["জামামি"],  # Jamaame
        "2462881": ["আল-আইয়ুন", "Laayoune (লাইয়ুন)", "লা-আয়ুন"],  # Laayoune
        "2309527": ["মালাবো"],  # Malabo
        "935264": ["সাঁ দ্যনি"],  # Saint-Denis
        "3374333": ["প্রায়া"],  # Praia
        "934985": ["এম্বাবানে"],  # Mbabane
        "921772": ["মোরোনি"],  # Moroni
        "426272": ["গিতেগা"],  # Gitega
        "921815": ["মামুদজু"],  # Mamoudzou
        "2410763": ["সাঁউ তুমে"],  # São Tomé
        "2413876": ["বাঞ্জুল"],  # Banjul
        "241131": ["ভিক্তোরিয়া", "ভিক্টোরিয়া"],  # Victoria
        # Turkey, Iran, Afghanistan, Central Asia and the Caucasus.
        "745044": ["ইস্তানবুল"],  # Istanbul
        "304922": ["মালাতিয়া"],  # Malatya
        "304531": ["মেরসিন", "মারসিন"],  # Mersin
        "323786": ["আংকারা"],  # Ankara
        "314830": ["গাজিয়ানতেপ"],  # Gaziantep
        "316541": ["দিয়ারবাকির", "দিয়ারবাকর"],  # Diyarbakır
        "323777": ["আন্তালিয়া", "আনতালিয়া"],  # Antalya
        "315202": ["এসকিশেহির"],  # Eskişehir
        "738329": ["উস্কুদার"],  # Üsküdar
        "298333": ["উরফা"],  # Şanlıurfa
        "323779": ["আন্তাকিয়া"],  # Antakya
        "310859": ["কাহরামানমারাশ", "কাহরামানমারাস"],  # Kahramanmaraş
        "747158": ["ফাতিহ"],  # Fatih
        "317109": ["দেনিজলি"],  # Denizli
        "738648": ["ত্রাবজোন", "ট্রাবজোন"],  # Trabzon
        "747712": ["এদির্নে"],  # Edirne
        "304797": ["মারদিন"],  # Mardin
        "320995": ["বোদরুম"],  # Bodrum
        "6955677": ["চাঙ্কায়া"],  # Çankaya
        "418863": ["ইসফাহান", "ইস্পাহান", "এসফাহান"],  # Isfahan
        "113646": ["তাবরিজ", "তাব্রিজ"],  # Tabriz
        "115019": ["শিরাজ"],  # Shiraz
        "119208": ["কোম"],  # Qom
        "128226": ["কেরমানশাহ"],  # Kermanshah
        "118743": ["রাশত"],  # Rasht
        "128234": ["কেরমান", "কারমান"],  # Kerman
        "132144": ["Hamadān (হামাদান)"],  # Hamadān
        "111822": ["ইয়াজদ"],  # Yazd
        "143083": ["আর্দাবিল"],  # Ardabīl
        "119505": ["কাজভিন"],  # Qazvin
        "128747": ["কারাজ"],  # Karaj
        "144448": ["আহভাজ", "আহওয়াজ"],  # Ahvaz
        "121801": ["উরমিয়া"],  # Orūmīyeh
        "1159301": ["জাহেদান"],  # Zahedan
        "143127": ["আরাক"],  # Arāk
        "111453": ["জানজান"],  # Zanjan
        "127319": ["খোররামশাহর"],  # Khorramshahr
        "127349": ["খোররামাবাদ"],  # Khorramabad
        "128476": ["কাশান"],  # Kashan
        "116996": ["Sari (সারি)"],  # Sari
        "132892": ["গোরগান", "গর্গান"],  # Gorgān
        "145459": ["আবাদান"],  # Abadan
        "122285": ["নিশাপুর"],  # Neyshābūr
        "139817": ["বুশেহর"],  # Bushehr
        "1161724": ["চাবাহার"],  # Chabahar
        "117574": ["সানানডাজ"],  # Sanandaj
        "1526273": ["আস্তানা", "নুর-সুলতান"],  # Astana
        "1526384": ["আলমাতি"],  # Almaty
        "610611": ["আকতোবে"],  # Aktobe
        "609655": ["কারাগান্ডা"],  # Karagandy
        "610612": ["আকতাউ"],  # Aktau
        "1518262": ["তেমিরতাউ"],  # Temirtau
        "1519843": ["রুদনি"],  # Rudnyy
        "1524325": ["একিবাস্তুজ"],  # Ekibastuz
        "1221874": ["দুশানবে", "দুশান্‌বে"],  # Dushanbe
        "1221194": ["কুলোব"],  # Kŭlob
        "1514879": ["খুজান্দ"],  # Khujand
        "1220253": ["ইসতারাওসান"],  # Istaravshan
        "1220798": ["পাঞ্জাকেন্ত"],  # Panjakent
        "1221614": ["ইশকাশিম"],  # Ishqoshim
        "1216265": ["সমরখন্দ"],  # Samarkand
        "1512569": ["তাসখন্দ"],  # Tashkent
        "1513157": ["নামানগান"],  # Namangan
        "1514019": ["ফেরগানা", "ফারগানা"],  # Fergana
        "1217662": ["বুখারা (বোখারা)"],  # Bukhara
        "1512979": ["কোকান্দ"],  # Qo‘qon
        "1215957": ["তিরমিজ"],  # Tirmiz
        "1513604": ["খিভা"],  # Xiva
        "1513243": ["মার্গিলান"],  # Marg‘ilon
        "611717": ["তিবিলিসি", "তিবলিসি"],  # Tbilisi
        "615532": ["বাতুমি"],  # Batumi
        "162183": ["আশগাবাত", "এশকাবাদ"],  # Ashgabat
        "1219762": ["বেরামালি"],  # Bayramaly
        "1133616": ["মাজার-ই-শরিফ", "মাজার শরিফ"],  # Mazār-e Sharīf
        "1141269": ["গজনি", "গজনী"],  # Ghazni
        "1147290": ["বলখ", "বালখ"],  # Balkh
        "1147513": ["বাগরাম"],  # Bagrām
        "1141857": ["গারদেজ"],  # Gardez
        "1136469": ["খোস্ত"],  # Khōst
        "1130490": ["পুল-ই-খুমরি"],  # Pul-e Khumrī
        "1125444": ["শেবেরগান"],  # Shibirghān
        "1145352": ["চারিকার"],  # Charikar
        "1120985": ["জারাঞ্জ"],  # Zaranj
        "1134720": ["লস্করগাহ"],  # Lashkar Gāh
        "1131316": ["পাঘমান"],  # Paghmān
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
        "1185121": ["শাহজাদপুর"],  # Shāhzādpur
        "7701354": ["আজিমপুর"],  # Azimpur
        "6414184": ["ফটিকছড়ি"],  # Bibir Hat
        "1185183": ["লাকসাম"],  # Lākshām
        "1185207": ["ঈশ্বরদী"],  # Ishwardi
        "1188569": ["সরিষাবাড়ী"],  # Sarishābāri
        "1185105": ["সুনামগঞ্জ"],  # Sunāmganj
        "1348441": ["মানিকগঞ্জ"],  # Mānikganj
        "7646711": ["পটুয়াখালী"],  # Patuakhali
        "1185236": ["রায়পুর"],  # Rāipur
        "1185166": ["মৌলভীবাজার"],  # Maulavi Bāzār
        "1185127": ["রামগঞ্জ"],  # Rāmganj
        "1185138": ["পিরোজপুর"],  # Pirojpur
        "1185252": ["খাগড়াছড়ি"],  # Khagrachhari
        "1185108": ["Shibganj (শিবগঞ্জ)"],  # Shibganj
        # India.
        "1275339": ["মুম্বাই", "বোম্বাই", "বোম্বে", "বম্বে"],  # Mumbai
        "1264527": ["মাদ্রাজ"],  # Chennai
        "1277333": ["ব্যাঙ্গালোর", "বেঙ্গালুরু", "বেঙ্গালোর"],  # Bengaluru
        "1269843": ["হায়দরাবাদ", "হায়দারাবাদ"],  # Hyderabad
        "1264733": ["লখনউ", "লখনৌ"],  # Lucknow
        "1253573": ["বরোদা", "ভাদোদারা"],  # Vadodara
        "1259229": ["পুনে", "পুনা"],  # Pune
        "1261481": ["নয়াদিল্লি", "নতুন দিল্লি", "নয়া দিল্লি"],  # New Delhi
        "1273294": ["দিল্লী"],  # Delhi
        "1275004": ["কলিকাতা", "কোলকাতা", "ক্যালকাটা"],  # Kolkata
        "1255364": ["সুরাট", "সুরত"],  # Surat
        "1267995": ["কানপুর"],  # Kanpur
        "1273865": ["কোয়েম্বাটুর", "কোয়েম্বাটোর"],  # Coimbatore
        "1254661": ["থানে", "ঠাণে"],  # Thāne
        "1264728": ["লুধিয়ানা"],  # Ludhiana
        "1264521": ["মাদুরাই"],  # Madurai
        "1279259": ["আগ্রা"],  # Agra
        "1271951": ["ফরিদাবাদ"],  # Faridabad
        "1258847": ["রাজকোট"],  # Rājkot
        "1268295": ["কল্যাণ"],  # Kalyān
        "1263214": ["মিরাট", "মীরাট", "মেরঠ"],  # Meerut
        "1272979": ["ধানবাদ"],  # Dhanbad
        "1253405": ["বারাণসী", "বেনারস", "কাশী", "বারানসি", "Varanasi (বারানসী)"],  # Varanasi
        "1278994": ["প্রয়াগরাজ", "এলাহাবাদ"],  # Prayagraj
        "1253102": ["বিশাখাপত্তনম", "ভাইজাগ"],  # Visakhapatnam
        "1270583": ["গোয়ালিয়র"],  # Gwalior
        "1266049": ["কোটা"],  # Kota
        "1256436": ["শোলাপুর", "সোলাপুর"],  # Sholapur
        "1254388": ["তিরুচিরাপল্লী", "তিরুচিরাপল্লি", "ত্রিচি"],  # Tiruchirappalli
        "1279017": ["আলিগড়", "আলীগড়"],  # Alīgarh
        "1277013": ["বেরেলি", "বরেলি", "বেরেলী"],  # Bareilly
        "1253184": ["বিজয়ওয়াড়া"],  # Vijayawada
        "1262321": ["মাইসোর", "মহীশুর"],  # Mysuru
        "1271476": ["গৌহাটি"],  # Guwahati
        "1270642": ["গুরগাঁও", "গুড়গাঁও"],  # Gurugram
        "1254163": ["ত্রিবান্দ্রম", "তিরুঅনন্তপুরম"],  # Thiruvananthapuram
        "1273874": ["কোচিন"],  # Kochi
        "1259425": ["পুদুচেরি", "পন্ডিচেরি", "পণ্ডিচেরি"],  # Puducherry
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
        "1266436": ["কোচবিহার", "কুচবিহার"],  # Koch Bihār
        "1269388": ["জলপাইগুড়ি"],  # Jalpāiguri
        "1279233": ["আমেদাবাদ"],  # Ahmedabad
        "1275841": ["ভূপাল"],  # Bhopal
        "1261731": ["নাসিক"],  # Nashik
        "1254361": ["তিরুনেলভেলি"],  # Tirunelveli
        "1278149": ["ঔরঙ্গাবাদ", "আওরঙ্গবাদ"],  # Aurangabad
        "1258526": ["রাঁচী"],  # Ranchi
        "1269633": ["জব্বলপুর"],  # Jabalpur
        "1268865": ["জোধপুর"],  # Jodhpur
        "1274746": ["চণ্ডীগড়", "চন্ডিগড়"],  # Chandigarh
        "1254348": ["তিরুপ্পুর"],  # Tiruppur
        "1269920": ["হুবলি"],  # Hubballi
        "1257629": ["সালেম"],  # Salem
        "1262801": ["মোরাদাবাদ"],  # Morādābād
        "1252948": ["ওয়ারাঙ্গল", "ওয়ারঙ্গল"],  # Warangal
        "1270927": ["গোরখপুর"],  # Gorakhpur
        "1275665": ["বিকানের", "বিকানীর"],  # Bikaner
        "1276032": ["ভাবনগর"],  # Bhavnagar
        "1269321": ["জম্মু"],  # Jammu
        "1275362": ["Bokāro (বোকারো)"],  # Bokāro
        "1265873": ["কালিকট"],  # Kozhikode
        "1266285": ["কোলহাপুর", "কোলাপুর"],  # Kolhāpur
        "1270752": ["গুলবর্গা"],  # Kalaburagi
        "1279159": ["আজমির", "আজমীর", "আজমের"],  # Ajmer
        "1273313": ["দেহরাদুন"],  # Dehradun
        "1253914": ["উজ্জৈন"],  # Ujjain
        "1263780": ["মাঙ্গালোর"],  # Mangaluru
        "1276533": ["বেলগাঁও", "বেলগাম"],  # Belagavi
        "1257806": ["সাহারানপুর", "সহারনপুর"],  # Sahāranpur
        "1253286": ["ভেলোর", "ভেল্লোর"],  # Vellore
        "1271439": ["গয়া"],  # Gaya
        "1260107": ["পাতিয়ালা", "পাটিয়ালা"],  # Patiāla
        "1256409": ["শ্যামনগর"],  # Shyamnagar
        "1255783": ["সোনারপুর", "রাজপুর সোনারপুর"],  # Rajpur Sonarpur
        "1269006": ["ঝাঁসি", "ঝাঁসী"],  # Jhānsi
        "1276300": ["ভাগলপুর"],  # Bhāgalpur
        "1275637": ["বিলাসপুর"],  # Bilāspur
        "1262330": ["মুজাফফরপুর"],  # Muzaffarpur
        "1262332": ["মুজাফফরনগর", "মুজফফরনগর"],  # Muzaffarnagar
        "1263364": ["মথুরা"],  # Mathura
        "1275701": ["বিজয়পুরা", "বিজাপুর"],  # Vijayapura
        "1254187": ["ত্রিশূর"],  # Thrissur
        "1271885": ["ফিরোজাবাদ"],  # Fīrozābād
        "1265711": ["কুলটি"],  # Kulti
        "1275716": ["বিহার শরিফ", "বিহার শরীফ"],  # Bihār Sharīf
        "1258599": ["রামপুর"],  # Rāmpur
        "1273491": ["দ্বারভাঙ্গা", "দারভাঙ্গা"],  # Darbhanga
        "1260476": ["পানিপথ", "পানিপত"],  # Panipat
        "1254360": ["তিরুপতি"],  # Tirupati
        "7279746": ["নয়ডা"],  # Noida
        "1258315": ["রৌরকেল্লা"],  # Rourkela
        "1267480": ["কাটিহার"],  # Katihar
        "1256422": ["শ্রীরামপুর"],  # Shrīrāmpur
        "1259184": ["পুরী"],  # Puri
        "1270351": ["হরিদ্বার"],  # Haridwar
        "1269910": ["হুগলি", "হুগলী"],  # Hugli
        "1256237": ["সিমলা"],  # Shimla
        "1256639": ["শান্তিপুর"],  # Shāntipur
        "1272552": ["ডিমাপুর"],  # Dimāpur
        "1268820": ["যোরহাট", "জোরহাট"],  # Jorhat
        "1259163": ["পুরুলিয়া"],  # Puruliya
        "1261163": ["নগাঁও"],  # Nagaon
        "1254432": ["তিনসুকিয়া"],  # Tinsukia
        "1261669": ["নবদ্বীপ"],  # Navadwīp
        "1266489": ["কিশানগঞ্জ", "কিশনগঞ্জ"],  # Kishanganj
        "1268293": ["কল্যাণী"],  # Kalyani
        "11184435": ["Shrirampur (শ্রীরামপুর)"],  # Shrirampur
        "1275346": ["শান্তিনিকেতন"],  # Bolpur
        "1279003": ["আলিপুরদুয়ার"],  # Alīpur Duār
        "1272694": ["ধুবড়ী"],  # Dhubri
        "1253079": ["বৃন্দাবন"],  # Vrindāvan
        "1267758": ["করিমগঞ্জ"],  # Karīmganj
        "1271151": ["গোয়ালপাড়া"],  # Goālpāra
        "1276867": ["বরপেটা"],  # Barpeta
        "1262412": ["মুর্শিদাবাদ"],  # Murshidābād
        "1348562": ["Srirāmpur (শ্রীরামপুর)"],  # Srirāmpur
        "12165956": ["কাল্লাকুরিচি"],  # Kallakurichi
        "1253133": ["বিরার", "ভিরার"],  # Virār
        "1261162": ["নবরঙ্গপুর"],  # Nowrangapur
        "1278718": ["অমরাবতী"],  # Amravati
        "1257416": ["সাংলি"],  # Sāngli
        "1261977": ["নান্দেড়"],  # Nanded
        "1261529": ["নেল্লোর"],  # Nellore
        "1272013": ["ইরোড"],  # Erode
        "1267696": ["করোল বাগ"],  # Karol Bāgh
        "1264115": ["Malegaon (মালেগাঁও)"],  # Malegaon
        "1278840": ["অম্বাত্তুর"],  # Ambattur
        "1258662": ["রামাগুন্ডাম"],  # Rāmgundam
        "1273368": ["দাবণগেরে"],  # Davangere
        "1266122": ["কোরবা"],  # Korba
        "1268561": ["কাকিনাড়া"],  # Kākināda
        "1258932": ["রাজামুন্দ্রি"],  # Rajamahendravaram
        "1279228": ["আহমেদনগর"],  # Ahilyanagar
        "1275960": ["ভিলওয়ারা"],  # Bhilwara
        "1278130": ["আবাড়ি"],  # Avadi
        "1273800": ["কাডাপা"],  # Kadapa
        "1256728": ["শাহজাহানপুর"],  # Shāhjānpur
        "1268773": ["জুনাগড়"],  # Jūnāgadh
        "1261258": ["নিজামাবাদ"],  # Nizāmābād
        "1254089": ["তুমকুর"],  # Tumkūr
        "1270022": ["হিসার"],  # Hisar
        "1267708": ["কার্নাল"],  # Karnāl
        "1277539": ["বালি"],  # Bāli
        "1272543": ["দিন্দিগুল"],  # Dindigul
        "1267755": ["করিমনগর"],  # Karīmnagar
        "1255744": ["সোনিপথ"],  # Sonīpat
        "1269395": ["জালনা"],  # Jālna
        "1257022": ["সাতনা"],  # Satna
        "1257845": ["সাগর"],  # Saugor
        "12032137": ["কুশীনগর"],  # Kushinagar
        "1278672": ["অনন্তপুর"],  # Anantapur
        "1258342": ["রতলাম", "রৎলাম"],  # Ratlām
        "1278985": ["আলেপ্পি"],  # Alappuzha
        "1271685": ["শ্রীগঙ্গানগর"],  # Sri Ganganagar
        "1259012": ["রায়চুর"],  # Rāichūr
        "1253993": ["উটি", "উদগমণ্ডলম"],  # Ooty
        "1253084": ["বিজয়নগরম"],  # Vizianagaram
        "1262204": ["নাগারকোলি"],  # Nāgercoil
        "1262395": ["মুরওয়ারা"],  # Murwāra
        "1252797": ["যমুনানগর"],  # Yamuna Nagar
        "1262775": ["মোরবি", "মর্বি"],  # Morvi
        "1256922": ["সেকেন্দ্রাবাদ"],  # Secunderabad
        "1257540": ["সম্ভল", "সাম্বাল"],  # Sambhal
        "1275899": ["ভিওয়ানি"],  # Bhiwāni
        "1264637": ["মসুলিপত্তনম"],  # Machilīpatnam
        "1264389": ["মেহসানা"],  # Mahesāna
        "1264407": ["মাহবুবনগর"],  # Mahbūbnagar
        "1255560": ["সুজনগড়"],  # Sūjāngarh
        "1256052": ["সিরসা"],  # Sirsa
        "1277799": ["বাহরাইচ"],  # Bahraigh
        "1274304": ["ছিন্দওয়াড়া"],  # Chhindwāra
        "1276100": ["ভারুচ"],  # Bharūch
        "1275163": ["বুদাউন"],  # Budaun
        "8740322": ["রুদ্রপুর"],  # Rudrapur
        "1273581": ["দানাপুর"],  # Dinapore
        "1274220": ["চিকমাগালুর"],  # Chikmagalūr
        "1271883": ["ফিরোজপুর"],  # Firozpur
        "1264588": ["মারগাও"],  # Madgaon
        "1277085": ["Bāramūla (বারামুলা)"],  # Bāramūla
        "1277590": ["Bāli (বালি)"],  # Bāli
        "1275700": ["Bījāpur (বিজাপুর)"],  # Bījāpur
        "1271976": ["ফৈজাবাদ", "Fyzābād (ফয়জাবাদ)"],  # Fyzābād
        # Pakistan, Nepal, Sri Lanka, the Maldives and Myanmar.
        "1179400": ["ফয়সালাবাদ", "ফয়সলাবাদ"],  # Faisalabad
        "1177662": ["গুজরানওয়ালা"],  # Gujranwala
        "1169825": ["মুলতান"],  # Multan
        "1176734": ["হায়দ্রাবাদ"],  # Hyderabad
        "1183880": ["বাহাওয়ালপুর", "ভাওয়ালপুর"],  # Bahawalpur
        "1166000": ["সারগোধা", "সারগোদা"],  # Sargodha
        "1174872": ["করাচি"],  # Karachi
        "1168197": ["পেশোয়ার"],  # Peshawar
        "1166993": ["রাওয়ালপিণ্ডি"],  # Rawalpindi
        "1183460": ["বান্নু"],  # Bannu
        "1164909": ["সিয়ালকোট"],  # Sialkot
        "1180281": ["ডেরা ইসমাইল খান"],  # Dera Ismail Khan
        "1169607": ["মুজাফফরাবাদ", "মুজাফ্ফরাবাদ"],  # Muzaffarābād
        "1175892": ["ঝাং"],  # Jhang Sadr
        "1165221": ["শেখুপুরা"],  # Shekhupura
        "1164408": ["সুক্কুর", "শুক্কুর"],  # Sukkur
        "1166548": ["সাহিওয়াল"],  # Sahiwal
        "1168718": ["ওকারা"],  # Okara
        "1167460": ["রহিম ইয়ার খান"],  # Rahim Yar Khan
        "1174625": ["কাসুর", "কসুর"],  # Kasur
        "1180289": ["ডেরা গাজি খান", "ডেরা গাজী খান"],  # Dera Ghazi Khan
        "1172128": ["লারকানা"],  # Larkana
        "1169116": ["নবাবশাহ", "নওয়াবশাহ"],  # Nawabshah
        "1170395": ["মিঙ্গোরা"],  # Mingora
        "1181096": ["চিনিওট"],  # Chiniot
        "1170880": ["মর্দান", "মারদান"],  # Mardan
        "1185056": ["অ্যাবোটাবাদ", "অ্যাবটাবাদ", "এবোটাবাদ"],  # Abbottabad
        "1170295": ["মিরপুর খাস", "মিরপুরখাস"],  # Mirpur Khas
        "1164709": ["স্কার্দু"],  # Skardu
        "1169605": ["মুজাফফরগড়"],  # Muzaffargarh
        "1176515": ["জ্যাকোবাবাদ", "জেকোবাবাদ"],  # Jacobabad
        "1173664": ["খুজদার"],  # Khuzdar
        "1178338": ["গিলগিত"],  # Gilgit
        "1175864": ["ঝিলাম"],  # Jhelum
        "1173491": ["কোহাট"],  # Kohat
        "1181611": ["চামান"],  # Chaman
        "1164216": ["সোয়াবি"],  # Swabi
        "1177446": ["গোয়াদর", "গোয়াদার"],  # Gwadar
        "1169027": ["New Mirpur City (মিরপুর)"],  # New Mirpur City
        "1184370": ["আরিফওয়ালা"],  # Arifwala
        "1183105": ["বাতাগাম"],  # Battagram
        "1283240": ["কাঠমাণ্ডু", "কাঠমুন্ডু"],  # Kathmandu
        "1282898": ["পোখারা"],  # Pokhara
        "1283581": ["বীরগঞ্জ"],  # Birgañj
        "1283582": ["বিরাটনগর"],  # Biratnagar
        "1282931": ["Pātan (ললিতপুর)"],  # Pātan
        "1298824": ["রেঙ্গুন", "ইয়াঙ্গুন"],  # Yangon
        "6611854": ["নেপিডো", "নেপিদো"],  # Nay Pyi Taw
        "1295765": ["আকিয়াব", "সিত্তে", "সিতওয়ে"],  # Sittwe
        "1311874": ["মান্ডালে"],  # Mandalay
        "1308465": ["মল্লমাইন (মৌলমেইন)"],  # Mawlamyine
        "1300466": ["পেগু"],  # Bago
        "1327854": ["বুথিডং"],  # Buthidaung Town
        "1238992": ["শ্রী জয়বর্ধনপুর কোট্টে"],  # Sri Jayewardenepura Kotte
        "1226260": ["ত্রিঙ্কোমালি", "ত্রিনকোমালি"],  # Trincomalee
        "1242110": ["কালমুনাই"],  # Kalmunai
        "1250161": ["বাট্টিকালোয়া"],  # Batticaloa
        "1248749": ["ডাম্বুলা"],  # Dambulla
        "1251081": ["অনুরাধাপুরা"],  # Anuradhapura
        "1252416": ["থিম্পু"],  # Thimphu
        # Europe.
        "264371": ["এথেন্স", "অ্যাথেন্স"],  # Athens
        "734077": ["থেসালোনিকি"],  # Thessaloníki
        "2761369": ["ভিয়েনা"],  # Vienna
        "2778067": ["গ্রাৎস"],  # Graz
        "2772400": ["লিনৎস"],  # Linz
        "2766824": ["জালৎসবুর্গ", "সালজবুর্গ", "জালৎস্‌বুর্গ"],  # Salzburg
        "2775220": ["ইনসব্রুক"],  # Innsbruck
        "756135": ["ওয়ারশো", "ওয়ারস"],  # Warsaw
        "3094802": ["ক্রাকুফ"],  # Kraków
        "792680": ["বেলগ্রেড"],  # Belgrade
        "787657": ["নিশ"],  # Niš
        "3194360": ["নোভি সাদ"],  # Novi Sad
        "787595": ["নোভি পাজার"],  # Novi Pazar
        "683506": ["বুখারেস্ট"],  # Bucharest
        "625144": ["মিনস্ক", "মিন্‌স্ক"],  # Minsk
        "786714": ["প্রিস্টিনা"],  # Pristina
        "785238": ["সুভা রেকা"],  # Suva Reka
        "790701": ["গ্লোগোভাক"],  # Glogovac
        "784372": ["ভিতিনা"],  # Vitina
        "789996": ["ইস্টক"],  # Istok
        "791122": ["ড্রাগাস"],  # Dragash
        "787456": ["ওরাহোভাক"],  # Orahovac
        "785842": ["স্কোপিয়ে", "স্কোপজে", "স্কপিয়ে"],  # Skopje
        "785082": ["তেতোভো"],  # Tetovo
        "6691831": ["ভ্যাটিকান সিটি"],  # Vatican City
        "2993458": ["মোনাকো"],  # Monaco
        "2655603": ["বার্মিংহাম"],  # Birmingham
        "2654993": ["ব্র্যাডফোর্ড", "ব্রাডফোর্ড"],  # Bradford
        "2644688": ["লিডস"],  # Leeds
        "2644668": ["লেস্টার", "লিস্টার"],  # Leicester
        "2643339": ["লুটন"],  # Luton
        "2638077": ["শেফিল্ড"],  # Sheffield
        "2654675": ["ব্রিস্টল"],  # Bristol
        "2641170": ["নটিংহ্যাম", "নটিংহাম"],  # Nottingham
        "2641022": ["ওল্ডহাম", "ওল্ডহ্যাম"],  # Oldham
        "2644210": ["লিভারপুল"],  # Liverpool
        "2652221": ["কভেন্ট্রি", "কোভেন্ট্রি"],  # Coventry
        "2643123": ["ম্যানচেষ্টার"],  # Manchester
        "2650225": ["এডিনবার্গ"],  # Edinburgh
        "2639577": ["রেডিং"],  # Reading
        "2645425": ["হাল", "কিংস্টন আপন হাল"],  # Kingston upon Hull
        "2639912": ["প্রেস্টন"],  # Preston
        "2636432": ["সোয়ানসি"],  # Swansea
        "2641673": ["নিউক্যাসেল", "নিউক্যাসল আপন টাইন", "নিউকাসল আপন টাইন"],  # Newcastle upon Tyne
        "2637487": ["সাউদাম্পটন", "সাউথ্যাম্পটন"],  # Southampton
        "2633691": ["উলভারহ্যাম্পটন"],  # Wolverhampton
        "2640194": ["প্লাইমাউথ", "প্লিমাউথ"],  # Plymouth
        "2636841": ["স্টোক অন ট্রেন্ট"],  # Stoke-on-Trent
        "2641430": ["নর্দাম্পটন", "নর্থাম্পটন"],  # Northampton
        "2639996": ["পোর্টসমাউথ"],  # Portsmouth
        "2657832": ["অ্যাবারডিন", "এবারডিন"],  # Aberdeen
        "2651817": ["ক্রয়ডন"],  # Croydon
        "2634853": ["ওয়ালসাল", "ওয়ালসল"],  # Walsall
        "2636531": ["সান্ডারল্যান্ড"],  # Sunderland
        "2646277": ["ইলফোর্ড"],  # Ilford
        "2637627": ["স্লাউ"],  # Slough
        "2640354": ["পিটারবরো", "পিটারবারো"],  # Peterborough
        "2641598": ["নিউপোর্ট"],  # Newport
        "2654264": ["Burnley (বার্নলি)", "Burnley (বার্নলে)"],  # Burnley
        "2646458": ["হাডারসফিল্ড"],  # Huddersfield
        "2650752": ["ডান্ডি"],  # Dundee
        "2655524": ["ব্ল্যাকবার্ন"],  # Blackburn
        "2653941": ["ক্যামব্রিজ (কেমব্রিজ)"],  # Cambridge
        "2642607": ["মিডলসব্রো"],  # Middlesbrough
        "2655237": ["Bolton (বোল্টন)"],  # Bolton
        "2634677": ["ওয়াটফোর্ড"],  # Watford
        "2656046": ["বেডফোর্ড"],  # Bedford
        "2639272": ["রচডেল"],  # Rochdale
        "2647632": ["হ্যালিফ্যাক্স"],  # Halifax
        "2637490": ["সাউথহল"],  # Southall
        "2651286": ["ডিউসবুরি"],  # Dewsbury
        "2654789": ["ব্রেন্ট"],  # Brent
        "2655613": ["বিরকেনহেড"],  # Birkenhead
        "2646003": ["ইজলিংটন"],  # Islington
        "2637433": ["সাউথএন্ড-অন-সী"],  # Southend-on-Sea
        "2886242": ["কোলন", "কোলোন"],  # Köln
        "2935517": ["ডর্টমুন্ড"],  # Dortmund
        "2911298": ["হামবুর্গ", "হ্যামবার্গ"],  # Hamburg
        "2867714": ["মিউনিক"],  # Munich
        "2925533": ["ফ্রাঙ্কফুর্ট", "ফ্রাংকফুর্ট"],  # Frankfurt am Main
        "2934246": ["ডুসেলডর্ফ"],  # Düsseldorf
        "2825297": ["ষ্টুটগার্ট"],  # Stuttgart
        "2861650": ["নুরেমবার্গ"],  # Nuremberg
        "2910831": ["হ্যানোভার"],  # Hannover
        "2879139": ["লাইপজিগ"],  # Leipzig
        "2805753": ["উপার্টাল"],  # Wuppertal
        "2873891": ["মানহাইম"],  # Mannheim
        "2954172": ["আউগসবুর্গ", "অগসবার্গ"],  # Augsburg
        "2892794": ["কার্লসরুহে"],  # Karlsruhe
        "3247449": ["আখেন"],  # Aachen
        "2874225": ["মাইনৎস", "মেইঞ্জ"],  # Mainz
        "2907911": ["হাইডেলবার্গ"],  # Heidelberg
        "2921466": ["গেলসেনকির্খেন"],  # Gelsenkirchen
        "2995469": ["মার্সেই", "মার্সেইল"],  # Marseille
        "2996944": ["লিওঁ", "লিয়োঁ", "লিয়ন"],  # Lyon
        "2972315": ["তুলুজ"],  # Toulouse
        "2998324": ["লিল"],  # Lille
        "2973783": ["স্ট্রাসবুর্গ", "স্ত্রাসবুর", "স্ত্রাসবুর্গ"],  # Strasbourg
        "3031582": ["বর্দো", "Bordeaux (বোর্দো)"],  # Bordeaux
        "2990969": ["নঁত"],  # Nantes
        "2992166": ["মোঁপেলিয়ে"],  # Montpellier
        "2983990": ["রেন"],  # Rennes
        "2984114": ["রাঁস"],  # Reims
        "2980291": ["সাঁতেতিয়েন"],  # Saint-Étienne
        "2991214": ["ম্যুলুজ"],  # Mulhouse
        "2992090": ["মোঁত্রই"],  # Montreuil
        "3037044": ["আরজঁতই"],  # Argenteuil
        "2982681": ["রুবে"],  # Roubaix
        "3022530": ["ক্রেতেই"],  # Créteil
        "2747891": ["রটারডাম", "রটার্ডাম", "রতারদাম"],  # Rotterdam
        "2747373": ["দ্য হেগ", "হেগ"],  # The Hague
        "2756253": ["আইন্ডহোভেন"],  # Eindhoven
        "2523920": ["পালেরমো", "পালের্মো"],  # Palermo
        "3164603": ["ভেনিস"],  # Venice
        "3181928": ["Bologna (বোলোনিয়া)"],  # Bologna
        "3176219": ["জেনোয়া", "জেনোভা"],  # Genoa
        "3181554": ["ব্রেসিয়া", "ব্রেশিয়া"],  # Brescia
        "3173435": ["মিলানো"],  # Milan
        "3172394": ["নাপোলি"],  # Naples
        "3165524": ["তোরিনো"],  # Turin
        "2525068": ["কাতানিয়া"],  # Catania
        "3164527": ["ভেরোনা"],  # Verona
        "3171728": ["পাদুয়া"],  # Padua
        "3164419": ["ভিসেনজা"],  # Vicenza
        "2509954": ["ভ্যালেন্সিয়া", "বালেনসিয়া", "ভালেনসিয়া"],  # Valencia
        "2510911": ["সেভিয়া", "সেভিল"],  # Sevilla
        "2514256": ["মালাগা"],  # Málaga
        "2512989": ["পালমা"],  # Palma
        "2519240": ["কর্ডোবা", "কর্দোবা", "কুরতুবা", "কর্ডোভা"],  # Córdoba
        "2517117": ["গ্রানাদা"],  # Granada
        "698740": ["ওদেসা", "ওডেসা"],  # Odesa
        "706483": ["খারকিভ", "খারকভ"],  # Kharkiv
        "702550": ["লভিভ", "লিভিভ"],  # Lviv
        "703448": ["কিভ"],  # Kyiv
        "709930": ["নিপ্রো"],  # Dnipro
        "709717": ["দোনেৎস্ক"],  # Donetsk
        "687700": ["জাপোরিঝিয়া"],  # Zaporizhzhya
        "694423": ["সেভাস্তোপোল"],  # Sevastopol
        "693805": ["সিমফেরোপোল"],  # Simferopol
        "701822": ["মারিউপোল"],  # Mariupol
        "706448": ["খেরসন"],  # Kherson
        "1496747": ["নোভোসিবির্স্ক"],  # Novosibirsk
        "1486209": ["ইয়েকাতেরিনবুর্গ"],  # Yekaterinburg
        "520555": ["নিঝনি নোভগোরোদ"],  # Nizhniy Novgorod
        "479561": ["উফা"],  # Ufa
        "472757": ["ভলগোগ্রাদ"],  # Volgograd
        "2013348": ["ভ্লাদিভোস্তক", "ভ্লাদিভস্তক"],  # Vladivostok
        "554234": ["কালিনিনগ্রাদ"],  # Kaliningrad
        "491422": ["সোচি"],  # Sochi
        "558418": ["গ্রজনি"],  # Grozny
        "472045": ["ভোরোনেজ", "ভারোনিশ"],  # Voronezh
        "482283": ["তোগলিয়াত্তি"],  # Tolyatti
        "468902": ["ইয়ারোস্লাভল"],  # Yaroslavl
        "2618425": ["কোপেনহেগেন"],  # Copenhagen
        "2624652": ["আরহুস", "অরহুস", "আরহাস"],  # Århus
        "2615876": ["ওডেন্স", "ওডেনসে", "ওদেন্সা"],  # Odense
        "2624886": ["অ্যালবোর্গ"],  # Aalborg
        "727011": ["সোফিয়া"],  # Sofia
        "728193": ["প্লভদিভ"],  # Plovdiv
        "2800866": ["ব্রাসেল্‌স"],  # Brussels
        "2803138": ["অ্যান্টওয়ার্প", "এন্টওয়ার্প"],  # Antwerp
        "2792413": ["লিয়েজ"],  # Liège
        "3186886": ["জাগ্রেব"],  # Zagreb
        "618426": ["কিশিনাউ", "চিসিনাউ", "কিশিনেভ"],  # Chisinau
        "2711537": ["গোটেনবার্গ"],  # Gothenburg
        "2692969": ["মালমো"],  # Malmö
        "2694762": ["লিনকোপিং"],  # Linköping
        "2686657": ["ওরেব্রু"],  # Örebro
        "2706767": ["হেলসিংবার্গ"],  # Helsingborg
        "2676176": ["সোদেরতালিয়া"],  # Södertälje
        "593116": ["ভিলনিয়াস"],  # Vilnius
        "2657896": ["জুরিক"],  # Zürich
        "2661604": ["বাসেল"],  # Basel
        "2659994": ["লোজান"],  # Lausanne
        "2661552": ["বের্ন (বার্ন)"],  # Bern
        "588409": ["তালিন"],  # Tallinn
        "3196359": ["লুবলিয়ানা"],  # Ljubljana
        "2735943": ["পোর্টো"],  # Porto
        "3193044": ["পোদগোরিচা", "পোডগোরিকা", "পডগোরিকা"],  # Podgorica
        "2965140": ["কর্ক"],  # Cork
        "2962943": ["লিমেরিক"],  # Limerick
        "2964180": ["গলওয়ে", "গ্যালওয়ে", "গালওয়ে"],  # Galway
        "6697759": ["দক্ষিণ ডাবলিন"],  # South Dublin
        "3204541": ["বানজা লুকা"],  # Banja Luka
        "3133880": ["ট্রন্ডহাইম", "ট্রন্ডহেইম"],  # Trondheim
        "3185728": ["দুরেস"],  # Durrës
        "3183719": ["ভ্লোরা"],  # Vlorë
        "2960316": ["লুক্সেমবার্গ"],  # Luxembourg
        "3041563": ["আন্দরা লা ভেলিয়া", "আন্দরা লা ভেয়য়া"],  # Andorra la Vella
        "2562305": ["ভালেত্তা"],  # Valletta
        "3042030": ["ফাডুৎস"],  # Vaduz
        "3168070": ["সান মারিনো"],  # San Marino
        "632453": ["ভানতা"],  # Vantaa
        # East and south-east Asia.
        "1856057": ["নাগোয়া", "নাগোইয়া"],  # Nagoya
        "1848354": ["ইয়োকোহামা"],  # Yokohama
        "2128295": ["সাপ্পোরো"],  # Sapporo
        "1863967": ["ফুকুওকা"],  # Fukuoka
        "1859642": ["কাওয়াসাকি"],  # Kawasaki
        "1859171": ["কোবে"],  # Kobe
        "1862415": ["হিরোশিমা"],  # Hiroshima
        "2111149": ["সেন্দাই"],  # Sendai
        "1856177": ["নাগাসাকি"],  # Nagasaki
        "1857910": ["কিয়োতো"],  # Kyoto
        "1821274": ["মাকাও", "ম্যাকাও"],  # Macau
        "2028462": ["উলানবাটর", "উলান বাটর", "উলানবাটোর", "উলান বাটোর"],  # Ulan Bator
        "1735158": ["পেটালিং জায়া"],  # Petaling Jaya
        "8504423": ["সুবাং জায়া"],  # Subang Jaya
        "1734759": ["মালাক্কা", "মেলাকা"],  # Malacca
        "1735498": ["সাঙ্গাই পেটানি"],  # Sungai Petani
        "1732722": ["পাসির গুডাং"],  # Pasir Gudang
        "1734052": ["সান্দাকান"],  # Sandakan
        "10941913": ["কাজাং"],  # Kajang
        "1735106": ["পেনাং"],  # George Town
        "6697380": ["পুত্রজায়া"],  # Putrajaya
        "1749822": ["পুচং"],  # Puchong
        "1734199": ["তাওয়াউ", "তাবাউ"],  # Tawau
        "1732811": ["ক্লুয়াং"],  # Kluang
        "1732869": ["মুয়ার"],  # Muar
        "1738050": ["মিরি"],  # Miri
        "1735166": ["বাতু কেভস"],  # Batu Caves
        "1735459": ["তেলুক ইন্তান"],  # Teluk Intan
        "1732687": ["বাটু পাহাত"],  # Batu Pahat
        "1796236": ["শাংহাই"],  # Shanghai
        "1814906": ["ছোংছিং"],  # Chongqing
        "1816670": ["পেইচিং", "পিকিং"],  # Beijing
        "1809858": ["গুয়াংজু", "গুয়াংঝু"],  # Guangzhou
        "1795565": ["শেনঝেন", "শেনজেন"],  # Shenzhen
        "1790630": ["শিয়ান", "সিয়ান"],  # Xi’an
        "1808926": ["হাংচৌ", "হাংজু"],  # Hangzhou
        "1797929": ["কিংদাও"],  # Qingdao
        "1529102": ["উরুমচি"],  # Ürümqi
        "1280849": ["কাশগড়"],  # Kashgar
        "1566083": ["হো চি মিন সিটি", "সাইগন"],  # Ho Chi Minh City
        "1835848": ["সিওল"],  # Seoul
        "1838524": ["পুসান"],  # Busan
        "1843564": ["ইনচন", "ইনচেওন", "ইন্‌ছন"],  # Incheon
        "1835329": ["দেগু"],  # Daegu
        "1835553": ["সুওন"],  # Suwon
        "1846918": ["আনসান"],  # Ansan-si
        "1668341": ["তাইপে", "তাইপেই"],  # Taipei
        "1673820": ["কাওশিউং"],  # Kaohsiung
        "1609350": ["ব্যাঙ্কক"],  # Bangkok
        "1610780": ["হাত ইয়াই"],  # Hat Yai
        "1614295": ["পাতায়া"],  # Pattaya
        "1607978": ["পাত্তানি"],  # Pattani
        "1871859": ["পিয়ংইয়ং"],  # Pyongyang
        "1692192": ["কেসোন সিটি"],  # Quezon City
        "1679432": ["জাম্বোয়াঙ্গা"],  # Zamboanga
        "1649378": ["বেকাসি"],  # Bekasi
        "1650357": ["বান্দুং"],  # Bandung
        "1622786": ["মাকাসসার"],  # Makassar
        "6295587": ["বাতাম"],  # Batam
        "1631761": ["পেকানবারু"],  # Pekanbaru
        "1648473": ["বোগোর"],  # Bogor
        "1633419": ["পাদাং"],  # Padang
        "1636722": ["মালাং"],  # Malang
        "1629001": ["সামারিন্দা"],  # Samarinda
        "1650527": ["বালিকপাপান"],  # Balikpapan
        "1630789": ["পন্টিয়ানাক"],  # Pontianak
        "1645528": ["দেনপাসার", "ডেনপাসার"],  # Denpasar
        "1625812": ["সুরাকার্তা"],  # Surakarta
        "1635882": ["মাতারাম"],  # Mataram
        "1621177": ["যোগকার্তা", "ইয়োগিয়াকার্তা"],  # Yogyakarta
        "1645524": ["ডেপক"],  # Depok
        "1625084": ["টাঙ্গেরাং"],  # Tangerang
        "8581443": ["তাঙ্গেরাং সেলাটাং"],  # South Tangerang
        "1624917": ["বান্দারলাম্পুং"],  # Bandar Lampung
        "1627549": ["সেরাং"],  # Serang
        "1821306": ["নমপেন", "নম পেন"],  # Phnom Penh
        "1884367": ["বুকিত পাঞ্জাং"],  # Bukit Panjang New Town
        "1880271": ["সেরাঙ্গুন"],  # Serangoon
        # America, Australia and the Pacific.
        "4140963": ["ওয়াশিংটন ডিসি"],  # Washington
        "5133273": ["কুইন্স", "কুইনস", "কুইন্‌স"],  # Queens
        "5125771": ["ম্যানহাটন", "ম্যানহাটান"],  # Manhattan
        "5110266": ["ব্রঙ্কস", "দ্য ব্রংক্স"],  # The Bronx
        "5102466": ["প্যাটারসন"],  # Paterson
        "5110629": ["বাফেলো", "বাফালো"],  # Buffalo
        "5128581": ["নিউ ইয়র্ক শহর"],  # New York City
        "5368361": ["লস এঞ্জেলেস", "লস অ্যাঞ্জেলস", "লস এঞ্জেলস"],  # Los Angeles
        "4699066": ["হাউস্টন"],  # Houston
        "4726206": ["সান আন্তোনিও"],  # San Antonio
        "5391811": ["স্যান ডিয়েগো", "সান ডিয়েগো"],  # San Diego
        "5392171": ["সান হোসে"],  # San Jose
        "5391959": ["সান ফ্রান্সিসকো", "সানফ্রান্সিসকো", "স্যান ফ্রান্সিসকো"],  # San Francisco
        "5809844": ["সিয়াটেল"],  # Seattle
        "4930956": ["বস্টন (বোস্টন)"],  # Boston
        "5746545": ["পোর্টল্যান্ড"],  # Portland
        "5454711": ["আলবুকার্কি", "অ্যালবাকের্কি"],  # Albuquerque
        "5318313": ["টুসন"],  # Tucson
        "5389489": ["স্যাক্রামেন্টো"],  # Sacramento
        "4164138": ["মিয়ামি"],  # Miami
        "4487042": ["র‍্যালি"],  # Raleigh
        "4393217": ["ক্যানসাস সিটি"],  # Kansas City
        "5139568": ["স্ট্যাটেন আইল্যান্ড"],  # Staten Island
        "4174757": ["টাম্পা", "ট্যাম্পা"],  # Tampa
        "4553433": ["টালসা"],  # Tulsa
        "4281730": ["উইচিটা"],  # Wichita
        "5150529": ["ক্লিভল্যান্ড"],  # Cleveland
        "4335045": ["নিউ অর্লিন্স"],  # New Orleans
        "4167147": ["অরল্যান্ডো"],  # Orlando
        "4508722": ["সিনসিনাটি"],  # Cincinnati
        "5399020": ["স্টকটন"],  # Stockton
        "5206379": ["পিটসবার্গ", "পিট্‌সবার্গ", "পিট্সবার্গ"],  # Pittsburgh
        "5879400": ["অ্যাঙ্কোরেজ"],  # Anchorage
        "4719457": ["প্লানো"],  # Plano
        "5101798": ["নিউয়ার্ক"],  # Newark
        "4407066": ["St. Louis (সেন্ট লুইস)"],  # St. Louis
        "5174035": ["টলেডো", "টালিডো"],  # Toledo
        "5099836": ["জার্সি সিটি"],  # Jersey City
        "4273837": ["Kansas City (ক্যানসাস সিটি)"],  # Kansas City
        "4990510": ["ডিয়ারবর্ন"],  # Dearborn
        "4995197": ["হ্যামট্রামিক", "হ্যামট্রাম্যাক"],  # Hamtramck
        "5325738": ["বেকার্সফিল্ড"],  # Bakersfield
        "5323810": ["অ্যানাহাইম"],  # Anaheim
        "4297983": ["লেক্সিংটন"],  # Lexington
        "5387877": ["রিভারসাইড"],  # Riverside
        "4683416": ["কর্পাস ক্রিস্টি"],  # Corpus Christi
        "5392900": ["Santa Ana (সান্তা আনা)"],  # Santa Ana
        "5505411": ["হেন্ডারসন"],  # Henderson
        "5336899": ["চুলা ভিস্তা"],  # Chula Vista
        "4469146": ["গ্রিনসবোরো"],  # Greensboro
        "6077243": ["মন্ট্রিয়ল", "মন্ট্রিঅল", "মন্ট্রিল", "মন্ট্রিয়াল"],  # Montréal
        "5913490": ["ক্যালগারি", "ক্যালগেরি"],  # Calgary
        "6167865": ["টরোন্টো"],  # Toronto
        "6075357": ["মিসিসাগা"],  # Mississauga
        "6173331": ["ভ্যাঙ্কুভার", "ভ্যাংকুভার"],  # Vancouver
        "5907364": ["ব্র্যাম্পটন"],  # Brampton
        "5969782": ["হ্যামিল্টন"],  # Hamilton
        "6159905": ["Surrey (সারে)"],  # Surrey
        "6325494": ["কুইবেক সিটি", "কুইবেক", "কেবেক সিটি"],  # Québec
        "6050610": ["লাভাল"],  # Laval
        "6058560": ["লন্ডন"],  # London
        "6066513": ["মার্কহাম"],  # Markham
        "6141256": ["সাসকাটুন", "স্যাসকাটুন"],  # Saskatoon
        "5959974": ["গাতিনো"],  # Gatineau
        "3652462": ["কিটো", "কিতো", "কুইটো"],  # Quito
        "3657509": ["গুয়াইয়াকিল"],  # Guayaquil
        "3489854": ["কিংস্টন"],  # Kingston
        "3448439": ["সাও পাওলো"],  # São Paulo
        "3451190": ["রিও ডি জেনেইরো", "রিও ডি জেনিরো", "রিও ডি জেনেরিও", "রিউ দি জানেইরু"],  # Rio de Janeiro
        "3450554": ["সালভাদর"],  # Salvador
        "3688689": ["বোগোটা"],  # Bogotá
        "3674962": ["মেদেলিন"],  # Medellín
        "3871336": ["সান্তিয়াগো"],  # Santiago
        "3435910": ["বুয়েনস আইরেস"],  # Buenos Aires
        "3860259": ["কর্ডোবা (কর্দোবা)"],  # Córdoba
        "3492908": ["সান্তো দোমিঙ্গো", "সান্টো ডোমিঙ্গো"],  # Santo Domingo
        "3981609": ["তিহুয়ানা"],  # Tijuana
        "4005539": ["গুয়াদালাহারা"],  # Guadalajara
        "3439389": ["আসুনসিওন"],  # Asunción
        "2078025": ["এডিলেড", "অ্যাডেলেইড"],  # Adelaide
        "2165087": ["গোল্ড কোস্ট"],  # Gold Coast
        "2155472": ["নিউক্যাসল (নিউক্যাসেল)"],  # Newcastle
        "2165798": ["জিলং"],  # Geelong
        "2171507": ["ওলংগং", "উলনগং"],  # Wollongong
        "3441575": ["মোন্তেভিদেও", "মন্টেভিডিও", "মন্টিভিডিও"],  # Montevideo
        "3598132": ["গুয়াতেমালা নগরী", "গুয়াতেমালা সিটি"],  # Guatemala City
        "3617763": ["মানাগুয়া"],  # Managua
        "3583361": ["সান সালভাদোর"],  # San Salvador
        "4568127": ["সান হুয়ান"],  # San Juan
        "3703443": ["পানামা সিটি"],  # Panama City
        "3621849": ["স্যান হোসে (সান হোসে)"],  # San José
        "2088122": ["পোর্ট মোর্সবি"],  # Port Moresby
        "3378644": ["জর্জটাউন"],  # Georgetown
        "3903987": ["সুক্রে"],  # Sucre
        "3383330": ["পারামারিবো"],  # Paramaribo
        "2190324": ["হ্যামিলটন (হ্যামিল্টন)"],  # Hamilton
        "3374036": ["ব্রিজটাউন"],  # Bridgetown
        "2139521": ["নুমেয়া"],  # Nouméa
        "3382160": ["কাইয়েন"],  # Cayenne
        "2108502": ["হোনিয়ারা"],  # Honiara
        "3576022": ["সেন্ট জনস", "সেন্ট জন্স", "সেন্ট জন্‌স"],  # Saint John’s
        "3573890": ["পোর্ট অফ স্পেন"],  # Port of Spain
        "4035413": ["আপিয়া"],  # Apia
        "2110257": ["তারাওয়া"],  # Tarawa
        "2135171": ["Port-Vila (পোর্ট ভিলা)"],  # Port-Vila
        "4033936": ["পাপেতে", "পাপেএতে"],  # Papeete
        "2113779": ["মাজুরো"],  # Majuro
        "3577887": ["কিংসটাউন"],  # Kingstown
        "4032402": ["Nuku‘alofa (নুকু'আলোফা)"],  # Nuku‘alofa
        "3576812": ["কাসট্রিজ", "কাস্তেরিস"],  # Castries
        "3575635": ["রোসেউ"],  # Roseau
        "3582672": ["বেলমোপান"],  # Belmopan
        "3575551": ["বাসেতেরে"],  # Basseterre
        "3579925": ["সেন্ট জর্জেস"],  # Saint George's
        "2081986": ["পালিকির"],  # Palikir
        "2110394": ["ফুনাফুতি", "ফুনাফুটি"],  # Funafuti
        "7626461": ["ইয়ারেন"],  # Yaren
        "8063361": ["এনগেরুলমুদ"],  # Ngerulmud
        "3718426": ["পর্তোপ্রাঁস"],  # Port-au-Prince
    },
    "fa": {
        # Iran.
        "124665": ["مشهد مقدس"],  # Mashhad
        "120292": ["شهر قدس"],  # Qods
        "6657205": ["فردیس"],  # Fardīs
        "122285": ["نیشاپور"],  # Neyshābūr
        "117574": ["سنه"],  # Sanandaj
        "139817": ["بوشهر (بندر بوشهر)"],  # Bushehr
        # Afghanistan.
        "1147540": ["بغلان"],  # Baghlān
        "1137168": ["خان‌آباد"],  # Khanabad
        "1121381": ["یکاولنگ"],  # Bāzār-e Yakāwlang
        "1127110": ["سرپل", "سر پل"],  # Sar-e Pul
        "1142330": ["استالف"],  # Istālif
        "1147489": ["Bahārak (بهارک)"],  # Bahārak
        "1135689": ["قندوز (کندز)", "قندوز (کندوز)"],  # Kunduz
        "1138336": ["کندهار"],  # Kandahār
        "1127768": ["سمنگان"],  # Aībak
        "1137079": ["خان نشین"],  # Khān Neshīn
        "1136863": ["خاش"],  # Khāsh
        "1139085": ["جرم"],  # Jurm
        "1137807": ["کرخ"],  # Karukh
        "1125896": ["شهرک"],  # Shahrak
        # Arabia and the Gulf.
        "104515": ["مکه مکرمه"],  # Makkah
        "109223": ["مدینه منوره"],  # Madinah
        "109571": ["هفوف", "الهفوف", "احساء"],  # Al Hufūf
        "106297": ["حفر الباطن"],  # Hafar Al-Batin
        "109435": ["جبیل", "الجبیل"],  # Al Jubayl
        "100425": ["ینبع"],  # Yanbu
        "101732": ["عنیزه"],  # Unaizah
        "102651": ["صبیا"],  # Şabyā
        "109323": ["الخبر"],  # Khobar
        "105299": ["جازان"],  # Jizan
        "108927": ["قطیف"],  # Al Qaţīf
        "108648": ["Qurayyat (القریات)"],  # Qurayyat
        "101760": ["سلطانه"],  # Sulţānah
        "291074": ["رأس‌الخیمه", "رأس الخیمه"],  # Ras Al Khaimah
        "292878": ["فجیره"],  # Fujairah
        "11524601": ["جبل علی"],  # Jebel Ali
        "292223": ["دوبی"],  # Dubai
        "12042053": ["مصفح"],  # Musaffah
        "290594": ["ام القیوین"],  # Umm Al Quwain City
        "8201275": ["هور العنز"],  # Hawr al ‘Anz
        "8541937": ["دبی فستیوال سیتی"],  # Dubai Festival City
        "13118421": ["المطینه"],  # Al Muteena
        "13118433": ["القصیص"],  # Al Qusais 1
        "6691113": ["نخل جمیره"],  # The Palm Jumeirah
        "285787": ["شهر کویت", "کویت سیتی"],  # Kuwait City
        "285704": ["السالمیه (سالمیه)"],  # As Sālimīyah
        "285815": ["فروانیه"],  # Al Farwānīyah
        "285811": ["الفحیحیل"],  # Al Faḩāḩīl
        "285799": ["جهراء", "جهرا"],  # Al Jahrā’
        "285728": ["الرقه"],  # Ar Riqqah
        "13512674": ["لوسیل"],  # Lusail
        "289888": ["ریان"],  # Ar Rayyān
        "289915": ["وکره"],  # Al Wakrah
        "289847": ["الضعاین"],  # Az̧ Z̧a‘āyin
        "385038": ["رفاع"],  # Ar Rifā‘
        "290104": ["ستره"],  # Sitrah
        "288955": ["سویق"],  # As Suwayq
        "288899": ["بهلا"],  # Bahlā’
        "79836": ["بیضا"],  # Al Bayda
        # Iraq, Syria, Jordan, Lebanon and Palestine.
        "281184": ["بیت‌المقدس", "اورشلیم (قدس شریف)"],  # Jerusalem
        "293768": ["Ramla (رمله)"],  # Ramla
        "98860": ["نجف اشرف"],  # Najaf
        "94824": ["کربلای معلی"],  # Karbala
        "95005": ["Kelar (کلار)"],  # Kelar
        "95446": ["هولیر"],  # Erbil
        "99100": ["محمودیه"],  # Al Maḩmūdīyah
        "92615": ["قلعه‌دیزه"],  # Qeładizê
        "99344": ["طویریج"],  # Al Hindīyah
        "98459": ["الصویره"],  # Aş Şuwayrah
        "169389": ["ادلب"],  # Idlib
        "170017": ["حماه"],  # Ḩamāh
        "166716": ["یرموک"],  # al-Yarmūk
        "174448": ["البوکمال"],  # Ālbū Kamāl
        "172256": ["کوبانی"],  # ‘Ayn al ‘Arab
        "273140": ["جونیه"],  # Jounieh
        "273675": ["عرسال"],  # Aarsâl
        "280155": ["الغازیه"],  # Ghazieh
        "267305": ["شمسطار"],  # Chmistâr
        "7838895": ["رصیفه"],  # Russeifa
        "250258": ["سلط"],  # As Salţ
        "13286467": ["صویلح"],  # Ṣuwayliḥ
        "250582": ["المفرق"],  # Mafraq
        "281161": ["البریج"],  # Al Burayj
        "284375": ["بتیر"],  # Battir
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
        "2500017": ["جلفه"],  # Djelfa
        "2497411": ["الوادی"],  # El Oued
        "2479215": ["سوق اهراس"],  # Souk Ahras
        "2542051": ["Mohammedia (محمدیه)"],  # Mohammedia
        "10374934": ["ایت ملول"],  # Ait Melloul
        "2552615": ["دار بوعزه"],  # Dar Bouazza
        "2462881": ["العیون"],  # Laayoune
        "148730": ["زنگبار"],  # Zanzibar
        "2335204": ["کانو"],  # Kano
        "2324774": ["پورت هارکورت"],  # Port Harcourt
        "53654": ["مگادیشو"],  # Mogadishu
        "57289": ["هارگیسا"],  # Hargeysa
        "64435": ["بربره"],  # Berbera
        "2357048": ["واگادوگو"],  # Ouagadougou
        "909137": ["لوزاکا"],  # Lusaka
        "890299": ["حراره"],  # Harare
        "2427123": ["نجامنا"],  # N'Djamena
        "2210247": ["تریپولی"],  # Tripoli
        "2219701": ["العجیلات"],  # Al Ajaylat
        "12687313": ["مسلاته"],  # Msalātah
        "2219356": ["السوانی"],  # As Sawānī
        "2377450": ["نواکشوت"],  # Nouakchott
        "2377457": ["نواذیبو"],  # Nouadhibou
        "2376898": ["روسو"],  # Rosso
        "11496397": ["Dar Naim (دارالنعیم)"],  # Dar Naim
        "11009418": ["تفرغ زینه"],  # Tevragh Zeina
        "2376189": ["تکان"],  # Tékane
        "964420": ["پورت الیزابت", "گبخا"],  # Gqeberha
        "1018725": ["بلومفونتین"],  # Bloemfontein
        "1006984": ["ایست لندن"],  # East London
        "2389853": ["بانگی"],  # Bangui
        "377039": ["پورت سودان"],  # Port Sudan
        "364103": ["ود مدنی"],  # Wad Medani
        "343137": ["آواسا"],  # Awasa
        "339219": ["دسیه"],  # Dessie
        "934985": ["امبابانه"],  # Mbabane
        "935264": ["سن-دنی"],  # Saint-Denis
        "2473164": ["سیدی حسین"],  # Sīdī Ḥusayn
        "2467243": ["ساقیه الدائر"],  # Sakiet ed Daier
        "11204413": ["المروج"],  # El Mourouj
        "2467242": ["ساقیه الزیت"],  # Sakiet ez Zit
        "7870240": ["رواد"],  # Rawad
        "2473626": ["الکرم"],  # Le Kram
        "13132712": ["التضامن"],  # Ettadhamen
        "13132711": ["دوار هیشر"],  # Douar Hicher
        # Turkey and the Caucasus.
        "314830": ["غازی عینتاب", "غازی‌عنتاب", "عینتاب"],  # Gaziantep
        "747323": ["اسن‌یورت"],  # Esenyurt
        "315202": ["اسکی‌شهیر"],  # Eskişehir
        "6955677": ["چانکایا"],  # Çankaya
        "742394": ["کوچوک چکمجه"],  # Küçükçekmece
        "320857": ["بورنووا"],  # Bornova
        "298333": ["شانلی‌اورفا", "اورفا"],  # Şanlıurfa
        "323779": ["انطاکیه"],  # Antakya
        "310859": ["مرعش"],  # Kahramanmaraş
        "747158": ["فاتح"],  # Fatih
        "308988": ["کارشیاکا"],  # Karşıyaka
        "324496": ["آکسارای"],  # Aksaray
        "739549": ["شیشلی"],  # Şişli
        "737071": ["زیتین‌بورنو"],  # Zeytinburnu
        "738648": ["ترابزون"],  # Trabzon
        "6947639": ["باشاک‌شهیر"],  # Başakşehir
        "613607": ["کوتائیسی"],  # Kutaisi
        "613074": ["مارنئولی"],  # Marneuli
        "147611": ["لریک"],  # Lerik
        "148565": ["شیروان"],  # Şirvan
        "585145": ["سرای"],  # Saray
        # Central Asia.
        "1526273": ["نورسلطان", "نور سلطان"],  # Astana
        "1526384": ["آلماتی", "آلما آتا"],  # Almaty
        "610612": ["آکتاو"],  # Aktau
        "610529": ["آتیرائو", "آتیراو"],  # Atyrau
        "608668": ["اورال"],  # Oral
        "1517945": ["ترکستان"],  # Turkistan
        "1520240": ["پاولودار"],  # Pavlodar
        "1519928": ["قوستانای"],  # Kostanay
        "1518980": ["شیمکنت"],  # Shymkent
        "609655": ["کاراگاندا"],  # Karagandy
        "1519922": ["قیزیل‌اوردا (قزل‌اوردا)"],  # Kyzylorda
        "1520172": ["پتروپاول"],  # Petropavl
        "1522203": ["کوکشتائو"],  # Kokshetau
        "1520316": ["اوسکمن"],  # Ust-Kamenogorsk
        "1518262": ["تمیرتاو"],  # Temirtau
        "1519843": ["رودنی"],  # Rudnyy
        "1524325": ["اکی‌باستوز"],  # Ekibastuz
        "1518542": ["تالدی‌قورغان"],  # Taldykorgan
        "607610": ["ژانائوزن"],  # Zhanaozen
        "1525798": ["بالقاش"],  # Balqash
        "1528121": ["قاراقول", "قره‌قول"],  # Karakol
        "1527592": ["نارین"],  # Naryn
        "1527299": ["تالاس"],  # Talas
        "1528735": ["باتکن"],  # Batken
        "1528124": ["Kara-Kul’ (قره‌کول)"],  # Kara-Kul’
        "1528249": ["جلال‌آباد"],  # Manas
        "1527199": ["توقموق", "تخماق"],  # Tokmok
        "1528182": ["قره‌بالته", "قارابالتا"],  # Kara-Balta
        "1222662": ["رزاقوف", "ایسفانا"],  # Razzakov
        "1527719": ["قزل‌قیه", "قیزیلقیا"],  # Kyzyl-Kyya
        "1528091": ["قره‌سو"],  # Kara Suu
        "1527260": ["تاش‌کومیر"],  # Tash-Kumyr
        "1528193": ["قانت"],  # Kant
        "1538648": ["توقتوغول"],  # Toktogul
        "1527689": ["ماسی"],  # Massy
        "1513131": ["Navoiy (نوایی)"],  # Navoiy
        "1514210": ["چیرچیق"],  # Chirchiq
        "1514581": ["آنگرن"],  # Angren
        "601294": ["نوکوس"],  # Nukus
        "1512979": ["کوکند"],  # Qo‘qon
        "1513064": ["آلمالیق"],  # Olmaliq
        "1513966": ["گلستان"],  # Guliston
        "1514192": ["چوست"],  # Chust
        "1216982": ["کته‌قورغان", "کته‌قرغان"],  # Kattaqo’rg’on Shahri
        "1217474": ["ده‌نو", "دنوو"],  # Denov
        "162183": ["اشک‌آباد"],  # Ashgabat
        "1219649": ["چارجو"],  # Türkmenabat
        "1218667": ["ماری (مرو)"],  # Mary
        "161616": ["بالکان‌آباد"],  # Balkanabat
        "1218456": ["سرخس"],  # Sarahs
        "1220747": ["قرغان‌تپه"],  # Bokhtar
        "1282601": ["ترسون‌زاده"],  # Tursunzoda
        "1221328": ["خارغ"],  # Khorugh
        "1221614": ["اشکاشم"],  # Ishqoshim
        "1514883": ["قیراقوم (گلستان)"],  # Qayroqqum
        "1222175": ["زرحلال"],  # Zarhalol
        "1221970": ["دلیان بالا"],  # Dalyoni Bolo
        "1220571": ["شهرستان"],  # Shahriston
        # South Asia.
        "1164909": ["سیالکوت"],  # Sialkot
        "1183880": ["بهاولپور"],  # Bahawalpur
        "1166548": ["ساهیوال"],  # Sahiwal
        "1183460": ["بنو"],  # Bannu
        "1165221": ["شیخوپوره"],  # Shekhupura
        "1167528": ["کوئته"],  # Quetta
        "1169825": ["ملتان"],  # Multan
        "1164408": ["سکهر"],  # Sukkur
        "1168718": ["Okara (اوکارا)"],  # Okara
        "1174625": ["قصور"],  # Kasur
        "1169116": ["نوابشاه"],  # Nawabshah
        "1170395": ["مینگورا"],  # Mingora
        "1177384": ["حافظ‌آباد"],  # Hafizabad
        "1181096": ["چنیوت"],  # Chiniot
        "1185056": ["ابیت‌آباد", "ابوت‌آباد"],  # Abbottabad
        "1178338": ["گیلگیت"],  # Gilgit
        "1181611": ["چمن"],  # Chaman
        "1275339": ["مومبای", "بمبیی"],  # Mumbai
        "1264527": ["چنئی", "مدرس"],  # Chennai
        "1275004": ["کلکتا"],  # Kolkata
        "1277333": ["بنگالورو"],  # Bengaluru
        "1278994": ["الله‌آباد"],  # Prayagraj
        "1269843": ["حیدرآباد دکن"],  # Hyderabad
        "1264733": ["لکهنو"],  # Lucknow
        "1260086": ["پتنه"],  # Patna
        "1279259": ["آگرا"],  # Agra
        "1263214": ["میرت"],  # Meerut
        "1278710": ["امریتسر"],  # Amritsar
        "1271476": ["گواهاتی"],  # Guwahati
        "1279017": ["علیگره"],  # Alīgarh
        "1252948": ["ورنگل"],  # Warangal
        "1273874": ["کوچی"],  # Kochi
        "1260107": ["پتیاله"],  # Patiāla
        "1279228": ["احمدنگر"],  # Ahilyanagar
        "1278946": ["الور"],  # Alwar
        "1261258": ["نظام‌آباد"],  # Nizāmābād
        "1200109": ["غازی‌پور"],  # Gazipur
        "1462674": ["هاتهزاری"],  # Hāthazāri
        "1298824": ["رانگون"],  # Yangon
        "1300466": ["باگو"],  # Bago
        "1241622": ["Kandy (کندی)"],  # Kandy
        # East and south-east Asia.
        "1715348": ["داوائو"],  # Davao
        "1717512": ["سبو"],  # Cebu City
        "1679432": ["زامبوانگا"],  # Zamboanga
        "1814906": ["چونگ کینگ"],  # Chongqing
        "1795565": ["شنزن"],  # Shenzhen
        "1529102": ["ارومچی"],  # Ürümqi
        "2036427": ["جینژو"],  # Jinzhou
        "1814870": ["ییوو"],  # Yiwu
        "1805298": ["Jinzhou (جینژو)"],  # Jinzhou
        "6295587": ["باتام"],  # Batam
        "1633419": ["پادانگ"],  # Padang
        "1636722": ["مالانگ"],  # Malang
        "1642858": ["جامبی"],  # Jambi City
        "1649150": ["بنگکولو"],  # Bengkulu
        "1640344": ["Kendari (کنداری)"],  # Kendari
        "1732752": ["جوهور باهرو", "جوهر بهرو"],  # Johor Bahru
        "1734759": ["مالاکا"],  # Malacca
        "1734705": ["کوالا ترنگانو"],  # Kuala Terengganu
        "1734199": ["تاواو"],  # Tawau
        "1735106": ["پنانگ", "پینانگ"],  # George Town
        "1151254": ["پوکت"],  # Phuket
        "1843564": ["اینچان"],  # Incheon
        # Europe and Russia.
        "703448": ["کیف"],  # Kyiv
        "706483": ["خارکیف", "خارکف"],  # Kharkiv
        "702550": ["لووف"],  # Lviv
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
        "2949186": ["بیلفلد", "بیله‌فلد"],  # Bielefeld
        "2954172": ["آگسبورگ", "آوگسبورگ", "آوکسبورک"],  # Augsburg
        "2891122": ["کیل"],  # Kiel
        "2879139": ["لایپزیش"],  # Leipzig
        "2867543": ["مونستر"],  # Münster
        "2940132": ["کمنیتس"],  # Chemnitz
        "2945024": ["براونشوایگ"],  # Braunschweig
        "2874545": ["ماگدبورگ"],  # Magdeburg
        "2884509": ["کرفلد"],  # Krefeld
        "2911522": ["هاله"],  # Halle (Saale)
        "2929670": ["ارفورت"],  # Erfurt
        "2875601": ["لوبک"],  # Lübeck
        "2844588": ["روستوک"],  # Rostock
        "2938913": ["دارمشتات"],  # Darmstadt
        "2856883": ["اوسنابروک"],  # Osnabrück
        "2857458": ["اولدنبورگ"],  # Oldenburg
        "2849483": ["رگنسبورگ"],  # Regensburg
        "2805615": ["وورتسبورگ"],  # Würzburg
        "2911285": ["واندسبک"],  # Wandsbek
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
        "3182351": ["باری"],  # Bari
        "2525068": ["کاتانیا"],  # Catania
        "3164527": ["ورونا"],  # Verona
        "3165185": ["تریسته"],  # Trieste
        "3171728": ["پادوا"],  # Padua
        "3182164": ["برگامو"],  # Bergamo
        "3171180": ["پروجا"],  # Perugia
        "3170647": ["پیزا"],  # Pisa
        "3166548": ["سیه‌نا"],  # Siena
        "2509954": ["والنسیا"],  # Valencia
        "2510911": ["سویل", "سویا", "اشبیلیه"],  # Sevilla
        "2514256": ["مالاگا"],  # Málaga
        "2517117": ["گرانادا", "غرناطه"],  # Granada
        "3104324": ["ساراگوسا"],  # Zaragoza
        "2513416": ["مورسیا"],  # Murcia
        "2521886": ["آلمریا"],  # Almería
        "6362987": ["سبته", "سئوتا"],  # Ceuta
        "2513947": ["ملیله"],  # Melilla
        "3128760": ["بارسلونا"],  # Barcelona
        "2512989": ["پالما", "پالما د مایورکا"],  # Palma
        "2519240": ["Córdoba (کوردوبا)", "قرطبه"],  # Córdoba
        "2735943": ["پورتو"],  # Porto
        "2797656": ["خنت", "گنت"],  # Gent
        "2792413": ["لیژ"],  # Liège
        "2800481": ["شارلروا"],  # Charleroi
        "2800931": ["بروژ"],  # Brugge
        "2792482": ["لوون"],  # Leuven
        "2787149": ["اسکاربیک"],  # Schaerbeek
        "2791018": ["سن-ژان-مولنبیک"],  # Molenbeek-Saint-Jean
        "2745912": ["اوترخت"],  # Utrecht
        "2747891": ["روتردام"],  # Rotterdam
        "2755251": ["گرونینگن"],  # Groningen
        "2746301": ["تیلبورگ"],  # Tilburg
        "2751773": ["لیدن (لایدن)"],  # Leiden
        "3137115": ["استاوانگر"],  # Stavanger
        "660158": ["اسپو"],  # Espoo
        "634963": ["تامپره"],  # Tampere
        "633679": ["Turku (تورکو)"],  # Turku
        "2639577": ["Reading (ردینگ)", "Reading (ریدینگ)"],  # Reading
        "2651347": ["دربی", "داربی"],  # Derby
        "2639912": ["پرستون"],  # Preston
        "2655603": ["بیرمنگهام"],  # Birmingham
        "2648579": ["گلاسکو"],  # Glasgow
        "2650225": ["ادینبورگ"],  # Edinburgh
        "2654993": ["برادفورد"],  # Bradford
        "2645425": ["کینگستن هال (کینگستون آپون هال)", "کینگستن هال (کینگستون اپان هال)"],  # Kingston upon Hull
        "2641673": ["نیوکسل"],  # Newcastle upon Tyne
        "2643339": ["لوتون"],  # Luton
        "2647425": ["هارو", "هرو"],  # Harrow
        "2641181": ["نوریچ"],  # Norwich
        "2642607": ["میدلزبرو"],  # Middlesbrough
        "2646914": ["های ویکام"],  # High Wycombe
        "2639272": ["روچدیل"],  # Rochdale
        "2637490": ["ساوتال"],  # Southall
        "2654789": ["Brent (برنت)"],  # Brent
        "2637627": ["Slough (اسلاو)"],  # Slough
        "2656046": ["Bedford (بدفورد)"],  # Bedford
        "2647632": ["هلیفکس"],  # Halifax
        "498817": ["سن پترزبورگ"],  # Saint Petersburg
        "551487": ["کازان"],  # Kazan
        "472757": ["ولگوگراد"],  # Volgograd
        "532096": ["ماخاچ‌قلعه"],  # Makhachkala
        "580497": ["آستاراخان"],  # Astrakhan
        "618426": ["کیشینف"],  # Chisinau
        "2711537": ["گوتنبورگ", "یوتبوری", "یوتبری"],  # Gothenburg
        "2706767": ["هلسینبوری"],  # Helsingborg
        "2676176": ["سودرتلیه"],  # Södertälje
        "786714": ["پریستینا"],  # Pristina
        "734077": ["تسالونیکی"],  # Thessaloníki
        "255274": ["پیرئوس"],  # Piraeus
        "721472": ["دبرتسن"],  # Debrecen
        "3185728": ["دورس"],  # Durrës
        "2980291": ["سنت اتین"],  # Saint-Étienne
        "3014728": ["گرنوبل"],  # Grenoble
        "2992090": ["Montreuil (مونتروی)"],  # Montreuil
        "727523": ["روسه"],  # Ruse
        "728378": ["Pazardzhik (پازارجیک)"],  # Pazardzhik
        "2962943": ["لیمریک"],  # Limerick
        "6697759": ["دوبلین جنوبی"],  # South Dublin
        "2960316": ["لوگزامبورگ"],  # Luxembourg
        "785082": ["تتوو"],  # Tetovo
        "785058": ["ولس"],  # Veles
        "833260": ["بوتل"],  # Butel
        "786093": ["Saraj (سرای)"],  # Saraj
        "3073371": ["کولین"],  # Kolín
        "3168070": ["سان مارینو"],  # San Marino
        "3199779": ["گراچانیتسا"],  # Gračanica
        # America and Australia.
        "4140963": ["واشینگتن", "واشنگتن", "واشنگتن دی سی", "واشینگتن دی سی"],  # Washington
        "5392171": ["سن خوزه"],  # San Jose
        "4699066": ["هوستون"],  # Houston
        "4726206": ["سن آنتونیو"],  # San Antonio
        "5391811": ["سن دیه‌گو"],  # San Diego
        "4691930": ["فورت ورث"],  # Fort Worth
        "4259418": ["ایندیاناپلیس"],  # Indianapolis
        "4544349": ["اکلاهما سیتی"],  # Oklahoma City
        "5412347": ["آرورا"],  # Aurora
        "4167147": ["اورلاندو"],  # Orlando
        "4508722": ["سینسیناتی"],  # Cincinnati
        "5206379": ["پیتسبرگ"],  # Pittsburgh
        "4883817": ["Aurora (آرورا)"],  # Aurora
        "5383465": ["پیتز برگ (پیتسبرگ)"],  # Pittsburg
        "4277241": ["پیتسبورگ (پیتسبرگ)"],  # Pittsburg
        "5139568": ["استتن آیلند"],  # Staten Island
        "4297983": ["لکسینگتون"],  # Lexington
        "5907364": ["برمپتون"],  # Brampton
        "5913490": ["کلگری"],  # Calgary
        "6159905": ["سوری"],  # Surrey
        "6325494": ["کبک سیتی"],  # Québec
        "6050610": ["لاوال"],  # Laval
        "5950268": ["اتوبیکو"],  # Etobicoke
        "6066513": ["مارکهام"],  # Markham
        "6174041": ["Victoria (ویکتوریا)"],  # Victoria
        "6141256": ["ساسکاتون"],  # Saskatoon
        "6182962": ["وینزر"],  # Windsor
        "6090785": ["ونکوور شمالی", "نورث ونکوور"],  # North Vancouver
        "6173577": ["وان"],  # Vaughan
        "5959974": ["گتینو"],  # Gatineau
        "3451190": ["ریو دو ژانیرو", "ریودوژانیرو"],  # Rio de Janeiro
        "3435910": ["بوینس آیرس", "بوینوس آیرس"],  # Buenos Aires
        "3860259": ["کوردوبا"],  # Córdoba
        "2174003": ["بریزبین"],  # Brisbane
        "2063523": ["پرت"],  # Perth
        "10630449": ["سان شاین کوست"],  # Sunshine Coast
        "2165798": ["جیلونگ", "جیلانگ"],  # Geelong
        "8310663": ["سنترال کست"],  # Central Coast
        "2088122": ["پورت مورزبی"],  # Port Moresby
        "3378644": ["جرج‌تاون"],  # Georgetown
        "3576022": ["سنت جانز"],  # Saint John’s
        "3573890": ["پورت آو اسپاین", "پورت آو اسپین"],  # Port of Spain
        "3579925": ["سنت جورج"],  # Saint George's
        "7626461": ["یارن"],  # Yaren
        "3625549": ["Valencia (والنسیا)"],  # Valencia
        "3621849": ["سان خوزه (سن خوزه)"],  # San José
        "4033936": ["پاپه ته"],  # Papeete
        "3575551": ["باستر"],  # Basseterre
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
        "2462881": ["El Ayoun"],  # Laayoune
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
        # Europe and America.
        "734077": ["Salonique"],  # Thessaloníki
        "2512989": ["Palma de Majorque", "Majorque"],  # Palma
        "4335045": ["La Nouvelle-Orléans"],  # New Orleans
        "618426": ["Kichinev"],  # Chisinau
        "2746301": ["Tilbourg"],  # Tilburg
        "6691831": ["Cité du Vatican"],  # Vatican City
    },
    "hi": {
        # Arabia and the Gulf.
        "104515": ["मक्का मुकर्रमा"],  # Makkah
        "109223": ["मदीना मुनव्वरा"],  # Madinah
        "105343": ["जिद्दा", "जद्दा"],  # Jeddah
        "108410": ["रियाध"],  # Riyadh
        "106281": ["हाइल"],  # Ha'il
        "103630": ["नजरान"],  # Najrān
        "109571": ["हुफूफ", "अल अहसा", "Al Hufūf (होफूफ)"],  # Al Hufūf
        "106297": ["हफर अल-बातिन"],  # Hafar Al-Batin
        "109435": ["जुबैल", "अल जुबैल"],  # Al Jubayl
        "100425": ["यनबू"],  # Yanbu
        "110336": ["दमाम"],  # Dammam
        "107304": ["बुरैदह"],  # Buraydah
        "107968": ["तायफ"],  # Ta’if
        "105072": ["खमीस मुशैत"],  # Khamis Mushait
        "101732": ["उनैज़ाह"],  # Unaizah
        "102585": ["सफ़वा सिटी"],  # Şafwá
        "109878": ["बुकैरिया"],  # Al Bukayrīyah
        "292968": ["अबु धाबी", "आबू धाबी"],  # Abu Dhabi
        "291074": ["रास अल खैमाह"],  # Ras Al Khaimah
        "292878": ["फुजैराह"],  # Fujairah
        "11524601": ["जेबेल अली"],  # Jebel Ali
        "7289825": ["बुर दुबई"],  # Bur Dubai
        "13118424": ["दुबई सिलिकॉन ओइसिस"],  # Dubai Silicon Oasis
        "6691113": ["पाम जुमेराह"],  # The Palm Jumeirah
        "13512674": ["लुसैल"],  # Lusail
        "289888": ["अल रय्यान"],  # Ar Rayyān
        "289847": ["अल डायेन"],  # Az̧ Z̧a‘āyin
        "285787": ["कुवैत सिटी", "कुवैत शहर"],  # Kuwait City
        "285839": ["अल अहमदी"],  # Al Aḩmadī
        "285629": ["हवल्ली"],  # Ḩawallī
        "285704": ["सालमिया"],  # As Sālimīyah
        "285815": ["फरवानिया"],  # Al Farwānīyah
        "287286": ["मस्कत"],  # Muscat
        "286282": ["सोहार"],  # Sohar
        "288789": ["बरका"],  # Barkā’
        "71137": ["सनआ", "साना"],  # Sanaa
        "290104": ["सितरा"],  # Sitrah
        # Iraq, Syria, Lebanon and Palestine.
        "94824": ["कर्बला"],  # Karbala
        "95446": ["एरबिल", "इरबिल", "अर्बिल"],  # Erbil
        "7802746": ["सद्र सिटी"],  # Sadr City
        "99100": ["महमूदिया"],  # Al Maḩmūdīyah
        "95005": ["कलार"],  # Kelar
        "281184": ["यरूशलम", "जेरूसलम", "येरूशलम", "येरुशलम", "यरूशलेम"],  # Jerusalem
        "293397": ["तेल अवीव"],  # Tel Aviv
        "294801": ["हाइफ़ा"],  # Haifa
        "293253": ["जाफ़ा"],  # Jaffa
        "294098": ["नाज़रेथ"],  # Nazareth
        "169389": ["इदलिब"],  # Idlib
        "170063": ["अलेप्पो"],  # Aleppo
        "163345": ["तरतूस"],  # Ţarţūs
        "163808": ["पलमायरा", "पल्मायरा"],  # Tadmur
        "281133": ["गाज़ा", "गाज़ा सिटी"],  # Gaza
        "281124": ["खान यूनिस"],  # Khān Yūnis
        "281102": ["रफाह", "रफ़ह (राफा)"],  # Rafaḩ
        "284315": ["बेथलहम"],  # Bethlehem
        "284375": ["बत्तीर"],  # Battir
        "276781": ["बैरूत", "बेयरूत", "बेरुत"],  # Beirut
        "13286467": ["सुवैलिह"],  # Ṣuwayliḥ
        # Africa.
        "360630": ["कैरो"],  # Cairo
        "361058": ["अलेक्ज़ेंड्रिया", "सिकंदरिया"],  # Alexandria
        "359792": ["असवान", "आस्वान"],  # Aswān
        "379252": ["खारतूम"],  # Khartoum
        "2542997": ["माराकेश", "मर्राकेश"],  # Marrakesh
        "2553604": ["कैसाब्लांका"],  # Casablanca
        "10374934": ["ऐत मेल्लूल"],  # Ait Melloul
        "2552615": ["दार बूअज़्ज़ा"],  # Dar Bouazza
        "2322911": ["सोकोटो"],  # Sokoto
        "2332459": ["लेगोस"],  # Lagos
        "2339354": ["इबादान"],  # Ibadan
        "2324774": ["पोर्ट हरकोर्ट"],  # Port Harcourt
        "2314302": ["किंशासा"],  # Kinshasa
        "993800": ["जोहानसबर्ग", "जोहांसबर्ग", "जोहानिसबर्ग"],  # Johannesburg
        "1007311": ["डर्बन"],  # Durban
        "964420": ["पोर्ट एलिजाबेथ"],  # Gqeberha
        "1018725": ["ब्लोमफोंटेन"],  # Bloemfontein
        "1006984": ["ईस्ट लंदन"],  # East London
        "1020098": ["बेनोनी"],  # Benoni
        "2293538": ["आबिदजान"],  # Abidjan
        "2279755": ["यामूसोकुरो"],  # Yamoussoukro
        "160263": ["दार एस सलाम", "दारुस्सलाम"],  # Dar es Salaam
        "160196": ["डोडोमा"],  # Dodoma
        "148730": ["ज़ांज़ीबार", "जंजीबार"],  # Zanzibar
        "184745": ["नैरोबी"],  # Nairobi
        "344979": ["आदिस अबाबा"],  # Addis Ababa
        "2240449": ["लुआंडा"],  # Luanda
        "2253354": ["डकार"],  # Dakar
        "53654": ["मोगादिशु"],  # Mogadishu
        "63795": ["बुराओ"],  # Burao
        "12212406": ["बेलेद हावो"],  # Beled Hawo
        "2507480": ["अल्जियर्स"],  # Algiers
        "2506999": ["अनाबा"],  # Annaba
        "2497411": ["अल वेद"],  # El Oued
        "232422": ["कंपाला"],  # Kampala
        "2427123": ["नजामेना", "एनजामेना", "अन जामेना"],  # N'Djamena
        "1070940": ["अंतानानारिवो", "एंटानानारिवो"],  # Antananarivo
        "2210247": ["ट्रिपोली"],  # Tripoli
        "2219701": ["अजायलात"],  # Al Ajaylat
        "12687313": ["मसल्लाता"],  # Msalātah
        "2220957": ["याउंडे", "याओऊंडे"],  # Yaoundé
        "1040652": ["मापुटो"],  # Maputo
        "927967": ["लिलोंग्वे"],  # Lilongwe
        "2389853": ["बांगुई", "बैंगुई (बांगी)"],  # Bangui
        "2464470": ["तूनिस"],  # Tunis
        "2473164": ["सीदी हसीन"],  # Sīdī Ḥusayn
        "11204413": ["अल मुरूज"],  # El Mourouj
        "7870240": ["रवेद"],  # Rawad
        "223817": ["जिबूती"],  # Djibouti
        "373303": ["जुबा"],  # Juba
        "2374775": ["बिसाऊ"],  # Bissau
        "3352136": ["विंडहुक"],  # Windhoek
        "932505": ["मसेरू", "मासेरू"],  # Maseru
        "2462881": ["लायून", "लायूं"],  # Laayoune
        "2309527": ["मालाबो"],  # Malabo
        "934154": ["पोर्ट लुइस"],  # Port Louis
        "2410763": ["साओ टोमे"],  # São Tomé
        "2357048": ["ऊगादोगो"],  # Ouagadougou
        "2260535": ["ब्राज़िविले"],  # Brazzaville
        "2377450": ["नवाक्शूत"],  # Nouakchott
        "11496397": ["दर नईम"],  # Dar Naim
        "11009418": ["तेवराग़ ज़ीना"],  # Tevragh Zeina
        "2399697": ["लिबरेविले"],  # Libreville
        "935264": ["सेंट-डेनिस"],  # Saint-Denis
        "934985": ["मबैब्ने"],  # Mbabane
        "2413876": ["बाञ्जुल"],  # Banjul
        # Turkey, Iran, Afghanistan, Central Asia and the Caucasus.
        "745044": ["इस्तानबुल", "इस्तांबूल"],  # Istanbul
        "750269": ["बर्सा"],  # Bursa
        "314830": ["गाजियांटेप"],  # Gaziantep
        "298333": ["उर्फा"],  # Şanlıurfa
        "128747": ["करज"],  # Karaj
        "418863": ["इसफहान"],  # Isfahan
        "113646": ["तबरीज़"],  # Tabriz
        "115019": ["शिराज़"],  # Shiraz
        "128234": ["करमान"],  # Kerman
        "132144": ["हमदान (हमादान)"],  # Hamadān
        "1512569": ["ताशकंद"],  # Tashkent
        "1216265": ["समरकंद"],  # Samarkand
        "1514588": ["अंदीजान", "अंदिजान"],  # Andijon
        "1513157": ["नामंगन"],  # Namangan
        "1526384": ["अल्माटी", "अलमाटी", "अल्माती"],  # Almaty
        "1526273": ["नूर-सुल्तान"],  # Astana
        "1138336": ["कंधार", "कन्धार", "कन्दहार", "कंदहार"],  # Kandahār
        "1140026": ["हरात"],  # Herāt
        "1135689": ["कुंदूज़"],  # Kunduz
        "1147242": ["बामियान"],  # Bāmyān
        "1142264": ["फ़राह"],  # Farah
        "1142170": ["फ़ैज़ाबाद"],  # Fayzabad
        "616052": ["येरवान"],  # Yerevan
        "611717": ["तिब्लिसी"],  # Tbilisi
        "162183": ["अश्गाबात", "अशगाबाद"],  # Ashgabat
        "1218667": ["Mary (मरी)"],  # Mary
        "1221874": ["दुशांबे"],  # Dushanbe
        "1221328": ["ख़ोरूग़"],  # Khorugh
        "1528249": ["जलालाबाद"],  # Manas
        # India.
        "1275339": ["मुंबई", "बंबई", "बम्बई", "बॉम्बे"],  # Mumbai
        "1275004": ["कलकत्ता", "कोलकत्ता"],  # Kolkata
        "1264527": ["मद्रास", "चेन्नै"],  # Chennai
        "1277333": ["बैंगलोर", "बंगलौर", "बंगलोर", "बेंगलूरु", "बंगलुरु", "बेंगलोर"],  # Bengaluru
        "1261481": ["नयी दिल्ली"],  # New Delhi
        "1278994": ["इलाहाबाद"],  # Prayagraj
        "1253405": ["बनारस", "काशी"],  # Varanasi
        "1253573": ["बड़ौदा"],  # Vadodara
        "1259229": ["पूना"],  # Pune
        "1270642": ["गुड़गांव"],  # Gurugram
        "1254163": ["तिरुवनंतपुरम", "त्रिवेंद्रम", "त्रिवेन्द्रम"],  # Thiruvananthapuram
        "1273874": ["कोचीन", "कोचि"],  # Kochi
        "1265873": ["कोझिकोड", "कालीकट", "कोझीकोड"],  # Kozhikode
        "1263780": ["मंगलुरु", "मंगलौर", "मैंगलोर", "मंगलूरु"],  # Mangaluru
        "1276533": ["बेलगावी", "बेलगाम"],  # Belagavi
        "1270752": ["कलबुर्गी", "गुलबर्गा"],  # Kalaburagi
        "1259425": ["पुडुचेरी", "पांडिचेरी", "पुदुचेरी", "पॉण्डिचेरी"],  # Puducherry
        "1274746": ["चंडीगढ़"],  # Chandigarh
        "1271476": ["गौहाटी"],  # Guwahati
        "1256436": ["शोलापुर"],  # Sholapur
        "1254388": ["त्रिची", "तिरुच्चिराप्पल्ली"],  # Tiruchirappalli
        "1253102": ["विशाखापट्टनम", "विजाग", "विशाखापटनम", "विशाखपटनम"],  # Visakhapatnam
        "1273313": ["देहरादून"],  # Dehradun
        "1269300": ["टाटानगर"],  # Jamshedpur
        "1269743": ["इन्दौर"],  # Indore
        "1268782": ["जालंधर", "जालन्धर"],  # Jalandhar
        "1273865": ["कोयंबटूर", "कोयम्बटूर", "कोयम्बत्तूर", "कोयम्बतूर"],  # Coimbatore
        "1261731": ["नाशिक"],  # Nashik
        "1262321": ["मैसूरु", "मैसुरु"],  # Mysuru
        "1269920": ["हुबळी", "हुब्बल्ली"],  # Hubballi
        "1253993": ["उदगमंडलम"],  # Ooty
        "1253914": ["उज्जयिनी"],  # Ujjain
        "1267995": ["कानपूर"],  # Kanpur
        "1254361": ["तिरुनेलवेली"],  # Tirunelveli
        "1258932": ["राजामुंद्री", "राजमहेंद्रवरम", "राजमंड्री"],  # Rajamahendravaram
        "1260607": ["पंजिम"],  # Panjim
        "1276509": ["बेल्लारी"],  # Ballari
        "1254089": ["तुमकुर"],  # Tumkūr
        "1256515": ["शिवमोग्गा"],  # Shivamogga
        "1275701": ["बीजापुर", "विजयपुर"],  # Vijayapura
        "1279159": ["अजमेर शरीफ"],  # Ajmer
        "1273294": ["देहली"],  # Delhi
        "6619347": ["नवी मुम्बई"],  # Navi Mumbai
        "1254661": ["थाने"],  # Thāne
        "1264521": ["मदुरै"],  # Madurai
        "1272423": ["डोम्बिवली"],  # Dombivali
        "1253133": ["वसई विरार"],  # Virār
        "1254348": ["तिरुपुर", "तिरुप्पूर", "तिरुप्पुर"],  # Tiruppur
        "1257629": ["सलेम"],  # Salem
        "12069922": ["रोहिणी"],  # Rohini
        "1276014": ["भायंदर", "भायन्दर"],  # Bhayandar
        "1261809": ["नरेला"],  # Narela
        "1252948": ["वारंगल"],  # Warangal
        "1270668": ["गुन्टूर"],  # Guntur
        "10581114": ["जाजमऊ"],  # Jājmau
        "1261529": ["नेल्लौर"],  # Nellore
        "1272013": ["ईरोड"],  # Erode
        "1253286": ["वेल्लूर"],  # Vellore
        "8440756": ["मोदीनगर"],  # Modīnagar
        "1265491": ["कर्नूल"],  # Kurnool
        "8629640": ["तूतीकोरिन", "तूतुकुड़ी"],  # Thoothukudi
        "1272691": ["धूलिया"],  # Dhule
        "1279228": ["अहमदनगर"],  # Ahilyanagar
        "1275198": ["बरहमपुर", "बेरहामपुर"],  # Brahmapur
        "1278130": ["आवडी"],  # Avadi
        "1273800": ["कडपा"],  # Kadapa
        "1254187": ["त्रिशूर", "तृशूर"],  # Thrissur
        "1261258": ["निजामाबाद"],  # Nizāmābād
        "1277029": ["बर्दवान"],  # Barddhamān
        "1258599": ["रामपुर"],  # Rāmpur
        "1279186": ["आईजोल", "अइज़ोल"],  # Aizawl
        "1272543": ["डिंडीगुल", "दिंडीगुल", "दिंडुक्कल"],  # Dindigul
        "1254649": ["तंजौर", "तंजावूर"],  # Thanjavur
        "1269771": ["इंफाल"],  # Imphal
        "12032137": ["कुशीनगर"],  # Kushinagar
        "1278672": ["अनंतपुर"],  # Anantapur
        "1263311": ["मऊनाथ भंजन"],  # Mau
        "1271942": ["फर्रुखाबाद"],  # Farrukhābād
        "1278985": ["अलप्पुझा", "अलेप्पी"],  # Alappuzha
        "1262204": ["नागरकोइल", "नागरकोविल"],  # Nāgercoil
        "1256922": ["सिकन्दराबाद"],  # Secunderabad
        "1267031": ["खंडवा"],  # Khandwa
        "1257540": ["सम्भल"],  # Sambhal
        "1264389": ["मेहसाणा", "महेसाणा"],  # Mahesāna
        "1257542": ["सम्बलपुर"],  # Sambalpur
        "1261653": ["नवसारी"],  # Navsari
        "1276100": ["भरूच"],  # Bharūch
        "1278667": ["अनंतनाग"],  # Anantnag
        "1272648": ["डिब्रूगढ़"],  # Dibrugarh
        "1260728": ["पलक्कड़"],  # Palakkad
        "1269939": ["होशंगाबाद"],  # Narmadapuram
        "1261012": ["उस्मानाबाद"],  # Dharashiv
        "1271631": ["गान्तोक"],  # Gangtok
        "1273265": ["देवबंद"],  # Deoband
        "1273626": ["डाल्टनगंज", "डाल्टेनगंज"],  # Medininagar
        "1277085": ["बारामूला"],  # Bāramūla
        "1256329": ["Sikandarābād (सिकन्दराबाद)"],  # Sikandarābād
        "1274987": ["कन्नूर"],  # Kannur
        "1269655": ["इटानगर"],  # Itanagar
        "1275700": ["Bījāpur (बीजापुर)"],  # Bījāpur
        "12165955": ["मुलुगु"],  # Mulugu
        "1256639": ["शांतिपुर"],  # Shāntipur
        "1266489": ["किशनगंज"],  # Kishanganj
        "1268293": ["कल्याणी"],  # Kalyani
        "1271151": ["ग्वालपाड़ा", "गोवालपारा"],  # Goālpāra
        # India's neighbours.
        "1185188": ["रंगपुर"],  # Rangpur
        "1185128": ["राजशाही"],  # Rajshahi
        "1205733": ["चटगांव", "चिटगांव"],  # Chattogram
        "1336134": ["कॉक्स बाजार"],  # Cox’s Bāzār
        "1185186": ["कुमिल्ला"],  # Comilla
        "1185281": ["बागेरहाट"],  # Bagerhat
        "1336140": ["जैसोर"],  # Jessore
        "1185162": ["मैमनसिंह"],  # Mymensingh
        "1337233": ["बगुड़ा"],  # Bogra
        "1336137": ["बारीसाल"],  # Barishal
        "1187530": ["सोनारगाँव"],  # Sonārgaon
        "1185106": ["Jamālpur (जमालपुर)"],  # Jamālpur
        "11395976": ["Mirpur Model Thana (मीरपुर मॉडल थाना)"],  # Mirpur Model Thana
        "1462674": ["हाटहज़ारी उपज़िला"],  # Hāthazāri
        "7483743": ["पुठिया"],  # Puthia
        "1195434": ["मैजदी"],  # Maijdi
        "1185105": ["Sunāmganj (सुनामगंज)"],  # Sunāmganj
        "1348441": ["मानिकगंज"],  # Mānikganj
        "1185138": ["पिरोजपुर"],  # Pirojpur
        "7683974": ["धानमंडी"],  # Dhanmondi
        "1174872": ["करांची"],  # Karachi
        "1166993": ["रावलपिण्डी"],  # Rawalpindi
        "1165221": ["शेखूपुरा"],  # Shekhupura
        "1164408": ["सक्खर"],  # Sukkur
        "1172128": ["लाड़काना"],  # Larkana
        "1185056": ["एबटाबाद", "ऐबटाबाद"],  # Abbottabad
        "1176515": ["जकोबाबाद"],  # Jacobabad
        "1172035": ["लैय्या"],  # Layyah
        "1169278": ["नारोवाल"],  # Narowal
        "1169372": ["ननकाना साहिब"],  # Nankana Sahib
        "1168555": ["पाकपत्तन"],  # Pakpattan
        "11785389": ["वाह कैंटोनमेंट"],  # Wah Cantt
        "1173664": ["ख़ुज़दार"],  # Khuzdar
        "11124382": ["नौशेरा"],  # Nowshera Kalan
        "1283240": ["काठमाण्डू", "काठमांडौ", "काठमाण्डौ", "काठमांडो", "काठमाण्डु"],  # Kathmandu
        "1282931": ["पाटन (ललितपुर)"],  # Pātan
        "1283581": ["वीरगंज"],  # Birgañj
        "1283582": ["बिराटनगर"],  # Biratnagar
        "1248991": ["कोलम्बो"],  # Colombo
        "1238992": ["श्री जयवर्धनेपुरा कोट्टे"],  # Sri Jayewardenepura Kotte
        "1246294": ["गॉल", "गाले"],  # Galle
        "1298824": ["रंगून", "यंगून"],  # Yangon
        "6611854": ["नेपीडॉ", "नेपिडो"],  # Nay Pyi Taw
        "1311874": ["मांडले"],  # Mandalay
        "1252416": ["थिम्पू"],  # Thimphu
        # East and south-east Asia.
        "1816670": ["पेइचिंग", "पेकिंग"],  # Beijing
        "1796236": ["शांघाई"],  # Shanghai
        "1815286": ["चेंगडू"],  # Chengdu
        "1809858": ["गुआंगझोउ", "ग्वांगझोऊ"],  # Guangzhou
        "1795565": ["शेनझेन", "शेनज़ेन", "शेन्ज़ेन"],  # Shenzhen
        "1792947": ["तियानजिन"],  # Tianjin
        "1791247": ["वुहान"],  # Wuhan
        "1790630": ["शियान"],  # Xi’an
        "1808926": ["हांग्जो"],  # Hangzhou
        "1814870": ["यीवू"],  # Yiwu
        "1280849": ["काशगर"],  # Kashgar
        "1735161": ["कुआलालंपुर", "क्वालालंपुर"],  # Kuala Lumpur
        "1732752": ["जोहोर बाहरु"],  # Johor Bahru
        "1734759": ["मलक्का"],  # Malacca
        "1735106": ["पेनांग", "पिनांग"],  # George Town
        "10063567": ["इस्कंदर पुतेरी"],  # Iskandar Puteri
        "1566083": ["हो ची मिन्ह सिटी", "हो ची मिन्ह", "हो ची मिन्ह शहर"],  # Ho Chi Minh City
        "1835848": ["सिओल"],  # Seoul
        "1843564": ["इंचेओन"],  # Incheon
        "1819729": ["हॉन्ग कॉन्ग"],  # Hong Kong
        "1609350": ["बैंकाक", "बैंगकॉक"],  # Bangkok
        "1153671": ["चियांग माई"],  # Chiang Mai
        "1151254": ["फुकेट"],  # Phuket
        "1625822": ["सुराबाया"],  # Surabaya
        "1650357": ["बांडुंग"],  # Bandung
        "1214520": ["मेदन"],  # Medan
        "6295587": ["बाताम"],  # Batam
        "1636722": ["मलंग"],  # Malang
        "1821306": ["नोम पेन्ह", "नोम पेन", "नामपेन्ह"],  # Phnom Penh
        "1859642": ["कावासाकी"],  # Kawasaki
        "1857910": ["क्योटो"],  # Kyoto
        "1856177": ["Nagasaki (नागासाकी)"],  # Nagasaki
        "2028462": ["उलानबटोर", "उलान बटोर", "उलान बतोर"],  # Ulan Bator
        "1651944": ["वियनतियाने"],  # Vientiane
        "1820906": ["बंदर सेरी बेगावान"],  # Bandar Seri Begawan
        # Europe and Russia.
        "524901": ["मॉस्को"],  # Moscow
        "551487": ["कज़ान"],  # Kazan
        "2643743": ["लन्दन"],  # London
        "2655524": ["ब्लैकबर्न"],  # Blackburn
        "2644668": ["लेस्टर"],  # Leicester
        "2643123": ["मैनचेस्टर", "मेनचेस्टर"],  # Manchester
        "2650225": ["एडिनबर्ग"],  # Edinburgh
        "2652221": ["कोवेंट्री"],  # Coventry
        "2636432": ["स्वानसी"],  # Swansea
        "2637487": ["साउथेम्प्टन", "साउथैम्पटन", "साउथैम्प्टन"],  # Southampton
        "2651817": ["क्रॉयडन"],  # Croydon
        "2646277": ["इलफोर्ड"],  # Ilford
        "2640729": ["आक्सफोर्ड"],  # Oxford
        "2637490": ["साउथहॉल"],  # Southall
        "2646517": ["हाउंसलो"],  # Hounslow
        "2654789": ["ब्रेंट"],  # Brent
        "2988507": ["पैरिस"],  # Paris
        "2995469": ["मार्सिले", "मार्सैय"],  # Marseille
        "2972315": ["टूलूज़"],  # Toulouse
        "2973783": ["स्ट्रासबर्ग"],  # Strasbourg
        "3014728": ["ग्रेनोब्ल"],  # Grenoble
        "3031582": ["बोरदु"],  # Bordeaux
        "2657896": ["ज्यूरिख", "ज़्यूरिक"],  # Zürich
        "2660646": ["जिनेवा", "Geneva (जेनेवा)"],  # Geneva
        "2661604": ["बासेल"],  # Basel
        "2659994": ["लोज़ान"],  # Lausanne
        "3164603": ["Venice (वेनिस)"],  # Venice
        "3176959": ["फ्लोरेंस", "फ़्लोरेन्स"],  # Florence
        "3172394": ["नेपल्स"],  # Naples
        "3165524": ["ट्यूरिन"],  # Turin
        "2523920": ["पलेर्मो", "पालेर्मो"],  # Palermo
        "3176219": ["जेनोआ"],  # Genoa
        "3181928": ["Bologna (बोलोग्ना)"],  # Bologna
        "3182351": ["बारी"],  # Bari
        "3164527": ["वेरोना"],  # Verona
        "2525068": ["केटानिया"],  # Catania
        "2886242": ["कोलोन"],  # Köln
        "2825297": ["स्टटगार्ट", "स्टटगर्ट", "स्टुटगार्ट", "श्टुटगार्ट"],  # Stuttgart
        "2910831": ["हनोवर", "हैनोवर"],  # Hannover
        "2935517": ["डॉर्टमुंड"],  # Dortmund
        "2861650": ["नूर्नबर्ग", "न्यूरेम्बर्ग", "नुरेमबर्ग"],  # Nuremberg
        "2946447": ["बॉन"],  # Bonn
        "2911298": ["हाम्बुर्ग"],  # Hamburg
        "2867714": ["म्युनिख", "म्यूनिक"],  # Munich
        "2925533": ["फ्रेंकफर्ट"],  # Frankfurt am Main
        "2934246": ["डसेलडोर्फ", "डुसेलडॉर्फ़"],  # Düsseldorf
        "2928810": ["एस्सेन"],  # Essen
        "2879139": ["लाइपज़िग"],  # Leipzig
        "2891122": ["कील"],  # Kiel
        "2805753": ["वुपरटाल"],  # Wuppertal
        "2954172": ["आउग्सबर्ग"],  # Augsburg
        "2809346": ["विसबैडेन"],  # Wiesbaden
        "2892794": ["कार्ल्सरुहे"],  # Karlsruhe
        "2921466": ["गेलसेनकिर्चेन"],  # Gelsenkirchen
        "3247449": ["आखन"],  # Aachen
        "2874225": ["मैन्ज़"],  # Mainz
        "2960316": ["लक्ज़मबर्ग", "लक्समबर्ग"],  # Luxembourg
        "2509954": ["वालेंसिया", "वैलेंसिया"],  # Valencia
        "2510911": ["सेविला", "सेविले"],  # Sevilla
        "2517117": ["ग्रेनाडा"],  # Granada
        "3117735": ["मैड्रिड", "मेड्रिड"],  # Madrid
        "3128760": ["बार्सेलोना"],  # Barcelona
        "2514256": ["मलागा"],  # Málaga
        "3128026": ["बिलबाओ"],  # Bilbao
        "2512989": ["पाल्मा"],  # Palma
        "3106672": ["वायादोलिद नगर"],  # Valladolid
        "3121424": ["खीशोन शहर"],  # Gijón
        "2735943": ["पोर्टो"],  # Porto
        "683506": ["बुकारेस्ट"],  # Bucharest
        "625144": ["मिंस्क"],  # Minsk
        "756135": ["वारसा"],  # Warsaw
        "3094802": ["क्राकोव", "क्राको", "क्रकाउ"],  # Kraków
        "2761369": ["विएना"],  # Vienna
        "2772400": ["लिंज़"],  # Linz
        "2766824": ["साल्ज़बर्ग", "साल्त्सबर्ग"],  # Salzburg
        "2673730": ["स्टाकहोम"],  # Stockholm
        "2711537": ["गोथेनबर्ग"],  # Gothenburg
        "706483": ["खारकीव"],  # Kharkiv
        "709930": ["दनीप्रो"],  # Dnipro
        "702550": ["लवीव"],  # Lviv
        "701822": ["मारियुपोल"],  # Mariupol
        "2618425": ["कोपेनहेगन"],  # Copenhagen
        "2615876": ["ओडिन्से"],  # Odense
        "2800866": ["ब्रसेल्स"],  # Brussels
        "2797656": ["गेन्ट"],  # Gent
        "2791018": ["मोलनबेक"],  # Molenbeek-Saint-Jean
        "2747891": ["रॉटरडैम", "रॉटरडम", "रॉटर्डम"],  # Rotterdam
        "2759794": ["एम्स्टर्डम", "एम्सटर्डम", "एम्सटरडैम", "एम्स्टर्डैम"],  # Amsterdam
        "2747373": ["द हेग"],  # The Hague
        "3191281": ["साराजेवो", "सरायेवो"],  # Sarajevo
        "264371": ["एथेन्स"],  # Athens
        "3186886": ["जगरेब"],  # Zagreb
        "618426": ["चिसीनाउ", "किशिनेव", "किशिनौ"],  # Chisinau
        "786714": ["प्रिस्टीना"],  # Pristina
        "593116": ["विलनियस", "विल्नियस"],  # Vilnius
        "3060972": ["ब्राटिस्लावा"],  # Bratislava
        "588409": ["तालिन"],  # Tallinn
        "728193": ["प्लोवदिव"],  # Plovdiv
        "726050": ["वार्ना"],  # Varna
        "3161732": ["बर्गेन"],  # Bergen
        "3196359": ["ल्युब्ल्याना"],  # Ljubljana
        "3193044": ["पॉडगोरिका"],  # Podgorica
        "3186084": ["बेरात"],  # Berat
        "782756": ["कोर्चा"],  # Korçë
        "3168070": ["सैन मारिनो"],  # San Marino
        "6691831": ["वैटिकन सिटी", "वेटिकन सिटी"],  # Vatican City
        "792680": ["बॅलग्रेड"],  # Belgrade
        "6697759": ["दक्षिणी डबलिन"],  # South Dublin
        "3413829": ["रेक्याविक"],  # Reykjavík
        # America, Australia and the Pacific.
        "4140963": ["वॉशिंगटन", "वाशिंगटन डीसी", "वॉशिंगटन डीसी", "वॉशिंगटन डी॰ सी॰"],  # Washington
        "5128581": ["न्यूयार्क", "न्यूयॉर्क सिटी", "न्यूयॉर्क शहर"],  # New York City
        "5392171": ["सैन होज़े", "सैन जोस"],  # San Jose
        "5368361": ["लॉस एंजिल्स", "लॉस एंजेल्स", "लॉस एंजलिस"],  # Los Angeles
        "5110302": ["ब्रुकलिन"],  # Brooklyn
        "5133273": ["क्वींस"],  # Queens
        "4699066": ["ह्यूस्टन", "हूस्टन"],  # Houston
        "5308655": ["फीनिक्स", "फिनिक्स"],  # Phoenix
        "4726206": ["सैन एंटोनियो"],  # San Antonio
        "5125771": ["मैनहट्टन", "मैनहैटन"],  # Manhattan
        "5391811": ["सैन डियागो"],  # San Diego
        "4684888": ["डलास"],  # Dallas
        "4160021": ["जैक्सनविल"],  # Jacksonville
        "4460243": ["चार्लोट", "शार्लेट"],  # Charlotte
        "5391959": ["सेन फ्रांसिस्को"],  # San Francisco
        "5809844": ["सिएटल", "सियाटल"],  # Seattle
        "5419384": ["डेनवर"],  # Denver
        "4930956": ["बॉस्टन"],  # Boston
        "5746545": ["पोर्टलैंड"],  # Portland
        "4990729": ["डेट्रॉइट", "डेट्रायट", "डेट्रॉयट"],  # Detroit
        "4347778": ["बाल्टिमोर"],  # Baltimore
        "5389489": ["सैक्रामेंटो"],  # Sacramento
        "5367929": ["लॉन्ग बीच", "लाँग बीच", "लॉंग बीच"],  # Long Beach
        "4174757": ["टैम्पा"],  # Tampa
        "4167147": ["ओरलैंडो"],  # Orlando
        "4407066": ["सेंट लुईस"],  # St. Louis
        "5780993": ["Salt Lake City (साल्ट लेक सिटी)"],  # Salt Lake City
        "6325494": ["क्यूबेक सिटी"],  # Québec
        "6324729": ["हैलिफ़ैक्स"],  # Halifax
        "6167865": ["टोरंटो", "टोरण्टो"],  # Toronto
        "6077243": ["मॉन्ट्रियाल"],  # Montréal
        "5946768": ["एडमोंटन"],  # Edmonton
        "6075357": ["मिसिसागा"],  # Mississauga
        "5907364": ["ब्रैम्पटन"],  # Brampton
        "2158177": ["मेलबोर्न", "मेलबर्न"],  # Melbourne
        "2174003": ["ब्रिसबेन"],  # Brisbane
        "2078025": ["एडीलेड"],  # Adelaide
        "3448439": ["साओ पाओलो"],  # São Paulo
        "3451190": ["रियो डी जनेरियो", "रियो डी जेनेरो"],  # Rio de Janeiro
        "3530597": ["मेक्सिको सिटी", "मैक्सिको सिटी"],  # Mexico City
        "3688689": ["बोगोता"],  # Bogotá
        "3871336": ["सैंटियागो", "सेंटियागो"],  # Santiago
        "3646738": ["काराकस"],  # Caracas
        "3652462": ["क्विटो"],  # Quito
        "3911925": ["ला पाज़"],  # La Paz
        "3903987": ["सूक्रे"],  # Sucre
        "2193733": ["ऑकलैंड", "आकलैंड"],  # Auckland
        "2179537": ["वेलिंगटन"],  # Wellington
        "3441575": ["मोंटेवीडियो"],  # Montevideo
        "3718426": ["पोर्ट-ओ-प्रिंस"],  # Port-au-Prince
        "3598132": ["ग्वाटेमाला सिटी", "ग्वाटेमाला शहर", "गुआतेमाला नगर"],  # Guatemala City
        "3617763": ["मानागुआ"],  # Managua
        "3489854": ["किंग्स्टन", "किंगस्टन"],  # Kingston
        "3600949": ["टेगुसिगाल्पा"],  # Tegucigalpa
        "3583361": ["सैन साल्वाडोर"],  # San Salvador
        "3703443": ["पनामा शहर"],  # Panama City
        "3621849": ["सान होज़े (सैन होज़े)", "सान होज़े (सैन जोस)"],  # San José
        "2108502": ["होनियारा"],  # Honiara
        "4035413": ["एपिया"],  # Apia
        "2110257": ["दक्षिण तरावा"],  # Tarawa
        "3582672": ["बेलमोपान"],  # Belmopan
        "2081986": ["पालिकिर"],  # Palikir
        "7626461": ["यारेन"],  # Yaren
        "3860259": ["Córdoba (कोर्दोबा)"],  # Córdoba
        "3383330": ["पारामरिबो"],  # Paramaribo
        "3382160": ["कायेन"],  # Cayenne
        "3576022": ["सेन्ट जोन्स"],  # Saint John’s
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
        "273203": ["Byblos (Jubail)"],  # Byblos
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
        "1238992": ["Sri Jayawardenapura Kotte"],  # Sri Jayewardenepura Kotte
        # Indonesia.
        "1642911": ["DKI Jakarta"],  # Jakarta
        "1641134": ["Krawang"],  # Karawang
        "1214369": ["Sidempuan"],  # Padangsidempuan
        "1213547": ["Tanjungbalai (Tanjung Balai Asahan)"],  # Tanjungbalai
        "1214189": ["Percut Sei Tuan"],  # Percut
        "1639850": ["Semarapura"],  # Klungkung
        # Europe and America.
        "524901": ["Moskow"],  # Moscow
        "498817": ["Sankt Petersburg"],  # Saint Petersburg
        "2267057": ["Lisabon"],  # Lisbon
        "2761369": ["Wina"],  # Vienna
        "3530597": ["Kota Meksiko", "Meksiko"],  # Mexico City
        "3598132": ["Kota Guatemala"],  # Guatemala City
        "3703443": ["Kota Panama"],  # Panama City
        "2993458": ["Monako"],  # Monaco
        "6691831": ["Vatikan", "Kota Vatikan"],  # Vatican City
    },
    "ms": {
        # Arabia and the Levant.
        "104515": ["Mekah"],  # Makkah
        "105343": ["Jedah"],  # Jeddah
        "284315": ["Baitlahm"],  # Bethlehem
        "281184": ["Baitulmuqaddis"],  # Jerusalem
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
        "1241622": ["Kandy (Kandi)"],  # Kandy
        # Malaysia.
        "1732869": ["Muar (Bandar Maharani)"],  # Muar
        "1732687": ["Batu Pahat (Bandar Penggaram)"],  # Batu Pahat
        # The rest of the world.
        "3703443": ["Kota Panama (Bandar Panama)", "Kota Panama (Bandaraya Panama)"],  # Panama City
        "6691831": ["Kota Vatican"],  # Vatican City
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
        "7802746": ["Sadr Şehri"],  # Sadr City
        "98854": ["Nasıriye"],  # Nasiriyah
        "99608": ["Al ‘Amārah (Amare)"],  # Al ‘Amārah
        "99131": ["Kutülamare"],  # Al-Kut
        "94591": ["Hanekin"],  # Khānaqīn
        "97783": ["Beyci"],  # Bayjī
        "90026": ["Tuzhurmatu"],  # Ţūz Khūrmātū
        "99226": ["İskenderiye"],  # Nāḩiyat al Iskandarīyah
        "173377": ["Al Qāmishlī (Kamışlı)"],  # Al Qāmishlī
        "170794": ["Deyr ez-Zor"],  # Deir ez-Zor
        "174018": ["El Bab"],  # Al Bāb
        "172082": ["Azez"],  # I‘zāz
        "172256": ["Ayn el-Arab"],  # ‘Ayn al ‘Arab
        "163808": ["Tedmür", "Tadmur (Palmira)"],  # Tadmur
        "169023": ["Cisr eş-Şuğur"],  # Jisr ash Shughūr
        "167357": ["Menbic"],  # Manbij
        "172374": ["Tabka"],  # Al-Tabqa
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
        "89055": ["El Beyda (El Bayda)"],  # Al Bayḑā’
        "2485926": ["Vahran"],  # Oran
        "2475687": ["Tlemsen"],  # Tlemcen
        "2467454": ["Sfaks"],  # Sfax
        "2473449": ["Kayrevan"],  # Kairouan
        "2470384": ["Cerbe"],  # Houmt Souk
        "2464915": ["Susa"],  # Sousse
        "2473540": ["La Marsa (El-Marsa)"],  # La Marsa
        "2473499": ["La Mohammedia (Muhammediye)"],  # La Mohammedia
        "2553604": ["Darülbeyda"],  # Casablanca
        "2542997": ["Merakeş"],  # Marrakesh
        "2542715": ["Miknas"],  # Meknes
        "2528910": ["Tetvan"],  # Tétouan
        "2357048": ["Vagadugu"],  # Ouagadougou
        "2306104": ["Akra"],  # Accra
        "2422465": ["Konakri"],  # Conakry
        "2427123": ["Encemine"],  # N'Djamena
        "2462881": ["Layun"],  # Laayoune
        # Iran and Afghanistan.
        "111453": ["Zencan"],  # Zanjan
        "132144": ["Hemedan"],  # Hamadān
        "119505": ["Kazvin"],  # Qazvin
        "111822": ["Yezd"],  # Yazd
        "1159301": ["Zahidan"],  # Zahedan
        "126972": ["Hoy"],  # Khūy
        "122285": ["Nişabur"],  # Neyshābūr
        "32900": ["Golestān (Gülistan)"],  # Golestān
        "1133616": ["Mezar-ı Şerif"],  # Mazār-e Sharīf
        "1141269": ["Gazne"],  # Ghazni
        "1125444": ["Şibirgan"],  # Shibirghān
        # South and East Asia.
        "1269843": ["Hyderabad (Haydarabad)"],  # Hyderabad
        "1205733": ["Çittagong"],  # Chattogram
        "1298824": ["Rangun"],  # Yangon
        "6611854": ["Nepido"],  # Nay Pyi Taw
        "1796236": ["Şangay"],  # Shanghai
        "1280037": ["Yarkent"],  # Shache
        "1821306": ["Punom Pen"],  # Phnom Penh
        # Central Asia, the Caucasus, Russia and Ukraine.
        "1216265": ["Semerkand"],  # Samarkand
        "1513604": ["Hive"],  # Xiva
        "1512979": ["Hokand"],  # Qo‘qon
        "1514879": ["Hocend", "Hucend"],  # Khujand
        "498817": ["Sankt Petersburg"],  # Saint Petersburg
        "532096": ["Mahaçkale"],  # Makhachkala
        "550478": ["Hasavyurt"],  # Khasavyurt
        "706483": ["Harkov", "Harkiv"],  # Kharkiv
        "694423": ["Akyar (Sivastopol)"],  # Sevastopol
        "584649": ["Yevlah"],  # Yevlakh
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
        # The rest of Europe and America.
        "3094802": ["Krakov"],  # Kraków
        "2673730": ["Stokholm"],  # Stockholm
        "4560349": ["Filadelfiya"],  # Philadelphia
        "3530597": ["Meksiko Şehri"],  # Mexico City
        "2525068": ["Katanya"],  # Catania
        "2993458": ["Monako"],  # Monaco
        "6691831": ["Vatikan"],  # Vatican City
        # Turkey.
        "316541": ["Diyarbekir"],  # Diyarbakır
    },
    "ur": {
        # Urdu: the same. With the spellings that a check of the list's Urdu names wrote down as in use beside the one chosen.
        # Arabia and the Gulf.
        "104515": ["مکہ مکرمہ"],  # Makkah
        "108410": ["الریاض"],  # Riyadh
        "109353": ["الخرج"],  # Al Kharj
        "109571": ["الہفوف", "الاحساء", "ہفوف"],  # Al Hufūf
        "109101": ["المبرز"],  # Al Mubarraz
        "106297": ["حفر الباطن"],  # Hafar Al-Batin
        "109435": ["الجبیل", "جبیل"],  # Al Jubayl
        "100425": ["ینبع"],  # Yanbu
        "101732": ["عنیزہ"],  # Unaizah
        "107991": ["الثقبہ", "ثقبہ"],  # Thuqbah
        "110336": ["الدمام"],  # Dammam
        "102651": ["صبیا"],  # Şabyā
        "102527": ["سکاکا"],  # Sakakah
        "107781": ["زلفی"],  # Az Zulfī
        "103369": ["بیشہ"],  # Bīshah
        "105299": ["جازان"],  # Jizan
        "108648": ["القریات", "Qurayyat (قریات)"],  # Qurayyat
        "108927": ["القطیف", "قطیف"],  # Al Qaţīf
        "110325": ["دوادمی", "الدوادمی"],  # Ad Dawādimī
        "12495725": ["بارق"],  # Bariq
        "103035": ["رابغ"],  # Rābigh
        "109253": ["اللیث"],  # Al Līth
        "110312": ["درعیہ", "الدرعیہ"],  # Ad Dir‘īyah
        "108841": ["العلا"],  # Al-`Ula
        "101516": ["تیما"],  # Taymā’
        "410096": ["الشفا"],  # Ash Shafā
        "102318": ["سیہات", "سیحات"],  # Sayhāt
        "101313": ["طریف"],  # Ţurayf
        "102585": ["صفوی شہر"],  # Şafwá
        "110250": ["عفیف"],  # Afif
        "109878": ["البکیریہ"],  # Al Bukayrīyah
        "13631408": ["حوطہ بنی تمیم"],  # Ḥawṭah Banī Tamīm
        "104716": ["لیلیٰ"],  # Laylá
        "109306": ["الخرمہ"],  # Al Khurmah
        "107744": ["بدر"],  # Badr Ḩunayn
        "409682": ["ثول"],  # Thuwal
        "106102": ["حقل"],  # Ḩaql
        "102744": ["رماح"],  # Rumāḩ
        "108617": ["النماص"],  # An Nimas
        "108048": ["السلیل"],  # As Sulayyil
        "104578": ["مہد الذہب"],  # Mahd adh Dhahab
        "104923": ["خلیص"],  # Khulayş
        "292223": ["دوبئی"],  # Dubai
        "292968": ["ابو ظہبی"],  # Abu Dhabi
        "292261": ["دیرہ", "ڈیرہ دبئی"],  # Dayrah
        "11524601": ["جبل علی"],  # Jebel Ali
        "12042053": ["مصفح"],  # Musaffah
        "13118432": ["بزنس بے"],  # Business Bay
        "8469668": ["انٹرنیشنل سٹی"],  # International City
        "8469788": ["دبئی مرینا"],  # Dubai Marina
        "290503": ["ورسان"],  # Warīsān
        "6691091": ["الکرامہ"],  # Al Karama
        "290594": ["ام القوین"],  # Umm Al Quwain City
        "13118433": ["القصیص"],  # Al Qusais 1
        "291696": ["خورفکان"],  # Khawr Fakkān
        "7289825": ["بر دبئی"],  # Bur Dubai
        "8201275": ["ہور العنز"],  # Hawr al ‘Anz
        "8200824": ["مردف"],  # Mirdif
        "8469658": ["الورقا"],  # Al Warqaa
        "13118439": ["لہباب"],  # Lahbab
        "13118421": ["المطینہ"],  # Al Muteena
        "385024": ["السطوہ"],  # As Saţwah
        "291775": ["جمیرا"],  # Jumayrā
        "291061": ["الراشدیہ"],  # Ar Rāshidīyah
        "291763": ["کلبا"],  # Kalbā
        "292231": ["دبا الفجیرہ"],  # Dibba Al-Fujairah
        "292239": ["دبا الحصن"],  # Dibba Al-Hisn
        "6691096": ["الوصل"],  # Al Wasl
        "6691079": ["الوحیدہ"],  # Al Waheda
        "292991": ["ابو ہیل"],  # Abū Hayl
        "13512674": ["لوسیل"],  # Lusail
        "289888": ["ریان"],  # Ar Rayyān
        "289915": ["وکرہ"],  # Al Wakrah
        "411803": ["الغانم"],  # Al Ghānim
        "411763": ["الہلال الغربیہ"],  # Al Hilāl al Gharbīyah
        "411768": ["الہلال الشرقیہ"],  # Al Hilāl ash Sharqīyah
        "285787": ["کویت سٹی", "کویت شہر"],  # Kuwait City
        "285704": ["السالمیہ", "سالمیہ"],  # As Sālimīyah
        "285811": ["الفحاحیل", "فحاحیل"],  # Al Faḩāḩīl
        "285778": ["المنقف", "منقف"],  # Al Manqaf
        "412800": ["صباح السالم"],  # Şabāḩ as Sālim
        "285815": ["فروانیہ"],  # Al Farwānīyah
        "285726": ["رمیثیہ"],  # Ar Rumaythīyah
        "387958": ["سلوی"],  # Salwá
        "285799": ["جہرا"],  # Al Jahrā’
        "285782": ["مہبولہ"],  # Al Mahbūlah
        "285728": ["Ar Riqqah (الرقہ)"],  # Ar Riqqah
        "290332": ["محرق", "المحرق"],  # Al Muharraq
        "290215": ["جد حفص"],  # Jidd Ḩafş
        "290187": ["عیسی ٹاؤن"],  # Madīnat ‘Īsá
        "290269": ["دار کلیب"],  # Dār Kulayb
        "288764": ["بوشر"],  # Bawshar
        "289011": ["Rustaq (رستاق)"],  # Rustaq
        "287830": ["عبری"],  # ‘Ibrī
        "288789": ["برکاء"],  # Barkā’
        "286647": ["صحم"],  # Şaḩam
        "288955": ["سویق", "السویق"],  # As Suwayq
        "286590": ["سمائل"],  # Samā’il
        "289317": ["بریمی"],  # Al Buraymī
        "286839": ["قریات"],  # Qurayyāt
        "288899": ["بہلا"],  # Bahlā’
        "286402": ["شناص"],  # Shināş
        "287814": ["ازکی"],  # Izkī
        "288721": ["بدبد"],  # Bidbid
        "289433": ["آدم"],  # Adam
        "71137": ["صنعاء"],  # Sanaa
        "79415": ["حدیدہ"],  # Al Ḩudaydah
        "78754": ["مکلا"],  # Mukalla
        "69500": ["زبید"],  # Zabīd
        "76991": ["بیت الفقیہ"],  # Bayt al Faqīh
        "69559": ["یریم"],  # Yarīm
        # Iraq, Syria, Jordan, Lebanon and Palestine.
        "99532": ["بصرہ"],  # Basrah
        "95446": ["اربیل", "اربل"],  # Erbil
        "98463": ["سلیمانیہ"],  # Sulaymaniyah
        "98854": ["ناصریہ"],  # Nasiriyah
        "99347": ["حلہ"],  # Al Hillah
        "99454": ["فلوجہ"],  # Al Fallūjah
        "96994": ["دہوک"],  # Dihok
        "98860": ["نجف اشرف"],  # Najaf
        "94824": ["کربلائے معلیٰ"],  # Karbala
        "7802746": ["صدر سٹی"],  # Sadr City
        "99608": ["العمارہ"],  # Al ‘Amārah
        "99762": ["دیوانیہ"],  # Al Diwaniyah
        "99131": ["کوت", "الکوت"],  # Al-Kut
        "95005": ["کلار"],  # Kelar
        "94591": ["خانقین"],  # Khānaqīn
        "97783": ["بیجی"],  # Bayjī
        "91597": ["سامراء", "سامرا"],  # Sāmarrā’
        "98530": ["سماوہ"],  # As Samawah
        "97990": ["بعقوبہ"],  # Baqubah
        "98245": ["زبیر"],  # Az Zubayr
        "89824": ["ام قصر"],  # Umm Qaşr
        "99039": ["مسیب"],  # Al-Musayab
        "89570": ["زاخو"],  # Zaxo
        "92138": ["القائم"],  # Al Qā’im
        "96205": ["حلبجہ"],  # Halabja
        "448149": ["سنجار"],  # Sinjār
        "99226": ["اسکندریہ"],  # Nāḩiyat al Iskandarīyah
        "98622": ["الشطرہ"],  # Ash Shaţrah
        "172955": ["رقہ", "الرقہ"],  # Ar Raqqah
        "163345": ["طرطوس"],  # Ţarţūs
        "170592": ["دوما"],  # Dūmā
        "173576": ["اللاذقیہ"],  # Latakia
        "173811": ["حسکہ"],  # Al Ḩasakah
        "174018": ["الباب"],  # Al Bāb
        "166716": ["یرموک"],  # al-Yarmūk
        "169174": ["Jaramānā (جرمانا)"],  # Jaramānā
        "164947": ["سلمیہ"],  # As Salamīyah
        "170892": ["داریا"],  # Dārayyā
        "172082": ["اعزاز"],  # I‘zāz
        "169304": ["جبلہ"],  # Jablah
        "172503": ["السفیرہ"],  # As Safīrah
        "172408": ["سویدا"],  # As-Suwayda
        "174448": ["ابو کمال", "البوکمال"],  # Ālbū Kamāl
        "163808": ["تدمر", "پالمیرا"],  # Tadmur
        "172256": ["کوبانی"],  # ‘Ayn al ‘Arab
        "174186": ["عفرین"],  # ‘Afrīn
        "163476": ["تل رفعت"],  # Tall Rif‘at
        "172374": ["الطبقہ", "الثورہ"],  # Al-Tabqa
        "250774": ["عقبہ"],  # Aqaba
        "250258": ["السلط", "سلط"],  # As Salţ
        "246013": ["وادی السیر"],  # Wādī as Sīr
        "250336": ["الرمثا"],  # Ar Ramthā
        "250799": ["عجلون"],  # ‘Ajlūn
        "248370": ["مادبا"],  # Mādabā
        "248382": ["معان"],  # Ma'an
        "248875": ["جرش"],  # Jarash
        "250198": ["طفیلہ"],  # Aţ Ţafīlah
        "13286467": ["صویلح"],  # Ṣuwayliḥ
        "250637": ["الجبیہہ"],  # Al Jubayhah
        "250461": ["القویسمہ"],  # Ḩayy al Quwaysimah
        "267008": ["Tyre (صور)"],  # Tyre
        "280425": ["عالیہ"],  # Aley
        "278913": ["النبطیہ"],  # Nabatîyé et Tahta
        "273675": ["عرسال"],  # Aarsâl
        "278832": ["الناقورہ"],  # En Nâqoûra
        "273203": ["Byblos (جبیل)"],  # Byblos
        "268743": ["راس بیروت"],  # Ra’s Bayrūt
        "274874": ["حبوش"],  # Habboûch
        "280155": ["الغازیہ"],  # Ghazieh
        "267305": ["شمسطار"],  # Chmistâr
        "279997": ["الہرمل"],  # El Hermel
        "276359": ["بشاری"],  # Bsharri
        "281184": ["بیت المقدس", "القدس"],  # Jerusalem
        "293253": ["یافا"],  # Jaffa
        "295620": ["عسقلان"],  # Ashkelon
        "294071": ["نتنیا"],  # Netanya
        "294751": ["حولون"],  # H̱olon
        "295530": ["بیر سبع"],  # Beersheba
        "295548": ["بت یام"],  # Bat Yam
        "295721": ["عکا"],  # Acre
        "281124": ["خان یونس"],  # Khān Yūnis
        "281129": ["جبالیہ", "جبالیا"],  # Jabālyā
        "282615": ["Nablus (نابلس)"],  # Nablus
        "281102": ["رفح"],  # Rafaḩ
        "281141": ["دیر البلح"],  # Dayr al Balaḩ
        "283506": ["جنین"],  # Janīn
        "282457": ["قلقیلیہ"],  # Qalqīlyah
        "281145": ["بیت لاہیا"],  # Bayt Lāhyā
        "7303419": ["مشرقی بیت المقدس"],  # East Jerusalem
        "281133": ["غزہ شہر"],  # Gaza
        "285066": ["ہیبرون"],  # Hebron
        "281292": ["یطا"],  # Yaţţā
        "285108": ["البیرہ"],  # Al Bīrah
        "281109": ["نصیرات"],  # An Nuşayrāt
        "281161": ["بریج", "البریج"],  # Al Burayj
        "284315": ["بیت اللحم"],  # Bethlehem
        "284486": ["الظاہریہ"],  # Az̧ Z̧āhirīyah
        "284375": ["بتیر"],  # Battir
        # Africa.
        "361320": ["فیوم", "الفیوم"],  # Al Fayyum
        "358448": ["دمنہور"],  # Damanhur
        "360995": ["گیزا"],  # Giza
        "349076": ["شبرا الخیمہ"],  # Shubrā al Khaymah
        "359796": ["سویز", "سوئز"],  # Suez
        "353225": ["نصر سٹی", "نصر شہر"],  # Madīnat an Naşr
        "360829": ["المحلہ الکبری"],  # Al Maḩallah al Kubrá
        "355449": ["اسنا"],  # Esna
        "359493": ["زقازیق"],  # Zagazig
        "360502": ["لکسر", "الاقصر"],  # Luxor
        "359173": ["بنی سویف"],  # Banī Suwayf
        "347796": ["سوہاج"],  # Sohag
        "350550": ["قنا"],  # Qina
        "361546": ["عریش", "العریش"],  # Arīsh
        "349340": ["شرم الشیخ"],  # Sharm el-Sheikh
        "353802": ["کوم امبو"],  # Kom Ombo
        "353219": ["6 اکتوبر شہر"],  # 6th of October City
        "7799991": ["نیو کایرو", "جدید قاہرہ"],  # New Cairo
        "2216885": ["زاویہ"],  # Zawiya
        "2212771": ["صبراتہ"],  # Şabrātah
        "2210394": ["تاجوراء"],  # Tājūrā’
        "2219701": ["العجیلات"],  # Al Ajaylat
        "2219936": ["الجمیل"],  # Al Jumayl
        "2210560": ["صرمان"],  # Şurmān
        "12687313": ["مسلاتہ"],  # Msalātah
        "2501152": ["قسنطینہ"],  # Constantine
        "2542715": ["مکناس"],  # Meknes
        "2537763": ["سلا"],  # Salé
        "2558545": ["الحسیمہ", "حسیمہ"],  # Al Hoceïma
        "2542997": ["مراکش شہر"],  # Marrakesh
        "2553604": ["کاسابلانکا"],  # Casablanca
        "2561668": ["اغادیر"],  # Agadir
        "2529013": ["تمارہ"],  # Temara
        "2544248": ["خریبکہ"],  # Khouribga
        "2548880": ["فاس البالی"],  # Fès al Bali
        "2462881": ["العیون"],  # Laayoune
        "53654": ["موگادیشو", "مقدیشو"],  # Mogadishu
        "57289": ["ہرگیسا"],  # Hargeysa
        "63795": ["برائو"],  # Burao
        "65785": ["افجویی"],  # Afgooye
        "63400": ["Cabudwaaq (ابودواک)"],  # Cabudwaaq
        "58831": ["غابیلی"],  # Gebiley
        "12212406": ["بلید ہاوو"],  # Beled Hawo
        "52867": ["قوریولی"],  # Qoryooley
        "56166": ["جلب"],  # Jilib
        "56399": ["جمامہ"],  # Jamaame
        "344979": ["ادیس ابابا", "عدیس ابابا"],  # Addis Ababa
        "2244322": ["طوبیٰ", "توبا"],  # Touba
        "2244802": ["تھیس"],  # Thiès
        "2250805": ["کاولاک"],  # Kaolack
        "2293538": ["آبیجان", "آبیدجان"],  # Abidjan
        "2279755": ["یاموسوکرو"],  # Yamoussoukro
        "2460596": ["بماکو", "باماکو"],  # Bamako
        "2339354": ["ایبادان"],  # Ibadan
        "2331447": ["مایدوگوری"],  # Maiduguri
        "2322911": ["سوکوتو"],  # Sokoto
        "2317765": ["زاریا"],  # Zaria
        "2347470": ["باوچی"],  # Bauchi
        "2334802": ["کاتسینا"],  # Katsina
        "2326016": ["اونیتشا"],  # Onitsha
        "2319133": ["واری"],  # Warri
        "2338900": ["ایفی"],  # Ile-Ife
        "2240449": ["لوانڈا"],  # Luanda
        "2357048": ["اواگادوگو"],  # Ouagadougou
        "2260535": ["برازاویل"],  # Brazzaville
        "2422465": ["کوناکری"],  # Conakry
        "2419533": ["کندیا"],  # Kindia
        "2418362": ["لابے"],  # Labé
        "953781": ["سویٹو", "سوویٹو"],  # Soweto
        "1006984": ["ایسٹ لندن"],  # East London
        "1017780": ["بوکسبرگ"],  # Boksburg
        "954013": ["سوشانگووے"],  # Soshanguve
        "944385": ["ویرینگنگ"],  # Vereeniging
        "940909": ["ویلکوم"],  # Welkom
        "971421": ["Newcastle (نیو کیسل)", "نیوکیسل"],  # Newcastle
        "986822": ["کروگرزڈورپ"],  # Krugersdorp
        "939270": ["وٹبینک"],  # Emalahleni
        "936374": ["روڈیپورٹ"],  # Roodepoort
        "1016670": ["بوٹشا بیلو"],  # Botshabelo
        "1016181": ["بریکپن"],  # Brakpan
        "2274895": ["منروویا"],  # Monrovia
        "2427123": ["اینجامینا", "انجمینا"],  # N'Djamena
        "245785": ["ابشہ"],  # Abéché
        "1070940": ["انتاناناریوو"],  # Antananarivo
        "2440485": ["نیامے"],  # Niamey
        "379251": ["خرطوم بحری"],  # Khartoum North
        "379003": ["العبید"],  # El Obeid
        "371760": ["کوستی"],  # Kosti
        "364103": ["ود مدنی"],  # Wad Medani
        "379303": ["جنینہ"],  # Al-Junaynah
        "367644": ["Sennar (سنار)"],  # Sennar
        "378231": ["عطبرہ"],  # Atbara
        "380129": ["الدویم"],  # Ad Douiem
        "2389853": ["بانگوئی"],  # Bangui
        "425378": ["بوجمبورا"],  # Bujumbura
        "426272": ["گیتیگا"],  # Gitega
        "160196": ["ڈوڈوما"],  # Dodoma
        "2394819": ["کوتونوؤ", "کوٹونو"],  # Cotonou
        "343300": ["اسمارہ"],  # Asmara
        "3352136": ["ونڈہوک", "وینڈ ہوک"],  # Windhoek
        "933773": ["گیبرون"],  # Gaborone
        "935264": ["Saint-Denis (سینٹ ڈینس)"],  # Saint-Denis
        "2473540": ["المرسی"],  # La Marsa
        "2472431": ["بن قردان"],  # Ben Gardane
        "2464960": ["سکرہ"],  # Sukrah
        "2473164": ["سیدی حسین"],  # Sīdī Ḥusayn
        "2467243": ["ساقیۃ الدائر"],  # Sakiet ed Daier
        "11204413": ["المروج"],  # El Mourouj
        "2467242": ["ساقیۃ الزیت"],  # Sakiet ez Zit
        "7870240": ["رواد"],  # Rawad
        "2473626": ["الکرم"],  # Le Kram
        "13132712": ["التضامن"],  # Ettadhamen
        "13132711": ["دوار ہیشر"],  # Douar Hicher
        "921815": ["مامودزو"],  # Mamoudzou
        "241131": ["وکٹوریہ"],  # Victoria
        "934985": ["مبابنے"],  # Mbabane
        "2380817": ["بوکادوم"],  # Bougadoum
        "2380670": ["بوتلمیت"],  # Boutilimitt
        "2376115": ["تمبدغہ"],  # Tembedgha
        "6911696": ["طینطان"],  # Ṭinṭâne
        # Turkey, Iran and Afghanistan.
        "745044": ["استانبول"],  # Istanbul
        "304531": ["مرسین"],  # Mersin
        "738329": ["اسکودار", "اسکدار"],  # Üsküdar
        "315368": ["ارزروم"],  # Erzurum
        "314830": ["غازی انتیپ", "غازی عنتاب"],  # Gaziantep
        "308464": ["قیصریہ"],  # Kayseri
        "6955677": ["چانکایا"],  # Çankaya
        "304922": ["ملاطیہ"],  # Malatya
        "751324": ["باغجیلار"],  # Bağcılar
        "7627067": ["باغچہ لی اولر"],  # Bahçelievler
        "738377": ["عمرانیہ"],  # Umraniye
        "747340": ["اسنلر"],  # Esenler
        "298333": ["شانلی عرفہ"],  # Şanlıurfa
        "740264": ["صامسون"],  # Samsun
        "310859": ["کہرمان مرعش"],  # Kahramanmaraş
        "304827": ["Manisa (مانیسا)"],  # Manisa
        "322165": ["بالق اسیر"],  # Balıkesir
        "745028": ["ازمیت"],  # İzmit
        "305268": ["کوتاہیہ"],  # Kütahya
        "307515": ["قیرشہر"],  # Kırşehir
        "304797": ["ماردین"],  # Mardin
        "742394": ["کوچک چکمہجے"],  # Küçükçekmece
        "10346824": ["نیلوفر"],  # Nilüfer
        "7628420": ["سنجاق تپہ"],  # Sancaktepe
        "7701384": ["قرہ باغلار"],  # Karabağlar
        "320857": ["بورنووا"],  # Bornova
        "8074174": ["مراد پاشا"],  # Muratpaşa
        "6947640": ["بیلیک دوزو"],  # Beylikdüzü
        "324190": ["آلانیا"],  # Alanya
        "308988": ["Karşıyaka (قرشی یاکا)"],  # Karşıyaka
        "306641": ["کوناک"],  # Konak
        "747014": ["گیبزے"],  # Gebze
        "302355": ["ریحانلی"],  # Reyhanlı
        "739634": ["سیلیوری"],  # Silivri
        "320995": ["بودروم"],  # Bodrum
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
        "449504": ["اسلام شہر"],  # Eslamshahr
        "143860": ["شہریار"],  # Shahrīār
        "136256": ["دزفول"],  # Dezful
        "124877": ["مراغہ"],  # Marāgheh
        "140044": ["بروجرد"],  # Borūjerd
        "132892": ["گرگان"],  # Gorgān
        "118063": ["سبزوار"],  # Sabzevar
        "143534": ["آمل"],  # Āmol
        "140463": ["بیرجند"],  # Bīrjand
        "139817": ["بوشہر"],  # Bushehr
        "1160939": ["ایران شہر"],  # Iranshahr
        "116402": ["سمنان"],  # Semnan
        "1113217": ["زابل"],  # Zābol
        "1161724": ["چاہ بہار"],  # Chabahar
        "1147513": ["بگرام"],  # Bagrām
        "1135689": ["کندوز"],  # Kunduz
        "1121381": ["یکولانگ"],  # Bāzār-e Yakāwlang
        "1123004": ["طالقان"],  # Taloqan
        "1131316": ["پغمان"],  # Paghmān
        "1142404": ["اسلام قلعہ"],  # Eslam Qaleh
        "1136863": ["خاش"],  # Khāsh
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
        "1171123": ["منڈی بہاوالدین"],  # Mandi Bahauddin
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
        "1270396": ["ہاوڑا"],  # Howrah
        "1253914": ["اجین"],  # Ujjain
        "1276533": ["بیلگام"],  # Belagavi
        "1253986": ["اودے پور"],  # Udaipur
        "1275198": ["برہم پور"],  # Brahmapur
        "1275701": ["وجے پورہ"],  # Vijayapura
        "1258012": ["Rūdarpur (ردر پور)"],  # Rūdarpur
        "1271976": ["Fyzābād (فیض آباد)"],  # Fyzābād
        "12165956": ["کلاکوریچی"],  # Kallakurichi
        "1274746": ["چندی گڑھ"],  # Chandigarh
        "12501153": ["کنایانور"],  # Kanayannur
        "10581114": ["ججماؤ"],  # Jājmau
        "1256525": ["شلیگوڑی"],  # Siliguri
        "1276058": ["بھٹ پارا"],  # Bhātpāra
        "1258662": ["راما گنڈم"],  # Rāmgundam
        "1273368": ["دوانگیر"],  # Davangere
        "1267480": ["کاٹیہار"],  # Katihar
        "1269935": ["ہوسپیت"],  # Hosapete
        "1344377": ["ہلدیہ"],  # Haldia
        "1259009": ["رائے گنج"],  # Rāiganj
        "1269723": ["مالدہ", "مالدا"],  # Malda
        "1276100": ["بھروچ"],  # Bharūch
        "1263220": ["مدنی پور", "مدناپور"],  # Medinīpur
        "1277508": ["بالور گھاٹ"],  # Bālurghāt
        "1273581": ["داناپور"],  # Dinapore
        "1256639": ["شانتی پور"],  # Shāntipur
        "1277100": ["بیرک پور", "بیراک پور"],  # Bārākpur
        "1276759": ["بشیرہاٹ", "بصیرہاٹ"],  # Basirhat City
        "1272552": ["دیما پور"],  # Dimāpur
        "1277264": ["بانکوڑا", "بانکڑا"],  # Bānkura
        "1268820": ["جورہاٹ", "جورہٹ"],  # Jorhat
        "1259163": ["پرولیا"],  # Puruliya
        "1274220": ["Chikmagalūr (چکمگلور)", "چیکماگلور"],  # Chikmagalūr
        "1254432": ["تنسوکیا"],  # Tinsukia
        "1261669": ["نودویپ"],  # Navadwīp
        "1271883": ["Firozpur (فیروزپور)"],  # Firozpur
        "1269388": ["جلپائی گوڑی"],  # Jalpāiguri
        "1268293": ["کلیانی"],  # Kalyani
        "1264588": ["مڈگاؤں", "مارگاو"],  # Madgaon
        "1266436": ["کوچ بہار"],  # Koch Bihār
        "1277085": ["بارہ مولہ"],  # Bāramūla
        "1255714": ["سوپور"],  # Sopur
        "1275346": ["Bolpur (بول پور)"],  # Bolpur
        "1279003": ["Alīpur Duār (علی پور دوار)"],  # Alīpur Duār
        "1272694": ["دھوبری"],  # Dhubri
        "1253079": ["ورنداون"],  # Vrindāvan
        "1269655": ["ایٹانگر"],  # Itanagar
        "1267758": ["کریم گنج"],  # Karīmganj
        "1271151": ["گوالپاڑہ", "گوالپارا"],  # Goālpāra
        "1262412": ["مرشد آباد"],  # Murshidābād
        # Bangladesh, Nepal, Sri Lanka, the Maldives and Myanmar.
        "1185241": ["ڈھاکا"],  # Dhaka
        "1205733": ["چٹوگرام"],  # Chattogram
        "1336134": ["کاکس بازار", "کوکس بازار"],  # Cox’s Bāzār
        "1336140": ["جیسور"],  # Jessore
        "1185155": ["نارائن گنج"],  # Narayanganj
        "1203891": ["دیناج پور"],  # Dinajpur
        "7483813": ["ناٹور"],  # Natore
        "1185098": ["ٹونگی"],  # Tungi
        "1349452": ["ساوار"],  # Savar
        "1185281": ["باگرہات"],  # Bagerhat
        "1336137": ["باریسال"],  # Barishal
        "11395976": ["Mirpur Model Thana (میرپور ماڈل تھانہ)"],  # Mirpur Model Thana
        "13589478": ["موتی جھیل"],  # Motijheel
        "6545349": ["سید پور"],  # Saidpur
        "1336143": ["پابنا"],  # Pābna
        "1336144": ["ٹانگائل"],  # Tangail
        "1185191": ["کشٹیا"],  # Kushtia
        "1187530": ["Sonārgaon (سنار گاؤں)"],  # Sonārgaon
        "1185111": ["ستکھیرا", "ستخیرا"],  # Sātkhira
        "1185115": ["سراج گنج"],  # Sirajganj
        "1336139": ["رنگامتی"],  # Rangamati
        "1336136": ["بھولا"],  # Bhola
        "1348441": ["مانک گنج"],  # Mānikganj
        "7646711": ["پٹواکھالی"],  # Patuakhali
        "1196292": ["لکشمی پور"],  # Lakshmīpur
        "1185166": ["مولوی بازار"],  # Maulavi Bāzār
        "7683974": ["دھان منڈی"],  # Dhanmondi
        "1282027": ["مالے"],  # Male
        "6611854": ["نیپیداو", "نیپیدو"],  # Nay Pyi Taw
        "1298824": ["رنگون"],  # Yangon
        "1311874": ["منڈالے"],  # Mandalay
        "1295765": ["اکیاب"],  # Sittwe
        "1283240": ["کٹھمنڈو"],  # Kathmandu
        "1238992": ["سری جے وردھنے پورا کوٹے"],  # Sri Jayewardenepura Kotte
        "1226260": ["ٹرنکومالی"],  # Trincomalee
        # The rest of Asia.
        "1701668": ["منیلا"],  # Manila
        "1692192": ["کوئزون سٹی", "کویزون شہر"],  # Quezon City
        "1679432": ["زمبوانگا"],  # Zamboanga
        "1684553": ["ٹیگیٹے"],  # Tagaytay
        "1716771": ["کوتاباتو"],  # Cotabato
        "1701053": ["مراوی"],  # Marawi City
        "1668341": ["تائی پے", "تائپے"],  # Taipei
        "1850147": ["ٹوکیو", "توکیو"],  # Tokyo
        "1853909": ["اوساکا"],  # Osaka
        "1848354": ["یوکوہاما"],  # Yokohama
        "1856057": ["ناگویا"],  # Nagoya
        "1857910": ["کیوتو"],  # Kyoto
        "1833747": ["اولسان"],  # Ulsan
        "1835848": ["سؤل", "سیئول"],  # Seoul
        "2028462": ["اولان باتور"],  # Ulan Bator
        "1526273": ["آستانہ", "نور سلطان"],  # Astana
        "1526384": ["الماتے", "الما آتا"],  # Almaty
        "1518980": ["شمکنت"],  # Shymkent
        "1516905": ["تراز", "طراز"],  # Taraz
        "1519922": ["قیزیلوردا (قزل اوردا)"],  # Kyzylorda
        "1519843": ["رودنی"],  # Rudnyy
        "607610": ["ژاناؤزن"],  # Zhanaozen
        "1525798": ["بالقاش"],  # Balqash
        "1221874": ["دوشنبہ", "دوشنبے"],  # Dushanbe
        "1221194": ["کولاب"],  # Kŭlob
        "1221328": ["خاروغ"],  # Khorugh
        "1221614": ["اشکاشم"],  # Ishqoshim
        "1221714": ["حصار"],  # Hisor
        "1220826": ["فرخار"],  # Farkhor
        "1514883": ["قیراقوم"],  # Qayroqqum
        "1220855": ["وحدت"],  # Vahdat
        "1538311": ["بوستان"],  # Buston
        "1221970": ["دلیان بالا"],  # Dalyoni Bolo
        "1220571": ["شہرستان"],  # Shahriston
        "1221965": ["دنغرہ"],  # Danghara
        "1512979": ["خوقند", "کوکند"],  # Qo‘qon
        "1513243": ["مرغیلان"],  # Marg‘ilon
        "1215957": ["ترمذ"],  # Tirmiz
        "1512296": ["یونس آباد"],  # Yunusobod
        "1513886": ["جیزک"],  # Jizzax
        "1513604": ["خیوہ"],  # Xiva
        "1514230": ["Chilanzar (چیلانزار)"],  # Chilanzar
        "1514257": ["سیرگیلی"],  # Sergeli
        "1514192": ["چوست"],  # Chust
        "1513331": ["قوواسوی"],  # Quvasoy
        "1514382": ["بئش آریق"],  # Beshariq
        "611717": ["تبلیسی", "تفلیس"],  # Tbilisi
        "615532": ["باتومی"],  # Batumi
        "1814906": ["چونگ چنگ"],  # Chongqing
        "1809858": ["گوانگزو"],  # Guangzhou
        "1795565": ["شینزین"],  # Shenzhen
        "1792947": ["تیانجن"],  # Tianjin
        "1814087": ["ڈالیان"],  # Dalian
        "1529102": ["اورومچی"],  # Ürümqi
        "1814870": ["ایوو", "Yiwu (یوو)"],  # Yiwu
        "1566083": ["ہو چی منہ", "ہو چی منہ سٹی"],  # Ho Chi Minh City
        "1642911": ["جکارتا"],  # Jakarta
        "1649378": ["بیکاسی"],  # Bekasi
        "1650357": ["بانڈونگ", "بنڈونگ"],  # Bandung
        "1645524": ["دیپوک"],  # Depok
        "1625084": ["تانگیرانگ"],  # Tangerang
        "1622786": ["مکاسر"],  # Makassar
        "6295587": ["باتام"],  # Batam
        "1631761": ["پکانبارو"],  # Pekanbaru
        "1624917": ["بندر لامپونگ"],  # Bandar Lampung
        "1648473": ["بوگور"],  # Bogor
        "1633419": ["پادانگ"],  # Padang
        "1636722": ["مالانگ"],  # Malang
        "1629001": ["ساماریندا"],  # Samarinda
        "1650527": ["بالکپاپان"],  # Balikpapan
        "1625812": ["سوراکارتا"],  # Surakarta
        "1621177": ["جوگ جکارتا"],  # Yogyakarta
        "1215502": ["بندہ آچے"],  # Banda Aceh
        "8581443": ["جنوبی تانگیرانگ"],  # South Tangerang
        "1627549": ["سیرانگ"],  # Serang
        "1626801": ["سیتوبوندو"],  # Situbondo
        "1609350": ["بینکاک"],  # Bangkok
        "1821306": ["نوم پنہ"],  # Phnom Penh
        "616052": ["ایریوان"],  # Yerevan
        "162183": ["عشق آباد"],  # Ashgabat
        "1219649": ["ترکمان آباد"],  # Türkmenabat
        "1218667": ["مرو"],  # Mary
        "1219762": ["بایرام علی"],  # Bayramaly
        "1218239": ["تیجن"],  # Tejen
        "1219392": ["ماغدانلے"],  # Magdanly
        "162099": ["ابادان"],  # Abadan
        "1218021": ["یولوتین"],  # Yolöten
        "601608": ["کہنہ گرگانج"],  # Köneürgenç
        "161950": ["گوکدپے"],  # Gökdepe
        "161901": ["کاکا"],  # Kaka
        "1218456": ["ساراخس", "سرخس"],  # Sarahs
        "161974": ["برکت"],  # Bereket
        "1734634": ["ایپوہ"],  # Ipoh
        "1735634": ["کوچنگ"],  # Kuching
        "1735106": ["پینانگ"],  # George Town
        "6697380": ["پتراجایا"],  # Putrajaya
        "10063567": ["اسکندر پوتری"],  # Iskandar Puteri
        "1735498": ["سنگئی پیتانی"],  # Sungai Petani
        "1732722": ["پاسر گڈانگ"],  # Pasir Gudang
        "584923": ["سومقاییت"],  # Sumgayit
        "147429": ["نخجوان"],  # Naxçıvan
        "824003": ["باقی خانوف"],  # Bakıxanov
        "1527199": ["توکموک"],  # Tokmok
        "1527513": ["اؤزگن"],  # Uzgen
        "1528182": ["قارا بالتا"],  # Kara-Balta
        "1222662": ["اسفانا"],  # Razzakov
        "1527719": ["قیزیل قیا"],  # Kyzyl-Kyya
        "1528091": ["کارا سو"],  # Kara Suu
        "1538648": ["توکتوگل"],  # Toktogul
        "1820906": ["بندر سری بیگوان"],  # Bandar Seri Begawan
        "1871859": ["پھیانگ یانگ"],  # Pyongyang
        "1819609": ["Kowloon (کولون)", "کاؤلون"],  # Kowloon
        # Europe and Russia.
        "625144": ["منسک", "مینسک"],  # Minsk
        "618426": ["کیشیناو"],  # Chisinau
        "683506": ["بخارسٹ"],  # Bucharest
        "264371": ["ایتھنز"],  # Athens
        "734077": ["تھیسالونیکی"],  # Thessaloníki
        "255683": ["پاتراس"],  # Pátra
        "255274": ["پیرایوس"],  # Piraeus
        "258576": ["لاریسا"],  # Lárisa
        "733840": ["زانتھی"],  # Xánthi
        "735640": ["کوموتینی"],  # Komotiní
        "3067696": ["پراگ"],  # Prague
        "756135": ["وارسا"],  # Warsaw
        "3081368": ["وروتسواف"],  # Wrocław
        "3094802": ["کراکوف"],  # Kraków
        "2618425": ["کوپن ہیگن"],  # Copenhagen
        "2624652": ["آرہوس", "Århus (آرہس)"],  # Århus
        "2615876": ["اوڈنس"],  # Odense
        "2950159": ["برلن"],  # Berlin
        "2925533": ["فرینکفرٹ"],  # Frankfurt am Main
        "2935517": ["ڈورٹمنڈ", "ڈارٹمنڈ"],  # Dortmund
        "2861650": ["نورنبرگ", "نیورمبرگ", "نورمبرگ"],  # Nuremberg
        "2873891": ["Mannheim (مانہایم)", "Mannheim (مانہائیم)"],  # Mannheim
        "2946447": ["بون"],  # Bonn
        "2947416": ["بوخم"],  # Bochum
        "2886242": ["کولن"],  # Köln
        "2911298": ["ہامبرگ", "ہمبورگ"],  # Hamburg
        "2825297": ["اسٹٹگارٹ", "اشٹوٹگارٹ"],  # Stuttgart
        "2928810": ["ایسن"],  # Essen
        "2910831": ["ہینوور", "ہانوور"],  # Hannover
        "2879139": ["لیپزگ", "لائپزگ"],  # Leipzig
        "2954172": ["اوگسبورگ"],  # Augsburg
        "2809346": ["ویزباڈن", "وایزباڈن"],  # Wiesbaden
        "2892794": ["کارلسروئے", "کارلزروے"],  # Karlsruhe
        "3247449": ["آخن"],  # Aachen
        "2907911": ["ہائیڈلبرگ"],  # Heidelberg
        "2944388": ["بریمین"],  # Bremen
        "2921466": ["گلیزن کیرچن"],  # Gelsenkirchen
        "2761369": ["ویانا"],  # Vienna
        "2772400": ["لینتس", "لینتز"],  # Linz
        "2267057": ["لزبن"],  # Lisbon
        "792680": ["بلغراد", "بلگریڈ"],  # Belgrade
        "787657": ["نیش"],  # Niš
        "787595": ["نووی پازار"],  # Novi Pazar
        "787487": ["اوہرید"],  # Ohrid
        "785842": ["سکوپیے"],  # Skopje
        "786735": ["پریلیپ"],  # Prilep
        "785082": ["تیتووو"],  # Tetovo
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
        "2652221": ["کوونٹری", "کووینٹری"],  # Coventry
        "2651347": ["ڈربی"],  # Derby
        "2640354": ["پیٹربرو", "پیٹربورو", "پیٹربرا"],  # Peterborough
        "2646458": ["ہڈرزفیلڈ", "ہودرزفیلڈ"],  # Huddersfield
        "2642607": ["مڈلزبرو", "مڈلزبرا"],  # Middlesbrough
        "2633691": ["وولورہیمپٹن"],  # Wolverhampton
        "2640729": ["اوکسفرڈ", "آکسفورڈ"],  # Oxford
        "2655984": ["بیلفاسٹ"],  # Belfast
        "2641673": ["نیو کیسل", "نیوکاسل", "نیو کاسل", "نیوکاسل اپون ٹائن", "نیوکاسل اپون ٹائین"],  # Newcastle upon Tyne
        "2639577": ["ریڈنگ"],  # Reading
        "2634677": ["واٹفورڈ"],  # Watford
        "2650225": ["ایڈنبرگ"],  # Edinburgh
        "2655613": ["برکن ہیڈ"],  # Birkenhead
        "2645425": ["کنگسٹن اپون ہل"],  # Kingston upon Hull
        "2636432": ["سوانزی"],  # Swansea
        "2637433": ["ساؤتھ اینڈ آن سی"],  # Southend-on-Sea
        "2637487": ["ساؤتھمپٹن"],  # Southampton
        "2636841": ["اسٹوک آن ٹرینٹ", "سٹوک آن ٹرینٹ"],  # Stoke-on-Trent
        "2642465": ["ملٹن کینز"],  # Milton Keynes
        "2641430": ["نارتھمپٹن"],  # Northampton
        "2656333": ["بارکنگ"],  # Barking
        "2639996": ["پورٹسماؤتھ"],  # Portsmouth
        "2651817": ["کروئیڈن", "کروئڈن", "کرائیڈن"],  # Croydon
        "2634853": ["والسال"],  # Walsall
        "2636531": ["سنڈرلینڈ"],  # Sunderland
        "2646277": ["الفورڈ", "ایلفورد"],  # Ilford
        "2633352": ["یارک"],  # York
        "2654264": ["Burnley (برنلے)", "Burnley (برنلی)"],  # Burnley
        "2647425": ["ہیرو"],  # Harrow
        "2653941": ["کیمبرج"],  # Cambridge
        "2655459": ["بلیک پول"],  # Blackpool
        "2636882": ["اسٹاک پورٹ"],  # Stockport
        "2646914": ["ہائی ویکمب"],  # High Wycombe
        "2634910": ["ویک فیلڈ"],  # Wakefield
        "2634838": ["والتھم اسٹو", "والتھم سٹو"],  # Walthamstow
        "2656046": ["بیڈفورڈ"],  # Bedford
        "2639272": ["روچڈیل"],  # Rochdale
        "2634549": ["ویمبلی"],  # Wembley
        "2647632": ["ہیلی فیکس"],  # Halifax
        "2637490": ["ساؤتھال"],  # Southall
        "2656719": ["ایلسبری"],  # Aylesbury
        "2646517": ["ہاؤنسلو"],  # Hounslow
        "2654187": ["بری"],  # Bury
        "2651286": ["ڈیوزبری"],  # Dewsbury
        "2645889": ["کیتھلے"],  # Keighley
        "2641810": ["نیلسن"],  # Nelson
        "2654789": ["برینٹ"],  # Brent
        "2747891": ["روٹرڈیم", "راٹرڈیم", "روٹرڈم"],  # Rotterdam
        "2747373": ["دی ہیگ", "ہیگ"],  # The Hague
        "2759794": ["ایمسٹرڈم"],  # Amsterdam
        "2745912": ["یوٹریچٹ"],  # Utrecht
        "2756253": ["آئندھوون"],  # Eindhoven
        "3173435": ["میلان"],  # Milan
        "3165524": ["تورینو", "ٹورین"],  # Turin
        "3176219": ["جینوا", "جینووا"],  # Genoa
        "3181928": ["Bologna (بولونیا)"],  # Bologna
        "3181554": ["بریشیا"],  # Brescia
        "3164603": ["وینس"],  # Venice
        "3172394": ["نیپلز"],  # Naples
        "3182351": ["باری"],  # Bari
        "2525068": ["کاتانیا"],  # Catania
        "3117735": ["میڈرڈ"],  # Madrid
        "2514256": ["مالاگا"],  # Málaga
        "3104324": ["سرقسطہ"],  # Zaragoza
        "2513416": ["مرسیہ"],  # Murcia
        "6362987": ["سبتہ"],  # Ceuta
        "3128760": ["بارسلونا"],  # Barcelona
        "2510911": ["سیویل"],  # Sevilla
        "2512989": ["پالما"],  # Palma
        "6544100": ["ایکسامپل"],  # Eixample
        "706483": ["خارکیف"],  # Kharkiv
        "703448": ["کیئف"],  # Kyiv
        "698740": ["اوڈیسا", "اودیسہ"],  # Odesa
        "709930": ["دنیپرو"],  # Dnipro
        "3054643": ["بڈاپسٹ"],  # Budapest
        "1496747": ["نووسیبرسک"],  # Novosibirsk
        "1486209": ["یاکاترنبرگ"],  # Yekaterinburg
        "551487": ["کازان"],  # Kazan
        "479561": ["اوفا"],  # Ufa
        "472045": ["ورونیژ"],  # Voronezh
        "542420": ["کراسنوڈار"],  # Krasnodar
        "532096": ["مخاچ قلعہ"],  # Makhachkala
        "566532": ["دربند"],  # Derbent
        "482283": ["تولیاتی"],  # Tolyatti
        "2673730": ["اسٹاک ہوم"],  # Stockholm
        "2711537": ["گوٹنبرگ"],  # Gothenburg
        "2666199": ["اپسالا", "اپسالہ"],  # Uppsala
        "2706767": ["ہیلسنگبوری", "ہیلسنگبورگ"],  # Helsingborg
        "2995469": ["مارسئی"],  # Marseille
        "2996944": ["لیوں"],  # Lyon
        "2972315": ["ٹولوز"],  # Toulouse
        "2990969": ["نانت"],  # Nantes
        "2973783": ["اسٹراسبرگ", "اسٹراسبورگ", "سٹراسبرگ", "اسٹراس برک"],  # Strasbourg
        "2991214": ["میلوز"],  # Mulhouse
        "2992090": ["مونتریویل"],  # Montreuil
        "2980291": ["ساں-ایتین"],  # Saint-Étienne
        "2982681": ["روبی"],  # Roubaix
        "3022530": ["کریتیل"],  # Créteil
        "3191281": ["سراجیوو"],  # Sarajevo
        "3188582": ["توزلا"],  # Tuzla
        "3199145": ["الیدجا"],  # Ilidža
        "3196079": ["لوکاواس"],  # Lukavac
        "3203099": ["بوگوئنو"],  # Bugojno
        "3202822": ["کازن"],  # Cazin
        "3187609": ["ویسوکو"],  # Visoko
        "3337476": ["کونیس"],  # Konjic
        "3199744": ["گراداچس"],  # Gradačac
        "3203653": ["بوسانسکا کروپا"],  # Bosanska Krupa
        "3186886": ["زگریب"],  # Zagreb
        "658225": ["ہیلسنکی"],  # Helsinki
        "660158": ["ایسپو"],  # Espoo
        "632453": ["وانتا"],  # Vantaa
        "786714": ["پرسٹینا", "پریسٹینا", "پرشتینہ"],  # Pristina
        "785238": ["سووا ریکا"],  # Suva Reka
        "790701": ["دریناس"],  # Glogovac
        "791580": ["دیچان"],  # Deçan
        "784372": ["ویتینا"],  # Vitina
        "789996": ["استوگ"],  # Istok
        "785485": ["شتی می"],  # Shtime
        "786950": ["پوڈوئیوو", "پودوجیوو"],  # Podujeva
        "791122": ["دراگاش"],  # Dragash
        "784097": ["ووشتری"],  # Vushtrri
        "787456": ["راہووک"],  # Orahovac
        "783770": ["زوچان"],  # Zvečan
        "789228": ["کوسوو پولیے"],  # Kosovo Polje
        "2803138": ["انٹورپ"],  # Antwerp
        "2797656": ["گینٹ"],  # Gent
        "2792413": ["لیئج"],  # Liège
        "2803201": ["آندرلیخت"],  # Anderlecht
        "2787149": ["سخاربیک"],  # Schaerbeek
        "2791018": ["سینت یانس مولنبیک"],  # Molenbeek-Saint-Jean
        "3060972": ["براتیسلاوا"],  # Bratislava
        "2657896": ["زیورچ"],  # Zürich
        "2661604": ["باسل"],  # Basel
        "588409": ["ٹالن", "تالن"],  # Tallinn
        "2965140": ["کارک"],  # Cork
        "2962943": ["لیمرک"],  # Limerick
        "2964180": ["گالوے"],  # Galway
        "146268": ["نکوسیا"],  # Nicosia
        "146286": ["مورفو"],  # Mórfou
        "2993458": ["موناکو"],  # Monaco
        "3041563": ["انڈورا لا ویلا"],  # Andorra la Vella
        "3042030": ["واڈوز", "فادوتس"],  # Vaduz
        "593116": ["ویلنیوس"],  # Vilnius
        "3133880": ["تھرونہائم", "ٹرونڈہائم"],  # Trondheim
        "3185638": ["فیوشا کرویہ"],  # Fushë-Krujë
        "3184518": ["پاٹوس"],  # Patos
        # America, Australia and the Pacific.
        "4140963": ["واشنگٹن ڈی سی"],  # Washington
        "5110302": ["بروکلن", "بروکلین"],  # Brooklyn
        "5133273": ["کوئینز"],  # Queens
        "5125771": ["مینہیٹن"],  # Manhattan
        "5110266": ["برونکس"],  # The Bronx
        "5128581": ["نیو یارک"],  # New York City
        "5368361": ["لاس اینجلز"],  # Los Angeles
        "4699066": ["ہوسٹن"],  # Houston
        "4560349": ["فلاڈلفیا"],  # Philadelphia
        "4726206": ["سان انتونیو"],  # San Antonio
        "5391811": ["سان ڈیاگو"],  # San Diego
        "4684888": ["ڈلاس"],  # Dallas
        "4460243": ["شارلٹ"],  # Charlotte
        "5809844": ["سیاٹل"],  # Seattle
        "4644585": ["نیش ول"],  # Nashville
        "5746545": ["پورٹ لینڈ", "پورٹلینڈ"],  # Portland
        "4990729": ["ڈیٹرائیٹ"],  # Detroit
        "4299276": ["لوئی ویل"],  # Louisville
        "5454711": ["البوکرکی"],  # Albuquerque
        "5389489": ["سکرامنٹو، کیلی فورنیا (سیکرامنٹو)"],  # Sacramento
        "4180439": ["ایٹلانٹا"],  # Atlanta
        "5139568": ["سٹیٹن آئی لینڈ", "اسٹیٹن آئی لینڈ", "سٹیٹن جزیرہ"],  # Staten Island
        "5417598": ["کولوراڈو سپرنگس"],  # Colorado Springs
        "4174757": ["ٹمپا"],  # Tampa
        "4553433": ["تالسا"],  # Tulsa
        "4335045": ["نیو اورلینز"],  # New Orleans
        "4297999": ["لیکسنگٹن"],  # Lexington-Fayette
        "5399020": ["اسٹاکٹن", "سٹاکٹن"],  # Stockton
        "5099836": ["جرسی سٹی"],  # Jersey City
        "4990510": ["ڈیئربورن"],  # Dearborn
        "5308655": ["فوئینکس"],  # Phoenix
        "4691930": ["فورٹ وورتھ"],  # Fort Worth
        "4951305": ["ساؤتھ بوسٹن"],  # South Boston
        "5387877": ["ریورسائیڈ"],  # Riverside
        "5336899": ["چولا وسٹا"],  # Chula Vista
        "6077243": ["مونٹریال", "مانٹریال"],  # Montréal
        "6159905": ["سرے"],  # Surrey
        "6167865": ["ٹورنٹو"],  # Toronto
        "5913490": ["کیلگیری"],  # Calgary
        "6075357": ["مسی ساگا", "مسیساگا"],  # Mississauga
        "5907364": ["بریمپٹن"],  # Brampton
        "6325494": ["کیوبیک سٹی"],  # Québec
        "6050610": ["لاویل", "لاوال"],  # Laval
        "5950268": ["ایٹوبیکو"],  # Etobicoke
        "3530597": ["میکسیکو شہر", "میکسیکو سٹی"],  # Mexico City
        "3998655": ["León de los Aldama (لیون)"],  # León de los Aldama
        "2158177": ["میلبورن", "ملبورن"],  # Melbourne
        "2078025": ["ایڈیلیڈ"],  # Adelaide
        "2165087": ["گولڈ کوسٹ"],  # Gold Coast
        "8310663": ["سینٹرل کوسٹ"],  # Central Coast
        "3448439": ["ساؤ پاؤلو"],  # São Paulo
        "3451190": ["ریو ڈی جنیرو", "ریو ڈی جینیرو"],  # Rio de Janeiro
        "3469058": ["برازیلیا"],  # Brasília
        "3688689": ["بوگوٹا"],  # Bogotá
        "3871336": ["سینٹیاگو", "سانتیاگو"],  # Santiago
        "3646738": ["کراکس"],  # Caracas
        "3652462": ["کوئٹو"],  # Quito
        "3492908": ["سانتو دومنگو"],  # Santo Domingo
        "3441575": ["مونٹیویڈیو"],  # Montevideo
        "3598132": ["گوئٹے مالا شہر", "گوئٹے مالا سٹی", "گواتیمالا شہر"],  # Guatemala City
        "3489854": ["کنگسٹن"],  # Kingston
        "4568127": ["سان جوآن"],  # San Juan
        "3703443": ["پاناما سٹی", "پاناما شہر"],  # Panama City
        "3621849": ["سان ہوزے", "سان خوسے"],  # San José
        "3374036": ["برج ٹاؤن"],  # Bridgetown
        "2108502": ["Honiara (ہونیارا)"],  # Honiara
        "3576022": ["سینٹ جانز", "سینٹ جونز"],  # Saint John’s
        "2110257": ["تاراوا"],  # Tarawa
        "2135171": ["پورٹ ولا"],  # Port-Vila
        "2113779": ["ماجورو"],  # Majuro
        "4032402": ["Nuku‘alofa (نوکوالوفا)"],  # Nuku‘alofa
        "3579925": ["سینٹ جارجز"],  # Saint George's
        "2081986": ["پالیکیر"],  # Palikir
        "2110394": ["فونافوتی"],  # Funafuti
        "2187404": ["Manukau City (مانوکاؤ سٹی)"],  # Manukau City
        "3575551": ["باسیٹرے"],  # Basseterre
        "8063361": ["نگئولمود"],  # Ngerulmud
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
