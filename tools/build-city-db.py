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
        "617638": "اورہی",  # Orhei: GeoNames had اورھیئ
        "1256828": "سیوندھا",  # Seondha: GeoNames had سیوندہا
        "1256854": "سیندھوا",  # Sendhwa: GeoNames had سیندہوا
        "1256949": "سوائی مادھوپور",  # Sawai Madhopur: GeoNames had مادہوپور
        "1276265": "بھینسدیہی",  # Bhainsdehi: GeoNames had بہاینسدیہی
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
        # From here on: names of 22 December 2026, by the title of the city's, its district's or its station's article on Urdu
        # Wikipedia, the number of articles there that write the name, the city's name in the app's Hindi, Arabic, Persian or
        # Bengali file, the same word as the list writes it elsewhere, and the usual name as the writer knew it before looking
        # anything up. Most rest on two of these or more, some seventy on one, fifteen of them on the last alone: names made of
        # known words (مصطفی آباد), and seven far from Pakistan with a letter plainly wrong or missing. Where two spellings
        # are in use this is the more usual one. A native reader has not been over them.
        # Another place's name, or another word altogether.
        "1275812": "بھج",  # Bhuj: GeoNames had بھوجپور, Bhojpur
        "1269217": "جاورہ",  # Jaora: GeoNames had جوڑا, "a pair"
        "1279307": "افضل گڑھ",  # Afzalgarh: GeoNames had افضال گڑھ, Afzaal for Afzal
        "8223971": "کاتومنارکویل",  # Kattumannarkoil: GeoNames had کاتومنارکویل تعقلہ, its taluk
        "1259110": "قادیان",  # Qadian: GeoNames had قادیان دار الامان, with a title after it
        "1278539": "انور",  # Annur: GeoNames had انور تعقلہ, its taluk
        "1278808": "آمیٹ",  # Amet: GeoNames had امیت, Amit, a man's name
        "1259784": "فیک",  # Phek: GeoNames had پھینک, "throw"
        "585152": "شمکیر",  # Shamkhir: GeoNames had شامخور, its Soviet name
        "584954": "سیاہ زن",  # Siyazan: GeoNames had کیزیل برون, its older name, Qizilburun
        "147105": "شوشا",  # Shusha: GeoNames had سوسا, Susa
        "289962": "الخور",  # Al Khawr: GeoNames had الخور و الدخیرہ, the municipality
        "148340": "بیلہ سوار",  # Pushkino: GeoNames had پوشکینو, its Soviet name
        "72968": "مأرب",  # Ma'rib: GeoNames had معرب, "Arabicised"
        "2501152": "قسنطینہ",  # Constantine: GeoNames had قسطنطینہ, Constantinople
        "680963": "کونستانتسا",  # Constanţa: GeoNames had قسطنطینہ, Constantinople as well
        "705812": "کروپیونیتسکی",  # Kropyvnytskyi: GeoNames had کیرووہراد, its name until 2016
        "2317397": "باندوندو",  # Bandundu Province: GeoNames had باندوندو صوبہ, the province
        "1563926": "ترا وینہ",  # Trà Vinh: GeoNames had تھان فو ترا وِنہ, with Vietnamese's word for "city" before it
        "5784607": "ویسٹ ویلی سٹی، یوٹاہ",  # West Valley City: GeoNames had چیسٹرفیلڈ، یوٹاہ, Chesterfield, in it
        "3840300": "پریسیڈینسیا روکے سانس پینیا",  # Presidencia Roque Sáenz Peña: GeoNames had صدارت روکے ساینز پنیا, "presidency" for its first word
        "2977921": "سینٹ-نازیر",  # Saint-Nazaire: GeoNames had سینٹ-نظارے, "views"
        "2636177": "ٹانٹن",  # Taunton: GeoNames had ولٹن، سومرسیٹ, Wilton, by it
        "5325423": "ازوسا، کیلیفورنیا",  # Azusa: GeoNames had گلیڈسٹون، کیلیفورنیا, Gladstone, in it
        "2651048": "ڈوور",  # Dover: GeoNames had آبنائے ڈوور, the Strait of Dover
        "3174051": "مانتووا",  # Mantua: GeoNames had صوبہ مانتووا, the province
        "4514746": "ہیوبر ہائٹس، اوہائیو",  # Huber Heights: GeoNames had وین ٹاؤن شپ، مونٹگمری کاؤنٹی، اوہائیو, Wayne Township
        "4940764": "جمیکا پلین",  # Jamaica Plain: GeoNames had جمیکا پلائیں, "let them drink" for its second word
        "2639563": "ریڈکار",  # Redcar: GeoNames had ویسٹ فیلڈ، ریڈکار, Westfield, in it
        "5293996": "ایل میراج",  # El Mirage: GeoNames had ال معراج, the Prophet's Ascension
        "4839222": "ناگاٹک، کنیکٹیکٹ",  # Naugatuck: GeoNames had یونین سٹی، کنیکٹیکٹ, Union City, in it
        "585379": "حاجی زین العابدین",  # Haji Zeynalabdin: GeoNames had ہاکی زین العابدین, Hockey Zeynalabdin
        "295365": "دالیۃ الکرمل",  # Daliyat al Karmel: GeoNames had کرمل شہر, Carmel City, a council that is no more
        "1061912": "ماینتیرانو",  # Maintirano: GeoNames had میں ٹرانو, "in", with the rest of its name
        "5397664": "ساؤتھ لیک تاہو",  # South Lake Tahoe: GeoNames had ساوتھ شور لیک تاہو, South Shore Lake Tahoe
        "2634617": "ویڈنسبری",  # Wednesbury: GeoNames had چرچ ہل، ویسٹ مڈلینڈز, Church Hill, in it
        "2065594": "ماؤنٹ اسا",  # Mount Isa: GeoNames had ماؤنٹ عیسیٰ, the Prophet Jesus's name
        "3029706": "بری-سور-مارن",  # Bry-sur-Marne: GeoNames had برے-سر-مرنے, "bad", "head" and "dying"
        "2981512": "سینٹ-اویرتیں",  # Saint-Avertin: GeoNames had سینٹ-عورتیں, "women"
        "6156102": "سٹائن باک، مانیٹوبا",  # Steinbach: GeoNames had سٹین بیچ، مانیٹوبا, a "beach"
        "4574989": "کلیمسن، جنوبی کیرولائنا",  # Clemson: GeoNames had کالہون، جنوبی کیرولائنا, Calhoun, in it
        "2978100": "سینٹ-ماکسیمن-لا-سین-بوم",  # Saint-Maximin-la-Sainte-Baume: GeoNames had سینٹ-شمن-لا-سین-بومے, a shaman
        # Pakistan's cities, misspelt: nobody who typed the city's own name found it.
        "1163198": "تورڈھیر",  # Tordher: GeoNames had توردھر
        "1169027": "میرپور",  # New Mirpur City: GeoNames had نیا میرپر شہر
        "1179790": "ڈنگہ",  # Dinga: GeoNames had ڈینگا
        "1167031": "رتوڈیرو",  # Ratodero: GeoNames had رتودیرو
        "1163021": "اوباڑو",  # Ubauro: GeoNames had اباؤرو
        "1169334": "نارنگ منڈی",  # Narang Mandi: GeoNames had نارنگ
        "1167821": "پشین",  # Pishin: GeoNames had پشی
        "1184075": "بدوملہی",  # Baddomalhi: GeoNames had بادومالہی
        "1386114": "کھائیگلہ",  # Khai Gala: GeoNames had کھائیگلا
        # Pakistan's cities that GeoNames has no Urdu name for, in the list's order. Twenty are left without one: a row that is
        # not where the town is, a second row for a town that has its name, or no Urdu spelling to go by (CityNamesBundleTest).
        "1171305": "ملیر کینٹ",  # Malir Cantonment
        "1165569": "شاہ کوٹ",  # Shahkot
        "1172657": "کنری",  # Kunri
        "1179837": "ڈگری",  # Digri
        "1165108": "شکارپور",  # Shikarpur
        "1164045": "تلہار",  # Talhar
        "1167648": "قادر پور راں",  # Qadirpur Ran
        "1180752": "داجل",  # Dajal
        "12524485": "حب",  # Hub
        "8986037": "دھیرکوٹ",  # Dhirkot
        "1174376": "گڑھی خیرو",  # Garhi Khairo
        "1162004": "خیرپور میرس",  # Khairpur Mir's
        "1163967": "ٹنڈو آدم",  # Tando Adam
        "1176241": "جام پور",  # Jampur
        "1173491": "کوہاٹ",  # Kohat
        "1172035": "لیہ",  # Layyah
        "1164970": "شجاع آباد",  # Shujaabad
        "1179406": "ایمن آباد",  # Eminabad
        "1177073": "ہارون آباد",  # Harunabad
        "1176368": "جلالپور جٹاں",  # Jalalpur Jattan
        "1171965": "لودھراں",  # Lodhran
        "1170013": "مورو",  # Moro
        "1174167": "خان پور",  # Khanpur
        "1184249": "اٹک",  # Attock City
        "1170989": "مانجھند",  # Manjhand
        "1170486": "میاں چنوں",  # Mian Channun
        "1182815": "بھکر",  # Bhakkar
        "1169278": "نارووال",  # Narowal
        "1171123": "منڈی بہاؤالدین",  # Mandi Bahauddin
        "1170425": "میانوالی",  # Mianwali
        "1180374": "دوڑ",  # Daur
        "1180436": "ڈسکہ",  # Daska Kalan
        "1165388": "شکر گڑھ",  # Shakargarh
        "1168555": "پاکپتن",  # Pakpattan
        "1163272": "ٹوبہ ٹیک سنگھ",  # Toba Tek Singh
        "1176997": "حویلی لکھا",  # Haveli Lakha
        "1165638": "شہداد کوٹ",  # Shahdad Kot
        "1181439": "چارسدہ",  # Charsadda
        "1178456": "گھوٹکی",  # Ghotki
        "1184055": "بدین",  # Badin
        "1163724": "تونسہ شریف",  # Taunsa
        "1182829": "پھول نگر",  # Phool Nagar
        "1163952": "ٹنڈو محمد خان",  # Tando Muhammad Khan
        "1176022": "جوہر آباد",  # Jauharabad
        "1162813": "وہاڑی",  # Vihari
        "1181163": "چیچہ وطنی",  # Chichawatni
        "1397479": "ڈیرہ مراد جمالی",  # Dera Murad Jamali
        "1173378": "کوٹ ادو",  # Kot Addu
        "1166146": "سانگلہ ہل",  # Sangla Hill
        "1173687": "خوشاب",  # Khushāb
        "1168412": "پنو عاقل",  # Pano Aqil
        "1165744": "شبقدر",  # Shabqadar
        "1181636": "چکوال",  # Chakwal
        "1170157": "ماڈل ٹاؤن",  # Model Town
        "1167534": "قبو سعید خان",  # Qubo Saeed Khan
        "1175021": "کندھ کوٹ",  # Kandhkot
        "1164216": "صوابی",  # Swabi
        "1173692": "کھرڑیانوالہ",  # Khurarianwala
        "11179544": "ڈہرکی",  # Daharki
        "1163414": "ٹھل",  # Thul
        "11124382": "نوشہرہ",  # Nowshera Kalan
        "1179223": "فورٹ عباس",  # Fort Abbas
        "1179331": "فتح جنگ",  # Fatehjang
        "11535259": "الہ آباد",  # Alahabad
        "1173920": "کھیوڑہ",  # Khewra
        "1164069": "تلہ گنگ",  # Talagang
        "1175453": "کاہنہ نو",  # Kahna Nau
        "1162275": "ظاہر پیر",  # Zahir Pir
        "1176800": "حجرہ شاہ مقیم",  # Hujra Shah Muqim
        "1168633": "پہاڑپور",  # Paharpur
        "1163224": "ٹوپی",  # Topi
        "1170294": "میرپور ماتھیلو",  # Mirpur Mathelo
        "1183090": "بٹ خیلہ",  # Bat Khela
        "1166381": "سکرنڈ",  # Sakrand
        "1167507": "ربوہ",  # Rabwah
        "1175446": "کہروڑ پکا",  # Kahror Pakka
        "1180983": "فاروق آباد",  # Chuhar Kana
        "1170398": "منچن آباد",  # Minchinabad
        "1170951": "مانسہرہ",  # Mansehra
        "1183224": "بصیر پور",  # Basirpur
        "1162868": "اوستہ محمد",  # Usta Muhammad
        "1168015": "پنڈی گھیب",  # Pindi Gheb
        "1168166": "پھالیہ",  # Phalia
        "1166164": "سانگھڑ",  # Sanghar
        "1179346": "فاروقہ",  # Faruka
        "1177107": "ہری پور",  # Haripur
        "1161991": "پیر جو گوٹھ",  # Pir Jo Goth
        "1168680": "پبی",  # Pabbi
        "1167669": "قبولہ",  # Qabula
        "1167873": "پیر محل",  # Pir Mahal
        "1170219": "مٹھی",  # Mithi
        "1172964": "کوٹ مومن",  # Kot Mumin
        "1167380": "راجن پور",  # Rajanpur
        "1162105": "ژوب",  # Zhob
        "1176445": "جہانیاں",  # Jahanian
        "1168749": "نوشکی",  # Nushki
        "1176035": "جتوئی",  # Jatoi Shimali
        "1169620": "مصطفی آباد",  # Mustafabad
        "1340665": "کامرہ",  # Kamra
        "1174984": "کنگن پور",  # Kanganpur
        "1171757": "مچھ",  # Mach
        "1175010": "کنڈیارو",  # Kandiaro
        "1179305": "فتح پور",  # Fatehpur
        "1164419": "سکھیکی منڈی",  # Sukheke Mandi
        "1184569": "امان گڑھ",  # Amangarh
        "1179450": "دنیا پور",  # Dunyapur
        "1162500": "واشک",  # Washuk
        "1169145": "نوشہرہ ورکاں",  # Naushahra Virkan
        "1181910": "چک",  # Chak
        "1172488": "لدھے والا وڑائچ",  # Ladhewala Waraich
        "1174301": "کھلابٹ",  # Khalabat
        "1357699": "باڈہ",  # New Badah
        "1163905": "ٹانک",  # Tank
        "1171868": "لورالائی",  # Loralai
        "1172339": "لکی مروت",  # Lakki
        "1177203": "ہنگو",  # Hangu
        "1448637": "رسالپور",  # Risalpur Cantonment
        "1163927": "تنگی",  # Tangi
        "1174217": "خانقاہ ڈوگراں",  # Khangah Dogran
        "1162855": "اتمانزئی",  # Utmanzai
        "1162261": "زیدہ",  # Zaida
        "1174653": "کشمور",  # Kashmor
        "1184655": "علی پور",  # Alipur
        "1183992": "باغ",  # Bāgh
        "1169187": "نوڈیرو",  # Naudero
        "1412008": "سیٹھارجہ",  # Setharja Old
        "1165260": "شرقپور شریف",  # Sharqpur Sharif
        "1179423": "درشخیلہ",  # Dursh Khela
        "1174355": "خیرپور ٹامیوالی",  # Khairpur Tamewah
        "1174062": "خاران",  # Kharan
        "1162572": "واربرٹن",  # Chak Five Hundred Seventy-five
        "1168889": "نوکنڈی",  # Nok Kundi
        "1341204": "نوشہرہ کینٹ",  # Nowshera Cantonment
        "1170584": "میہڑ",  # Mehar
        "1174344": "خیرپور ناتھن شاہ",  # Khairpur Nathan Shah
        "1168036": "پنڈ دادن خان",  # Pind Dadan Khan
        "1179757": "دیر",  # Upper Dir
        "1178560": "غوث پور",  # Ghauspur
        "1184752": "اکوڑہ خٹک",  # Akora Khattak
        "1175180": "کلورکوٹ",  # Kalur Kot
        "1182998": "بیلہ",  # Bela
        "1164076": "تھل",  # Thal
        "1178841": "گڑھ مہاراجہ",  # Garh Maharaja
        "1176444": "جہانیاں شاہ",  # Jahanian Shah
        "1170706": "مستونگ",  # Mastung
        "1171006": "منہالہ",  # Manhala
        "1171165": "مانانوالہ",  # Mananwala
        "1164064": "تلمبہ",  # Talamba
        "1175870": "جھاوریاں",  # Jhawarian
        "1169254": "نصیر آباد",  # Nasirabad
        "1182637": "بھمبر",  # Bhimber
        "1164716": "سیتا روڈ",  # Sita Road
        "1176470": "جگلوٹ",  # Jaglot
        "1181352": "چونڈہ",  # Chawinda
        "1175296": "قلات",  # Kalat
        "1180419": "داؤد خیل",  # Daud Khel
        "1170222": "مٹھہ ٹوانہ",  # Mitha Tiwana
        "1174720": "کروڑ لعل عیسن",  # Karor
        "1173302": "کوٹ ڈیجی",  # Kot Diji
        "1175712": "جیوانی",  # Jiwani
        "1170436": "میاں صاحب",  # Mian Sahib
        "1356491": "احمد پور سیال",  # Ahmadpur Sial
        "1172779": "کلاچی",  # Kulachi
        "1168544": "پلندری",  # Pallandri
        "1172888": "کوٹ سمابہ",  # Kot Samaba
        "1174171": "خان پور مہر",  # Khanpur Mahar
        "1176889": "ہنگورجا",  # Hingorja
        "1169367": "نوکوٹ",  # Naukot
        "1172595": "کری دولال",  # Kuri Dulal
        "1182688": "بھون",  # Bhaun
        "11467709": "چکسواری",  # Chaksawari
        "1173025": "کوٹلی لوہاراں",  # Kotli Loharan
        "1165507": "شاہ پور چاکر",  # Shahpur Chakar
        "1181022": "چھور",  # Chhor
        "7091688": "اوگی",  # Oghi
        "1168652": "پڈ عیدن",  # Pad Idan
        "1172059": "لاوہ",  # Lawa
        "1164245": "سرخ پور",  # Surkhpur
        "1412851": "سوک کلاں",  # Sook Kalan
        "1179902": "ڈھورو نارو",  # Dhoro Naro
        "1174211": "خان گڑھ",  # Khangarh
        "1166066": "سرائے نورنگ",  # Sarai Naurang
        "1178587": "گھارو",  # Gharo
        "1346926": "پاکستان ایمپلائز کوآپریٹو ہاؤسنگ سوسائٹی",  # Pakistan Employees Cooperative Housing Society
        "1175762": "جھول",  # Jhol
        "1182607": "بھٹ شاہ",  # Bhit Shah
        "1170677": "مٹیاری",  # Matiari
        "1162589": "وارہ",  # Warah
        "1108161": "چوہڑ جمالی",  # Chuhar Jamali
        "1172513": "لاچی",  # Lachi
        "9969716": "تفتان",  # Taftan
        "1176218": "جنڈ",  # Jand
        "1180295": "ڈیرہ بگٹی",  # Dera Bugti
        "1163595": "ٹھارو شاہ",  # Tharu Shah
        "1169143": "نوشہرو فیروز",  # Naushahro Firoz
        "1184644": "علی پور",  # Alipur
        "1184020": "بفہ",  # Baffa
        "1179185": "گڈانی",  # Gadani
        "1182577": "بھوپالوالہ",  # Bhopalwala
        "1180825": "ڈھاڈر",  # Dadhar
        "1182775": "بھان سعید آباد",  # Bhan
        "1167501": "رادھن",  # Goth Radhan
        "1386329": "اسلام گڑھ",  # Islamgarh
        "1162862": "اوتھل",  # Uthal
        "1175283": "کالیکے منڈی",  # Kaleke Mandi
        "1165486": "شہر سلطان",  # Shahr Sultan
        "1175232": "کلر کہار",  # Kallar Kahar
        "1180133": "دھنوٹ",  # Dhanot
        "1177089": "ہرنولی",  # Harnoli
        "1166062": "سرائے سدھو",  # Sarai Sidhu
        # India's cities, misspelt, most of them read from the English letter by letter: a hard g as a jeem, a retroflex t or
        # d as a dental one, a doubled consonant written twice, an alef for every a.
        "1269317": "جام نگر",  # Jamnagar: GeoNames had جمنگر
        "1273313": "دہرہ دون",  # Dehradun: GeoNames had ڈیرہ دون
        "1272013": "ایروڈ",  # Erode: GeoNames had اروڑ
        "1265767": "کوکٹ پلی",  # Kukatpally: GeoNames had کوکاڑ پالی
        "1270022": "حصار",  # Hisar: GeoNames had ہسار
        "1254649": "تنجاور",  # Thanjavur: GeoNames had تھانجاور
        "1278483": "آرہ",  # Arrah: GeoNames had اراہ
        "1263311": "مئو",  # Mau: GeoNames had ماؤ
        "8347656": "راماگنڈم",  # Ramagundam: GeoNames had راماگڈم
        "1253084": "وجے نگرم",  # Vizianagaram: GeoNames had وجایانگرم
        "1266976": "کھڑگپور",  # Kharagpur: GeoNames had خراگپور
        "8740322": "رودر پور",  # Rudrapur: GeoNames had رودارپور
        "1274337": "چھترپور",  # Chhatarpur: GeoNames had چھاتارپور
        "1276393": "بتیا",  # Bettiah: GeoNames had بیتیاہ
        "1269939": "ہوشنگ آباد",  # Narmadapuram: GeoNames had ہوشانجاباد
        "1260546": "پنڈھرپور",  # Pandharpur: GeoNames had پانڈھراپور
        "1253437": "وانم باڑی",  # Vaniyambadi: GeoNames had وانییامبادی
        "1276988": "برگڑھ",  # Bargarh: GeoNames had برگرہ
        "1273626": "ڈالٹن گنج",  # Medininagar: GeoNames had دالٹنجانج
        "1260040": "پٹوکوٹئی",  # Pattukkottai: GeoNames had پاتتوکوتتای
        "1266154": "کوپل",  # Koppal: GeoNames had کوپپال
        "1276783": "بسوا کلیان",  # Basavakalyan: GeoNames had باساواکالیان
        "1275481": "بیسل پور",  # Bīsalpur: GeoNames had بسالپور
        "1261613": "نول گڑھ",  # Nawalgarh: GeoNames had ناوالگڑھ
        "1278173": "آتور",  # Attur: GeoNames had اتتور
        "1271083": "گوہد",  # Gohad: GeoNames had جوہاد
        "1269936": "ہوسکوٹے",  # Hoskote: GeoNames had ہوسکوتی
        "1268189": "کنک پورہ",  # Kanakapura: GeoNames had کاناکاپورا
        "1272225": "ڈمراؤں",  # Dumraon: GeoNames had دومراون
        "1259811": "پھلٹن",  # Phaltan: GeoNames had پھلتان
        "1273128": "دیوکوٹئی",  # Devakottai: GeoNames had دیواکوتتای
        "1273374": "دونڈ",  # Daund: GeoNames had ڈونڈ
        "1276867": "برپیٹا",  # Barpeta: GeoNames had بارپیتا
        "1271113": "گڈا",  # Godda: GeoNames had جودا
        "1263230": "میدک",  # Medak: GeoNames had میڈک
        "1279068": "آلند",  # Aland: GeoNames had الینڈ
        "1260833": "پیٹھن",  # Paithan: GeoNames had پئے ٹھن
        "1257928": "سبل گڑھ",  # Sabalgarh: GeoNames had سبلگاڑھ
        "1263807": "منیر",  # Maner: GeoNames had منےر
        "1265591": "کنیگل",  # Kunigal: GeoNames had کونیجال
        "1266975": "کھڑگپور",  # Kharagpur: GeoNames had خاراجپور
        "1263528": "مڑھورا",  # Marhaura: GeoNames had مرہاورا
        "1279066": "آلندی",  # Alandi: GeoNames had النڈی
        "1269943": "ہوسدرگ",  # Hosadurga: GeoNames had ہوسادورجا
        "1271834": "گڈہنگلج",  # Gadhinglaj: GeoNames had گدھنگ لاج
        "1268761": "جنر",  # Junnar: GeoNames had جنار
        "1269057": "جیورگی",  # Jevargi: GeoNames had جیوارجی
        "1273850": "کرنل گنج",  # Colonelganj: GeoNames had کولونل گنج
        "1262516": "منڈرگی",  # Mundargi: GeoNames had مندرگی
        "1264323": "مہوا",  # Mahwa: GeoNames had ماہوا
        "1266414": "کوڈرما",  # Kodarma: GeoNames had کودارما
        "1278964": "آلوٹ",  # Alot: GeoNames had الاوٹ
        "1254282": "ٹوڈا رائے سنگھ",  # Todaraisingh: GeoNames had توڑارائےسنگھ
        "1254283": "ٹوڈا بھیم",  # Todabhim: GeoNames had توڑابھیم
        "1261828": "نارائن گڑھ",  # Naraingarh: GeoNames had ناراینگڑھ
        "1259429": "پونڈا",  # Ponda: GeoNames had پوندا
        "1259148": "پشکر",  # Pushkar: GeoNames had پوشکار
        "1274642": "چنا گری",  # Channagiri: GeoNames had چانناجیری
        "1274195": "بڑہل گنج",  # Chillupār: GeoNames had برہل گنج
        "1260156": "پٹودی",  # Pataudi: GeoNames had پاتاودی
        "1265709": "کلو",  # Kulu: GeoNames had کللو
        "1262510": "منڈگوڈ",  # Mundgod: GeoNames had موندجود
        "1265607": "کندگول",  # Kundgol: GeoNames had کوندجول
        "1270824": "گبی",  # Gubbi: GeoNames had جوببی
        "1261402": "نیلگری",  # Nilagiri: GeoNames had نیلاجیری
        "1264504": "مگہر",  # Maghar: GeoNames had ماگھر، بھارت
        "1277776": "بیہر",  # Baihar: GeoNames had بیہڑ
        "1269175": "جسیڈیہہ",  # Jasidih: GeoNames had جسدہ
        "1266126": "کورٹگیرے",  # Koratagere: GeoNames had کوراتاجیری
        # The cities among India's 300 largest that GeoNames has no Urdu name for. Twelve are left without one.
        "1261162": "نبرنگپور",  # Nowrangapur
        "1270583": "گوالیار",  # Gwalior
        "1254745": "تھینی",  # Teni
        "1270396": "ہاوڑہ",  # Howrah
        "1266049": "کوٹہ",  # Kota
        "6943660": "شیواجی نگر",  # Shivaji Nagar
        "1256436": "شولاپور",  # Sholapur
        "1274746": "چنڈی گڑھ",  # Chandigarh
        "1269920": "ہبلی",  # Hubballi
        "1275817": "بھوبنیشور",  # Bhubaneswar
        "12069922": "روہنی",  # Rohini
        "1262801": "مراد آباد",  # Morādābād
        "1252948": "ورنگل",  # Warangal
        "1272866": "دھاراوی",  # Dhārāvi
        "1259425": "پڈوچیری",  # Puducherry
        "10581114": "جاجمئو",  # Jājmau
        "1278718": "امراوتی",  # Amravati
        "1275665": "بیکانیر",  # Bikaner
        "1273874": "کوچی",  # Kochi
        "1276032": "بھاؤ نگر",  # Bhavnagar
        "1257416": "سانگلی",  # Sāngli
        "1275362": "بوکارو",  # Bokāro
        "1266285": "کولہاپور",  # Kolhāpur
        "1272175": "درگاپور",  # Durgapur
        "1264773": "لونی",  # Loni
        "1256525": "سلی گوڑی",  # Siliguri
        "1275610": "بلیمورا",  # Bilimora
        "1267696": "قرول باغ",  # Karol Bāgh
        "1278314": "آسنسول",  # Āsansol
        "1257806": "سہارنپور",  # Sahāranpur
        "1276058": "بھاٹ پاڑہ",  # Bhātpāra
        "1264115": "مالیگاؤں",  # Malegaon
        "8440756": "مودی نگر",  # Modīnagar
        "1271439": "گیا",  # Gaya
        "1278840": "امبتور",  # Ambattur
        "1348843": "مہیش تلا",  # Maheshtala
        "1260107": "پٹیالہ",  # Patiāla
        "1256409": "شیام نگر",  # Shyamnagar
        "1273368": "داونگیرے",  # Davangere
        "1255783": "راجپور سونارپور",  # Rajpur Sonarpur
        "1266122": "کوربا",  # Korba
        "1269006": "جھانسی",  # Jhānsi
        "8629640": "توتوکوڈی",  # Thoothukudi
        "1276300": "بھاگلپور",  # Bhāgalpur
        "1268561": "کاکیناڑا",  # Kākināda
        "1260482": "پانی ہاٹی",  # Pānihāti
        "1258932": "راجمندری",  # Rajamahendravaram
        "1272691": "دھولیہ",  # Dhule
        "1275637": "بلاسپور",  # Bilāspur
        "1275960": "بھیلواڑا",  # Bhilwara
        "1278130": "آوادی",  # Avadi
        "1273800": "کڑپہ",  # Kadapa
        "1268257": "کمرہاٹی",  # Kāmārhāti
        "1256515": "شیموگہ",  # Shivamogga
        "1256728": "شاہجہاں پور",  # Shāhjānpur
        "1268773": "جوناگڑھ",  # Jūnāgadh
        "1261481": "نئی دہلی",  # New Delhi
        "1254187": "ترشور",  # Thrissur
        "1261258": "نظام آباد",  # Nizāmābād
        "1254089": "تمکور",  # Tumkūr
        "1271885": "فیروز آباد",  # Fīrozābād
        "1265711": "کلٹی",  # Kulti
        "1267708": "کرنال",  # Karnāl
        "1277029": "بردوان",  # Barddhamān
        "1277065": "باراست",  # Bārāsat
        "12165955": "ملوگو",  # Mulugu
        "1275716": "بہار شریف",  # Bihār Sharīf
        "1277539": "بالی",  # Bāli
        "1258599": "رام پور",  # Rāmpur
        "1260476": "پانی پت",  # Panipat
        "1271715": "گاندھی نگر",  # Gandhinagar
        "1272543": "ڈنڈیگل",  # Dindigul
        "1267755": "کریم نگر",  # Karīmnagar
        "1273066": "دیواس",  # Dewas
        "1255744": "سونی پت",  # Sonīpat
        "1276070": "بھٹنڈہ",  # Bathinda
        "10263153": "کراڑی سلیمان نگر",  # Kirāri Sulemānnagar
        "1257022": "ستنا",  # Satna
        "1269771": "امپھال",  # Imphal
        "1257845": "ساگر",  # Saugor
        "12032137": "کشی نگر",  # Kushinagar
        "1258315": "راؤرکیلا",  # Rourkela
        "1258342": "رتلام",  # Ratlām
        "1258451": "رانی پیٹ",  # Rānipet
        "7302826": "لال بہادر نگر",  # Lal Bahadur Nagar
        "1277082": "بارا نگر",  # Baranagar
        "1271987": "اٹاوہ",  # Etāwah
        "1278903": "امبرناتھ",  # Ambarnath
        "1262131": "نیہاٹی",  # Naihāti
        "1271717": "گاندھی دھام",  # Gāndhīdhām
        "1256320": "سیکر",  # Sīkar
        "1270393": "ہاپوڑ",  # Hāpur
        "1271942": "فرخ آباد",  # Farrukhābād
        "1278985": "الاپوژا",  # Alappuzha
        "1267480": "کٹیہار",  # Katihar
        "1271685": "شری گنگا نگر",  # Sri Ganganagar
        "1258182": "ریوا",  # Rewa
        "1253880": "الوبیڑیا",  # Uluberiya
        "1255947": "شیوکاشی",  # Sivakasi
        "1259012": "رائچور",  # Rāichūr
        "1260692": "پلاورم",  # Pallāvaram
        "1253993": "اوٹی",  # Ooty
        "1260716": "پالی",  # Pāli
        "1269934": "ہوسور",  # Hosūr
        "1256422": "سری رام پور",  # Shrīrāmpur
        "1262292": "نڈیاد",  # Nadiād
        "1262204": "ناگرکوئل",  # Nāgercoil
        "10265057": "کراول نگر",  # Karāwalnagar
        "13353441": "مانگو",  # Mango
        "1262395": "کٹنی",  # Murwāra
        "7279754": "سنگرولی",  # Singrauli
        "1262995": "مرزاپور",  # Mirzāpur
        "10524295": "رانی گنج",  # Rāniganj
        "1252797": "جمنا نگر",  # Yamuna Nagar
        "1275738": "بیدر",  # Bidar
        "1262482": "مونگیر",  # Munger
        "1261927": "نندیال",  # Nandyāl
        "6690108": "پنچکولہ",  # Panchkula
        "1275068": "برہان پور",  # Burhānpur
        "1262775": "موربی",  # Morvi
        "1269935": "ہوسپیٹ",  # Hosapete
        "1261913": "نانگلوئی جاٹ",  # Nāngloi Jāt
        "1273241": "دیوگھر",  # Deoghar
        "1274353": "چھپرہ",  # Chāpra
        "1267031": "کھنڈوا",  # Khandwa
        "1259184": "پوری",  # Puri
        "1270576": "گیان پور",  # Gyānpur
        "10263167": "بھلسوا جہانگیر پور",  # Bhālswa Jahangirpur
        "1275899": "بھوانی",  # Bhiwāni
        "1278860": "انبالہ",  # Ambāla
        "1264637": "مچھلی پٹنم",  # Machilīpatnam
        "1264389": "مہسانہ",  # Mahesāna
        "1264407": "محبوب نگر",  # Mahbūbnagar
        "1275778": "بھساول",  # Bhusawal
        "11127930": "پھسرو",  # Phusro
        "1279335": "ادونی",  # Adoni
        "1255560": "سجان گڑھ",  # Sūjāngarh
        "1256052": "سرسا",  # Sirsa
        "13156932": "دانا پور",  # Dinapur Nizamat
        "1277799": "بہرائچ",  # Bahraigh
        "13157013": "سلطان پور ماجرا",  # Sultan Pur Majra
        "1256451": "شیوپوری",  # Shivpuri
        "1255349": "سریندر نگر",  # Surendranagar
        "1256287": "سلچر",  # Silchar
        "1259312": "پروداٹور",  # Proddatūr
        "1269910": "ہگلی",  # Hugli
        "1278708": "امروہہ",  # Amroha
        "1274304": "چھندواڑہ",  # Chhindwāra
        # Smaller than those 300. 10524295 above, a quarter of Secunderabad, is called the same, and while it alone had its name
        # the word led only there, 1,132 km from the town that people mean.
        "1258470": "رانی گنج",  # Rānīganj, West Bengal
        # The Arab lands, Iran, Turkey and their neighbours, read from the English: another letter of the same sound (ترطوس for
        # طرطوس), none where the city's name has an ain (اجمان for عجمان), or a vowel it does not have.
        "611717": "تبلیسی",  # Tbilisi: GeoNames had طفلس
        "1514588": "اندیجان",  # Andijon: GeoNames had انڈیجان
        "610611": "اقتوبے",  # Aktobe: GeoNames had اکتوبے
        "609655": "قاراغاندی",  # Karagandy: GeoNames had کاراگنڈی
        "292932": "عجمان",  # Ajman: GeoNames had اجمان
        "2544571": "قنیطرہ",  # Kenitra: GeoNames had کنیترہ
        "163345": "طرطوس",  # Ţarţūs: GeoNames had ترطوس
        "298333": "شانلی اورفہ",  # Şanlıurfa: GeoNames had شانلی اورفا
        "584923": "سومقائیت",  # Sumgayit: GeoNames had سمقاییت
        "601294": "نوکوس",  # Nukus: GeoNames had نوکاث
        "324496": "آق سرائے",  # Aksaray: GeoNames had اکسرائے
        "752850": "آدابازاری",  # Adapazarı: GeoNames had ادا پزاری
        "289888": "الریان",  # Ar Rayyān: GeoNames had ارریان
        "380148": "الضعین",  # El Daein: GeoNames had الدعین
        "1514891": "کان بادام",  # Konibodom: GeoNames had کانی بادام
        "747764": "دوزجہ",  # Düzce: GeoNames had ڈوزجے
        "1215957": "ترمذ",  # Tirmiz: GeoNames had ترمز
        "2505530": "بشار",  # Béchar: GeoNames had بیشار
        "285629": "حولی",  # Ḩawallī: GeoNames had ہاولی
        "749780": "چناق قلعہ",  # Çanakkale: GeoNames had چناق قلعے
        "245785": "ابشی",  # Abéché: GeoNames had ابےچے
        "321082": "بینگول",  # Bingöl: GeoNames had بنگول
        "278913": "نبطیہ",  # Nabatîyé et Tahta: GeoNames had نبطیہ والطہطا
        "1147540": "بغلان",  # Baghlān: GeoNames had باغلان
        "311665": "اغدیر",  # Iğdır: GeoNames had اگدیر
        "63795": "برعو",  # Burao: GeoNames had بورائو
        "749748": "چانقری",  # Çankırı: GeoNames had چنکیری
        "147622": "لنکران",  # Lankaran: GeoNames had لنکاران
        "109953": "الباحہ",  # Al Bahah: GeoNames had البہاح
        "373141": "کادوقلی",  # Kadugli: GeoNames had کادوگلی
        "2498543": "البیض",  # El Bayadh: GeoNames had البیاض
        "148565": "شروان",  # Şirvan: GeoNames had سروان
        "585170": "شکی",  # Sheki: GeoNames had شیکی
        "584717": "خاچماز",  # Xaçmaz: GeoNames had خاشماز
        "1429434": "بازارک",  # Bāzārak: GeoNames had بازاراک
        "400769": "لاس عنود",  # Laascaanood: GeoNames had لاسکانود
        "2377539": "نعمہ",  # Néma: GeoNames had نیما
        "290594": "ام القیوین",  # Umm Al Quwain City: GeoNames had ام القیون
        "2498305": "المنیعہ",  # El Menia: GeoNames had المنیہ
        "363417": "دنقلا",  # Dongola: GeoNames had ڈونگولا
        "289847": "الضعاین",  # Az̧ Z̧a‘āyin: GeoNames had اززاعین
        "225284": "علی صبیح",  # Ali Sabih: GeoNames had علی صابح
        "2432678": "فایا-لارژو",  # Faya-Largeau: GeoNames had فایا-لارگیاو
        "586427": "گوئی چائی",  # Göyçay: GeoNames had گوے جے
        "367544": "سواکن",  # Suakin: GeoNames had سواکین
        "2461874": "السمارہ",  # Smara: GeoNames had سمارا
        "1142330": "استالف",  # Istālif: GeoNames had استالیف
        "587384": "آغجابادی",  # Aghjabadi: GeoNames had اگجابیدی
        "148619": "آغدام",  # Aghdam: GeoNames had آق دام
        "363533": "زالنجی",  # Zalinjay: GeoNames had زالنجے
        "1512955": "ریشتان، ازبکستان",  # Rishton: GeoNames had رشتون، ازبکستان
        "147982": "ایمیشلی",  # Imishli: GeoNames had امشلی
        "244878": "بلتن",  # Biltine: GeoNames had بلٹین
        "584596": "زاقاتالا",  # Zaqatala: GeoNames had زاقتالا
        "2381334": "اطار",  # Atar: GeoNames had آتار
        "585187": "صابر آباد",  # Sabirabad: GeoNames had سبیر آباد
        "1141089": "غورماچ",  # Ghormach: GeoNames had غرماچ
        "1125155": "شیندند",  # Shīnḏanḏ: GeoNames had شندند
        "162199": "آناؤ",  # Änew: GeoNames had اینیو
        "2428231": "مساقط",  # Massaguet: GeoNames had ماساگویٹ
        "2381291": "عیون العتروس",  # Ayoun El Atrous: GeoNames had عیون الاترس
        "586318": "اسماعیلی",  # Ismayilli: GeoNames had اسمیلی
        "73560": "لحج",  # Laḩij: GeoNames had لاہج
        "1147066": "برکی برک",  # Baraki Barak: GeoNames had بارکی بارک
        "306474": "قورقود ایلی",  # Korkuteli: GeoNames had کوکوتیلی
        "584871": "تارتار",  # Tartar: GeoNames had ترٹر
        "584716": "گوئی گول",  # Goygol: GeoNames had گوائی گول
        "585763": "کردامیر",  # Kyurdarmir: GeoNames had کیوردرمیر
        "1133574": "مہترلام",  # Mehtar Lām: GeoNames had مختار لام
        "586340": "ینی سوراخانی",  # Yeni Suraxanı: GeoNames had ینی سڑشنی
        "584791": "اوجار",  # Ujar: GeoNames had اجار
        "148354": "بیلقان",  # Beylagan: GeoNames had بیلاگان
        # The rest of the world, misspelt: a letter that the city's name does not have, or one short, against Wikipedia's
        # title or two of the app's other languages.
        "1790630": "شیان",  # Xi'an: GeoNames had سیان
        "3625549": "والینسیا، کارابوبو",  # Valencia: GeoNames had والیںسیا، کارابوبو
        "1833747": "السان",  # Ulsan: GeoNames had الزان
        "1786746": "ییچون، جیانگشی",  # Yichun: GeoNames had ییشون، جیانگشی
        "1732752": "جوہر بہرو",  # Johor Bahru: GeoNames had جوہر بھرو
        "3522790": "ناوکالپان",  # Naucalpan de Juárez: GeoNames had کاوکالپان
        "1735158": "پیتالینگ جایا",  # Petaling Jaya: GeoNames had پیتالنیگ جایا
        "3081368": "وروتسواو",  # Wrocław: GeoNames had وروسلاف
        "1736376": "کوتا بھارو",  # Kota Bharu: GeoNames had کوٹا بھارو
        "5350937": "فریسنو، کیلیفورنیا",  # Fresno: GeoNames had فرنسو، کیلیفورنیا
        "1813171": "ژانگجیاجیے",  # Zhangjiajie: GeoNames had ژانگجیانیے
        "2319480": "اویو",  # Uyo: GeoNames had یوو
        "1566319": "تھائی نگوئین",  # Thái Nguyên: GeoNames had تھائی نگوئیں
        "963241": "رینڈبرگ",  # Randburg: GeoNames had راندبورج
        "1725115": "بینان",  # Biñan: GeoNames had بنگان
        "2246512": "روفیسک",  # Rufisque: GeoNames had روفیسقوی
        "3161732": "برگن",  # Bergen: GeoNames had برغن
        "3868626": "والپارائیسو",  # Valparaíso: GeoNames had بآلپارایسو
        "3557689": "گوانتانامو",  # Guantánamo: GeoNames had گوانتاناموں
        "1185281": "باگیرہاٹ",  # Bagerhat: GeoNames had باغر ہاٹ
        "333772": "جیما",  # Jimma: GeoNames had جیمما
        "1283582": "براٹ نگر",  # Biratnagar: GeoNames had بیرات نگر
        "3193044": "پودگوریتسا",  # Podgorica: GeoNames had پوڈگوریکا
        "5380184": "اوکسنارڈ",  # Oxnard: GeoNames had وزنارد
        "759734": "ژیشوف",  # Rzeszów: GeoNames had رزیشو
        "3083271": "تورون",  # Toruń: GeoNames had تورینی
        "1295765": "سیتوے",  # Sittwe: GeoNames had ویتوی
        "763166": "اولشتن",  # Olsztyn: GeoNames had اولسزٹن
        "1680932": "توگوئگاراؤ",  # Tuguegarao: GeoNames had تجیگاراؤ
        "3518723": "سان خوان باوتیستا توکستیپیک",  # San Juan Bautista Tuxtepec: GeoNames had سان خوان ناوتیتستا توکستیپیک
        "2033413": "ییچون، ہیلونگجیانگ",  # Yichun: GeoNames had یکھن، ہیلونگجیانگ
        "2537406": "سطات",  # Settat: GeoNames had سلطات
        "3137115": "ستاوانگیر",  # Stavanger: GeoNames had سٹاونجر
        "5346827": "ایسکونڈیڈو",  # Escondido: GeoNames had یسکوندیدو
        "2377457": "نواذیبو",  # Nouadhibou: GeoNames had نوادھیبو
        "1512473": "اورگنچ",  # Urganch: GeoNames had ارجنچ
        "2624886": "آلبورگ",  # Aalborg: GeoNames had آلبو
        "2234359": "بیرتوا",  # Bertoua: GeoNames had بیتؤا
        "1325211": "ہینتھادا",  # Hinthada: GeoNames had حینتھادا
        "3654215": "میلاگرو",  # Milagro: GeoNames had میلاجرو
        "3433424": "ایسیڈرو کاسانووا",  # Isidro Casanova: GeoNames had اسیڈرہ کیسونوا
        "2743477": "زوولے",  # Zwolle: GeoNames had زوولہ
        "1039536": "مازیزی، موزمبیق",  # Maxixe: GeoNames had مازیزی ، موزامبیقوی
        "3629710": "پویرتو آیاکوچو",  # Puerto Ayacucho: GeoNames had پویرتو اجاکوچو
        "1848445": "یاتسوشیرو، کوماموتو",  # Honmachi: GeoNames had یتسہیرو، کمموٹو
        "1500973": "قزل",  # Kyzyl: GeoNames had کائزل
        "2188164": "لوئر ہٹ",  # Lower Hutt: GeoNames had لوور حوتت
        "585514": "منگچویر",  # Mingachevir: GeoNames had منجاچویر
        "3194828": "موستار",  # Mostar: GeoNames had موسطار
        "3069011": "اولوموتس",  # Olomouc: GeoNames had اولوموک
        "791646": "جاکووا",  # Gjakovë: GeoNames had گجاکووے
        "3077916": "چیسکے بودیوویتسے",  # České Budějovice: GeoNames had سیسکے بودیجوویس
        "2636940": "اسٹیوینیج",  # Stevenage: GeoNames had اسٹیوینڈیج
        "3074967": "ہرادیتس کرالوے",  # Hradec Králové: GeoNames had ہاردک کارلوف
        "1684553": "تاگایتے",  # Tagaytay: GeoNames had تاجایتے
        "3075921": "ہاویروف",  # Havířov: GeoNames had ہاوہروف
        "616530": "وانادزور",  # Vanadzor: GeoNames had ونادیزور
        "371712": "کواجوک",  # Kuacjok: GeoNames had کوئچ جوک
        "1734098": "کینینگاو",  # Keningau: GeoNames had کینینجاو
        "4501018": "کیمڈن، نیو جرسی",  # Camden: GeoNames had کیڈمن، نیو جرسی
        "6822202": "یوریہونجو، اکیتا",  # Yurihonjō: GeoNames had یوریہونجو، اکتا
        "4229476": "وارنر روبنز، جارجیا",  # Warner Robins: GeoNames had وارنز روبنز، جارجیا
        "1691150": "سگے، نیگروس غربی",  # Sagay: GeoNames had سگے، نیگروس وکڈینٹل
        "5385941": "رینچو کورڈووا، کیلیفورنیا",  # Rancho Cordova: GeoNames had ریںچو کورڈووا، کیلیفورنیا
        "3073699": "کلادنو",  # Kladno: GeoNames had کلاندو
        "1283679": "بنیپا",  # Banepā: GeoNames had بانیپا
        "4975802": "پورٹلینڈ، مینے",  # Portland: GeoNames had ورٹلینڈ، مینے
        "1853237": "سیکی، اوئیتا",  # Saiki: GeoNames had سیکی، ویتا
        "5095445": "بایون، نیو جرسی",  # Bayonne: GeoNames had بیئوننی، نیو جرسی
        "4671524": "اتاسکوسیتا، ٹیکساس",  # Atascocita: GeoNames had اتاسکوشیا، ٹیکساس
        "3188402": "والیوو",  # Valjevo: GeoNames had وایئوو
        "2610613": "وایلے",  # Vejle: GeoNames had ویجلے
        "8096217": "ایسٹویل",  # Eastvale: GeoNames had یاستوالی
        "784227": "ورانیے",  # Vranje: GeoNames had وارنیے
        "3994616": "نوئوو کاساس گرانڈیس",  # Nuevo Casas Grandes: GeoNames had نویوو کاساس جراندیس
        "2242001": "کاشیتو",  # Caxito: GeoNames had کاکسیٹو
        "459279": "یلگاوا",  # Jelgava: GeoNames had جلگاوا
        "459201": "یورمالا",  # Jūrmala: GeoNames had جرمالا
        "790674": "جیلان",  # Gjilan: GeoNames had گجیلان
        "3185082": "کرویہ",  # Krujë: GeoNames had کروے
        "3694564": "مویوبامبا",  # Moyobamba: GeoNames had موجوبامبا
        "5386082": "رینچو سانتا مارگریٹا، کیلیفورنیا",  # Rancho Santa Margarita: GeoNames had ریںچو سانتا مارگریٹا، کیلیفورنیا
        "2179670": "ہوانگانوی",  # Whanganui: GeoNames had وحانجانوی
        "1848705": "یاماگا، کوماموتو",  # Yamaga: GeoNames had یمگا، کمموٹو
        "3438834": "کونسیپسیون",  # Concepción: GeoNames had کنسپشن
        "6244895": "اپر ہٹ",  # Upper Hutt: GeoNames had اپر حوتت
        "655958": "یاروینپا",  # Järvenpää: GeoNames had جاروینپاا
        "644171": "نورمیاروی",  # Nurmijärvi: GeoNames had نورمیاوی
        "1283190": "کیرتی پور",  # Ki̇̄rtipur: GeoNames had کرتیپور
        "2110460": "یوزاوا، اکیتا",  # Yuzawa: GeoNames had یوزاوا، اکتا
        "787487": "اوخرید",  # Ohrid: GeoNames had آکریڈا
        "3133895": "ترومسو",  # Tromsø: GeoNames had ٹروموسو
        "2020812": "لیسوزاوودسک",  # Lesozavodsk: GeoNames had لیسوزاوو
        "2610319": "ویبورگ، ڈنمارک",  # Viborg: GeoNames had ویبو، ڈنمارک
        "5392034": "سان گیبرئیل",  # San Gabriel: GeoNames had ساں جبرئیل
        "1735086": "نیبونگ تیبال",  # Nibong Tebal: GeoNames had نیبونج تیبال
        "2251911": "فاتیک",  # Fatick: GeoNames had فاتک
        "1734599": "کوالا کنگسر",  # Kuala Kangsar: GeoNames had کوالا کانجسار
        "3197378": "کران",  # Kranj: GeoNames had کرانج
        "3009824": "لا کورنوو",  # La Courneuve: GeoNames had لا کورنیووی
        "1249978": "بینٹوٹا",  # Bentota: GeoNames had بینتوتا
        "2388625": "بوکارانگا",  # Bocaranga: GeoNames had بوکارانجا
        "3192409": "پرییدور",  # Prijedor: GeoNames had پریجیڈور
        "1736902": "بیتونگ، ساراواک",  # Betong: GeoNames had بیتونج ، ساراواک
        "4969398": "لیوئسٹن، میئن",  # Lewiston: GeoNames had لیوئسٹں، میئن
        "3915350": "گوایارامیرین",  # Guayaramerín: GeoNames had جوایارامیرین
        "5370082": "مینہٹن بیچ",  # Manhattan Beach: GeoNames had مانحاتتان بیچ
        "770380": "یاروسواو",  # Jarosław: GeoNames had جاروسواو
        "597231": "ماریامپولے",  # Marijampolė: GeoNames had ماریجام پول
        "3430668": "میرامار",  # Miramar: GeoNames had میراماور
        "6254845": "دیپایال",  # Dipayal: GeoNames had ڈپایال
        "2357062": "اورودارا",  # Orodara: GeoNames had ورودارا
        "3188893": "تریبینیے",  # Trebinje: GeoNames had ٹریبنجے
        "5598538": "لیوئسٹن، ایڈاہو",  # Lewiston: GeoNames had لیوئسٹں، ایڈاہو
        "5781993": "سپرنگویل، یوٹاہ",  # Springville: GeoNames had سپرنگزویل، یوٹاہ
        "3188924": "تراونیک",  # Travnik: GeoNames had ٹراونک
        "5122534": "جیمز ٹاون، نیو یارک",  # Jamestown: GeoNames had جمستوؤں، نیو یارک
        "261249": "کاماتیرو",  # Kamaterón: GeoNames had کاماریرو
        "4116315": "جیکسن ویل، آرکنساس",  # Jacksonville: GeoNames had جککسونویل، ارکنساس
        "2158562": "میریبورو",  # Maryborough: GeoNames had مریبورووگھ
        "3201984": "دوبوی",  # Doboj: GeoNames had ڈوبوج
        "786565": "رادوویش",  # Radovis: GeoNames had ریڈوفس
        "3189075": "ویلینیے",  # Velenje: GeoNames had ویلنجے
        "2171845": "سیسنوک",  # Cessnock: GeoNames had کیسنوک
        "4160023": "جیکسن ویل بیچ، فلوریڈا",  # Jacksonville Beach: GeoNames had جککسونویل بیچ، فلوریڈا
        "617076": "ایدینیتس",  # Edineţ: GeoNames had ایڈینیٹ
        "363243": "ساراندہ",  # Sarandë: GeoNames had سارندہ
        "1283465": "دھنکوٹا",  # Dhankutā: GeoNames had ڈھنکوٹا
        "2980586": "سین-فوے-لیس-لیون",  # Sainte-Foy-lès-Lyon: GeoNames had سین-فوے-لیس-لیوں
        "2177671": "آرمیڈیل",  # Armidale: GeoNames had ارمیدالی
        "593926": "ٹیلشیائی",  # Telsiai: GeoNames had ٹیلسیائی
        "459283": "یکابپلس",  # Jēkabpils: GeoNames had جیکابپلس
        "2058430": "وائالا، جنوبی آسٹریلیا",  # Whyalla: GeoNames had ہوائالا، جنوبی آسٹریلیا
        "108918": "قیصومہ",  # Qaisumah: GeoNames had قیوصومہ
        "790744": "گیوگیلیا",  # Gevgelija: GeoNames had گیوگیلیجا
        "6185377": "یلو نائف",  # Yellowknife: GeoNames had یلوکنیفے
        "5363859": "لا کاناڈا فلینٹریج، کیلیفورنیا",  # La Cañada Flintridge: GeoNames had لا کاناڈا فلینٹریڈگی، کیلیفورنیا
        "1244926": "ہمبنٹوٹا",  # Hambantota: GeoNames had ہامبانتوتا
        "656130": "یاکوبستاد",  # Jakobstad: GeoNames had جکوبستاد
        "4299670": "میڈیسونویل، کینٹکی",  # Madisonville: GeoNames had میڈیسونویلی، کینٹوکی
        "2646042": "ارلام",  # Irlam: GeoNames had یرلام
        "3587091": "چالاتینانگو",  # Chalatenango: GeoNames had شالاتنانگو، شالاتنانگو
        "656083": "یامسا",  # Jämsä: GeoNames had جامسا
        "311314": "انجیرلیوا",  # İncirliova: GeoNames had انحیرلیوا
        "785345": "سٹوڈنیچانی",  # Studeničani: GeoNames had سٹوڈنیکانی
        "784424": "وینیتسا",  # Vinica: GeoNames had ویسیکا
        "3192241": "پتوی",  # Ptuj: GeoNames had پٹوج
        "174991": "ارارات",  # Ararat: GeoNames had اراراۃ
        "4905263": "پالوس ہلز، الینوائے",  # Palos Hills: GeoNames had پپالوس ہلز، الینوائے
        "5345860": "ایل سیگوندو",  # El Segundo: GeoNames had ال سیجوندو
        "727886": "پروومے",  # Parvomay: GeoNames had پرووومے
        "2163055": "ہورشام، وکٹوریہ",  # Horsham: GeoNames had ہوشیم، وکٹوریہ
        "1710258": "جسان، مسامیس شرقی",  # Jasaan: GeoNames had جسان، مسمس ورئیینٹل
        "1283448": "دھلی کھیل",  # Dhulikhel: GeoNames had دھلکھیل
        "656073": "یاناکالا",  # Janakkala: GeoNames had جناککالا
        "4704027": "لا مارک، ٹیکساس",  # La Marque: GeoNames had لا مارکوی، ٹیکساس
        "2773913": "کلوسٹرنیوبرگ",  # Klosterneuburg: GeoNames had کوسٹرنیوبرگ
        "3204176": "بیئلو پولیے",  # Bijelo Polje: GeoNames had بیجیلو پولجے
        "3188915": "تربوولیے",  # Trbovlje: GeoNames had تربوولجے
        "3202641": "سیتینیے",  # Cetinje: GeoNames had سیتنجے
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

    # Nothing is downloaded or written on an argument this script does not know: a flag that is not --wikidata-only or
    # --urdu-only, or more than one argument, or an alternate-names file that is not there.
    offline = sys.argv[1:] in (["--wikidata-only"], ["--urdu-only"])
    if len(sys.argv) > 2 or (len(sys.argv) == 2 and not offline
                             and (sys.argv[1].startswith("-") or not os.path.isfile(sys.argv[1]))):
        sys.exit(__doc__)

    if offline:
        with open(OUT, encoding="utf-8") as fh:
            bundled_rows = list(csv.DictReader(fh))
        if sys.argv[1] == "--wikidata-only":
            write_wikidata_names({r["id"]: (r["name"], float(r["lat"]), float(r["lon"])) for r in bundled_rows})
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

    # Every language's names first, then their files: an Urdu name nobody has decided stops the build before a names file is
    # written (cities.csv, above, already is).
    # Persian's, Hindi's and Malay's fixes are applied to the Wikidata names below.
    finished = {lang: finished_names(lang, {gid: seen[0] for gid, seen in picked[lang].items()}, bundled) for lang in LANGS}
    for lang in LANGS:
        write_names(lang, finished[lang])

    # --- Persian, Hindi and Malay, from the Wikidata snapshots (WIKIDATA_LANGS above) ---
    write_wikidata_names({r[0]: (r[1], float(r[5]), float(r[6])) for r in rows})


if __name__ == "__main__":
    main()
