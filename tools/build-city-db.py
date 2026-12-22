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

So can the files of all six of GeoNames' languages (LANGS), after a change to NAME_FIXES, NAME_DROPS or a letters' rule. A
name taken out of either table comes back only with a build from GeoNames, as these runs know only what the files hold:

    tools/build-city-db.py --geonames-only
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
# The WP73 blocks (22 December 2026) put right names in the eight languages other than Urdu, whose GeoNames or Wikidata
# name was another place's (a person who types the city's name then takes that place's prayer times), not the town's name,
# held a comment, was in another alphabet or was misspelt. Readers went through every name a script found odd and the ones
# that sound least like their city. Each line says what the file had and, last and in brackets, what the name rests on: the
# title of the city's own article in that language's Wikipedia (title), Wikidata's label or an alias of it (label, alias),
# the text of other articles there (text), the app's other files, which have it right (files), the English name (English),
# the name as it was less what had been added to it (itself), or only how the name is said (ear). The search puts the larger
# city first, not the whole name first, so a right name that begins with the whole name of another city whose people type
# that language is not written: كيلونغ (Keelung) would come before Kiel (كيل), Sivastopol before Sivas.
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
        # WP73: another place's name.
        "147105": "شوشا",  # Shusha: had سوسة, Sousse, Tunisia, 3,182 km (title)
        "354440": "الصلاحات",  # Aş Şalāḩāt: had كفر الصلاحات, Kafr as-Salahat, another village of the same governorate (text)
        "371760": "كوستي",  # Kosti: had ربك, Rabak, 9 km (title)
        "445694": "عقرة",  # 'Ākra: had بيوك, Bayuk, a village of Sulaymaniyah Governorate (title)
        "617026": "أبوفيان",  # Abovyan: had أبوفيان، أرارات, the tail names Ararat, where another Abovyan, a village, lies (title)
        "1512770": "سرداريا",  # Sirdaryo: had سيحون, the river Syr Darya (title)
        "1624863": "تانجونغ بينانغ",  # Tanjung Pinang: had تانجونغ, Tanjung, South Kalimantan, 1,265 km (text)
        "1850396": "تنري",  # Tenri: had تيرني, Terni, Italy, 9,676 km (files)
        "2218840": "بني وليد",  # Bani Walid: had قصر ليبيا, Qasr Libya, in the east of Libya, 705 km (title)
        "2219701": "العجيلات",  # Al Ajaylat: had النقاط الخمس, An Nuqat al Khams, the district it lies in (title)
        "2347283": "مدينة بنين",  # Benin City: had بنين, the country Benin (alias)
        "2542051": "المحمدية",  # Mohammedia: had الهراويين, Lahraouyine, 21 km (title)
        "2660119": "كونيتس",  # Köniz: had كوينز, Queens, New York, 6,260 km (ear)
        "2871983": "مندن (زاورلند)",  # Menden: had مندن, which this list also gives Minden, 122 km (title)
        "3080231": "زغورجيلتس",  # Zgorzelec: had غورلتس, Görlitz, Germany, on the other bank of the river, 2 km (title)
        "3090048": "أوبولي",  # Opole: had أبولوسكي, the voivodeship (title)
        "3454690": "بولينيا",  # Paulínia: had بباوليستا, Paulista, Pernambuco, 2,107 km, and misspelt (title)
        "3666304": "فاليدوبار",  # Valledupar: had توربو, Turbo, Antioquia, 464 km (title)
        "4361831": "ماريلاند سيتي",  # Maryland City: had ماريلند, reads as Maryland, the state it lies in (English)
        "4362743": "مونتجومري فيليج",  # Montgomery Village: had مونتجومري, reads as Montgomery, Alabama, 1,116 km (files)
        "4710826": "مسكيت",  # Mesquite: had موسكو, Moscow, Idaho, 2,322 km, and the Russian capital (title)
        "4838524": "ميريدن",  # Meriden: had ميريديان, Meridian, Mississippi, 1,738 km, and Meridian, Idaho, 3,535 km (files)
        "4931482": "بروكلاين",  # Brookline: had بروكلين, Brooklyn, New York, 301 km (ear)
        "4958141": "بيديفورد",  # Biddeford: had بيدفورد, Bedford, Texas, 2,601 km (ear)
        "5373492": "جوروبا فالي",  # Jurupa Valley: had ميرا لوما, Mira Loma, 3 km, today a part of the city (title)
        "6546693": "بوجنيبة",  # Boujniba: had ابي الجعد (البلدية), Boujad, 38 km (title)
        "6822218": "موتوسو",  # Motosu: had موتسو, Mutsu, 757 km (files)
        "8374203": "عرعرة النقب",  # ‘Ar‘ara BaNegev: had عرعرة, ‘Ar‘ara, Haifa District, 149 km (title)
        "11837657": "إيتشيكاوا",  # Ichikawa: had ايشيكاوا, Ishikawa (files)
        # WP73: not the town's name: an ancient, a former or another language's one, a translation, a district's.
        "96961": "سوران",  # Soran: had ديانا, the older local name, Diyana (title)
        "157377": "كيلوا ماسوكو",  # Kilwa Masoko: had أسواق كيلوا, a translation: "the markets of Kilwa" (files)
        "172374": "الطبقة",  # Al-Tabqa: had ثورة, "revolution" (its name was Madinat al-Thawrah) (title)
        "256622": "نيا إريثرايا",  # Néa Erythraía: had إرتريا الجديدة, a translation: "New Eritrea" (title)
        "278913": "النبطية التحتا",  # Nabatîyé et Tahta: had النبطية والطهطا, "Nabatieh and Tahta", a town in Egypt (alias)
        "315808": "إلازيغ",  # Elazığ: had معمورة العزيز, its Ottoman name (text)
        "584954": "سيازان",  # Siyazan: had قيزيل بورون, its former name, Kyzyl-Burun (files)
        "710035": "ميرناغرد",  # Myrnohrad: had ديميتروف, its former name, Dymytrov (title)
        "934631": "سنتر دي فلاك",  # Centre de Flacq: had مركز دي فلاك, half translated (files)
        "1062663": "ماهاجانجا",  # Mahajanga: had ماجنكا, its colonial name Majunga, misspelt (title)
        "1165789": "سيهون",  # Sehwan: had سيوستان, its old name, Siwistan (title)
        "2090409": "ماونت هاغن",  # Mount Hagen: had جبل هاجن, a translation of Mount (files)
        "2464861": "طبلبة",  # Teboulba: had ريج (title)
        "2523920": "باليرمو",  # Palermo: had بلرم, the medieval name (title)
        "2524907": "كوزنسا",  # Cosenza: had كشنتة, a medieval form (text)
        "2886242": "كولونيا",  # Köln: had قلونية (title)
        "3084840": "ستارغارد",  # Stargard: had ستارغارد زتسيسينسكي, its former name, Stargard Szczeciński (title)
        "3130606": "الكانيث",  # Alcañiz: had الكنائس, "the churches" (title)
        "3165185": "ترييستي",  # Trieste: had إصطاجانكو, its Slovene name, Trst, garbled (title)
        "3178587": "تشيفيتافيكيا",  # Civitavecchia: had جبت بكة, a medieval form (text)
        "3184081": "إشقودرة",  # Shkodër: had سكوتاري, its Italian name, Scutari (title)
        "3429594": "ريكونكيستا",  # Reconquista: had الاسترجاع, a translation: "the recovery" (label)
        "3458611": "ليبردادي",  # Liberdade: had الحرية, a translation: "freedom" (English)
        "3466779": "كاسكافل",  # Cascavel: had الأفعى ذات الجرس, a translation: "rattlesnake" (title)
        "3572375": "فريبورت",  # Freeport: had ميناء حر, a translation: "a free port" (title)
        "3580477": "ويست باي",  # West Bay: had خليج الغرب, a translation: "the gulf of the west" (files)
        "3853510": "خيسوس ماريا",  # Jesús María: had يسوع ماريا, a translation (title)
        "4169014": "بومبانو بيتش",  # Pompano Beach: had بومبانو سيتي, "Pompano City" (files)
        "5213681": "ستيت كوليج",  # State College: had ولاية كوليج, "the province of College" (label)
        "10630449": "صن شاين كوست",  # Sunshine Coast: had ساحل الشمس, a translation: "the sun's coast" (title)
        # WP73: the name with a comment, a title or a place beside it.
        "88903": "المرج",  # Al Marj: had شعبية المرج (title)
        "90353": "تلكيف",  # Tallkayf: had قضاء تلكيف (title)
        "92430": "الحمدانية",  # Al-Hamdaniya: had قضاء الحمدانية (title)
        "161154": "بيهارامولو",  # Biharamulo: had محافظة بيهارامولو (itself)
        "175499": "نشيلنجي",  # Nchelenge: had ريف نشيلنجي (itself)
        "248370": "مادبا",  # Mādabā: had محافظة مادبا (title)
        "288967": "السيب",  # Seeb: had السيب الجديدة (alias)
        "291696": "خورفكان",  # Khawr Fakkān: had مدينة خور فكان (title)
        "358600": "ناصر (بوش)",  # Būsh: had ناصر-بوش سابقا (title)
        "361055": "الإسماعيلية",  # Ismailia: had مدينة الإسماعيلية (title)
        "363533": "زالنجي",  # Zalinjay: had زالنجي (مدينة) (title)
        "380129": "الدويم",  # Ad Douiem: had الدويم (مدينة) (title)
        "410366": "المناخ",  # Al-Manākh: had حي المناخ (title)
        "585221": "قوبا",  # Quba: had مدينة قوبا (files)
        "736296": "إفكاربيا",  # Efkarpía: had إوكاربيا، ثيسالونيكي (files)
        "1309611": "ماييك",  # Myeik: had ماييك، ميانمار (label)
        "1563683": "هونغ لينه",  # Hồng Lĩnh: had ہؤنگ لئنہ ضلع (English)
        "1563926": "ترا فينه",  # Trà Vinh: had ثانه فو ترا فين (label)
        "1728772": "بايس",  # Bais: had جزيرة بيز (files)
        "1786657": "ينشوان",  # Yinchuan: had مدينة ينشوان (title)
        "1848277": "يوناغو",  # Yonago: had يوناغو، توتوري (title)
        "1849845": "تويوكاوا",  # Toyokawa: had تويوكاوا، آيتشي (title)
        "1849846": "تويوهاشي",  # Toyohashi: had تويوهاشي، آيتشي (title)
        "1850834": "تاكيو",  # Takeo: had تاكيو، ساغا (title)
        "1851193": "تاجيمي",  # Tajimi: had تاجيمي غيفو (itself)
        "1851483": "سويتا",  # Suita: had سويتا، أوساكا (itself)
        "1852046": "شينشيرو",  # Shinshiro: had شينشيرو، آيتشي (title)
        "1853237": "سايكي",  # Saiki: had سايكي، أويتا (title)
        "1854747": "أوداوارا",  # Odawara: had أوداوارا، كاناغاوا (title)
        "1855753": "ناكاتسوغاوا",  # Nakatsugawa: had ناكاتسوغاوا غيفو (itself)
        "1855757": "ناكاتسو",  # Nakatsu: had ناكاتسو، أويتا (title)
        "1856068": "ناغو",  # Nago: had ناغو، أوكيناوا (itself)
        "1856584": "موريغوتشي",  # Moriguchi: had موريغوتشي، أوساكا (title)
        "1856667": "ميزونامي",  # Mizunami: had ميزونامي غيفو (itself)
        "1858311": "كوراشيكي",  # Kurashiki: had كوراشيكي، أوكاياما (title)
        "1858926": "كوماكي",  # Komaki: had كوماكي، آيتشي (title)
        "1860871": "كادوما",  # Kadoma: had كادوما، أوساكا (title)
        "1861528": "إنوياما",  # Inuyama: had إنوياما، آيتشي (itself)
        "1862373": "هيتا",  # Hita: had هيتا، أويتا (title)
        "1862540": "هيراكاتا",  # Hirakata: had هيراكاتا، أوساكا (itself)
        "1862752": "هيغاشيوساكا",  # Higashiosaka: had هيغاشيوساكا، أوساكا (itself)
        "1863713": "فوتسو",  # Futtsu: had فوتسو، تشيبا (title)
        "2023058": "كافاليروفو",  # Kavalerovo: had ريف كافاليروفو (itself)
        "2110460": "يوزاوا",  # Yuzawa: had يوزاوا آكيتا (itself)
        "2111855": "موبارا",  # Mobara: had موبارا، تشيبا (title)
        "2112263": "كيسين-نوما",  # Kesennuma: had كيسين-نوما، مياغي (title)
        "2112309": "كاتسورا",  # Katsuura: had كاتسورا، تشيبا (title)
        "2130146": "كازونو",  # Hanawa: had كازونو، أكيتا (title)
        "2172797": "كيرنز",  # Cairns: had كيرنز، كوينزلاند (title)
        "2403094": "واترلو",  # Waterloo: had واترلو، سيراليون (label)
        "2483668": "غليزان",  # Relizane: had ولاية غليزان (title)
        "2487852": "المرسى الكبير",  # Mers el Kebir: had بلدية المرسى الكبير (title)
        "2498543": "البيض",  # El Bayadh: had ولاية البيض (title)
        "2499193": "الدويرة",  # Douéra: had بلدية دويرة (title)
        "2500017": "الجلفة",  # Djelfa: had ولاية الجلفة (title)
        "2508010": "عين مران",  # ’Aïn Merane: had دائرة عين مران (title)
        "2509031": "أبو الحسن",  # Abou el Hassan: had دائرة أبو الحسن (title)
        "2509377": "صفراء",  # Zafra: had صفراء، بطليوس (itself)
        "2509402": "يكلا",  # Yecla: had يكلا، مرسية (itself)
        "2510392": "توميلوسو",  # Tomelloso: had توميلوسو، سيوداد ريال (itself)
        "2511388": "سان فرناندو",  # San Fernando: had سان فرناندو، قادس (itself)
        "2512282": "بريغو دي قرطبة",  # Priego de Córdoba: had بريغو دي قرطبة، قرطبة (itself)
        "2512340": "بوزوبلانكو",  # Pozoblanco: had بوزوبلانكو، قرطبة (itself)
        "2513601": "مونتيلا",  # Montilla: had مونتيلا، قرطبة (itself)
        "2514073": "مارتوس",  # Martos: had مارتوس، خاين (itself)
        "2514891": "لوركا",  # Lorca: had لوركا، مرسية (itself)
        "2518924": "دايميل",  # Daimiel: had دايميل، سيوداد ريال (itself)
        "2520283": "كانديلاريا",  # Candelaria: had كانديلاريا، سانتا كروث دي تينيريفه (itself)
        "2521582": "أرونا",  # Arona: had أرونا، إسبانيا (itself)
        "2653265": "تشيلسي",  # Chelsea: had تشيلسي، لندن (title)
        "2791067": "مول",  # Mol: had مول، بلجيكا (itself)
        "2817599": "فردن",  # Verden: had فردن نيدرزاكسن (title)
        "3016702": "غاب",  # Gap: had غب بروانس آلب كوت دازور (title)
        "3024266": "كولومب",  # Colombes: had كولومب، أو دو سين (title)
        "3116653": "موانيا",  # Moaña: had موانيا، بونتيفيدرا (itself)
        "3117164": "ماتارو",  # Mataró: had ماتارو، برشلونة (itself)
        "3120811": "إرناني",  # Hernani: had إرناني، إسبانيا (itself)
        "3174051": "مانتوفا",  # Mantua: had مقاطعة مانتوفا (text)
        "3427213": "زاراتي",  # Zárate: had زاراتي، بوينس آيرس (label)
        "3429886": "بوساداس",  # Posadas: had بوساداس، ميسيونيس (label)
        "3430545": "مورون",  # Morón: had مورون، بوينس آيرس (title)
        "3430697": "ميرلو",  # Merlo: had ميرلو، بوينس آيرس (title)
        "3430708": "مرسيدس",  # Mercedes: had مرسيدس، مقاطعة بوينس آيرس (label)
        "3430988": "لوخان",  # Luján: had لوخان، مقاطعة بوينس آيرس (label)
        "3433658": "غواليغوايتشو",  # Gualeguaychú: had جيوليجياشو، انتري ريوس (files)
        "3435261": "كونكورديا",  # Concordia: had كونكورديا، انتري ريوس (title)
        "3436152": "بانفيلد",  # Banfield: had بانفيلد، بوينس آيرس (label)
        "3436199": "أزول",  # Azul: had أزول، مقاطعة بوينس آيرس (label)
        "3440696": "سان كارلوس",  # San Carlos: had سان كارلوس، أوروغواي (label)
        "3440714": "سالتو",  # Salto: had سالتو، أوروغواي (title)
        "3441354": "باندو",  # Pando: had باندو، أوروغواي (label)
        "3442750": "دولوريس",  # Dolores: had دولوريس، أوروغواي (title)
        "3443341": "كارميلو",  # Carmelo: had كارميلو، أوروغواي (label)
        "3450554": "سالفادور",  # Salvador: had سالفادور، باهيا (itself)
        "3514876": "فالادوليد",  # Valladolid: had فالادوليد، المكسيك (label)
        "3521476": "بيهيهيابان",  # Pijijiapan: had ريف بيهيهيابان (itself)
        "3522924": "موتول",  # Motul: had موتول، يوكاتان (label)
        "3524348": "ليناريس",  # Linares: had ليناريس، نويفو ليون (label)
        "3620680": "بلوفيلدز",  # Bluefields: had بلوفيلدز، نيكاراغوا (label)
        "3687238": "قرطاجنة",  # Cartagena: had قرطاجنة، كولومبيا (itself)
        "3691175": "تروخيو",  # Trujillo: had تروخيو، بيرو (title)
        "3835994": "سانتا روزا",  # Santa Rosa: had سانتا روزا، لا بامبا (label)
        "3836669": "سان رافائيل",  # San Rafael: had سان رافائيل، مندوزا (label)
        "3837213": "سان خوان",  # San Juan: had سان خوان، الأرجنتين (title)
        "3837675": "سان فرانسيسكو",  # San Francisco: had سان فرانسيسكو، قرطبة (label)
        "3838854": "ريو غراندي",  # Río Grande: had ريو غراندي، تييرا ديل فويغو (label)
        "3838859": "ريو غاليغوس",  # Río Gallegos: had ريو غاليغوس، سانتا كروز (label)
        "3838874": "ريو كوارتو",  # Río Cuarto: had ريو كوارتو، قرطبة (title)
        "3839307": "روسون",  # Rawson: had روسون، تشوبوت (label)
        "3841956": "بارانا",  # Paraná: had بارانا، انتري ريوس (label)
        "3853354": "جونين",  # Junín: had جونين، مقاطعة بوينس آيرس (label)
        "3855065": "جنرال روكا",  # General Roca: had جنرال روكا، ريو نيغرو (label)
        "3893894": "كونثبثيون",  # Concepción: had كونثبثيون، تشيلي (title)
        "3901435": "فينتو",  # Vinto: had فينتو، بوليفيا (label)
        "3907080": "بوناتا",  # Punata: had بوناتا، بوليفيا (title)
        "3979770": "سابوبان",  # Zapopan: had سابوبان، خاليسكو (title)
        "3987224": "سان فيليبي",  # San Felipe: had سان فيليبي، باخا كاليفورنيا (label)
        "4004898": "إرموسييو",  # Hermosillo: had ارموسييو سونورا (label)
        "4160610": "جوبيتر",  # Jupiter: had جوبيتر، فلوريدا (title)
        "4167178": "أورموند بيتش",  # Ormond Beach: had اورموند بيتش، فلوريدا (title)
        "4172372": "سيباستيان",  # Sebastian: had سيباستيان، فلوريدا (title)
        "4174402": "صنرايز",  # Sunrise: had صنرايز، فلوريدا (title)
        "4250542": "سبرينج فيلد",  # Springfield: had سبرينج فيلد، إلينوي (itself)
        "4280539": "توبيكا",  # Topeka: had توبيكا، كانساس (title)
        "4394870": "ليز ساميت",  # Lee's Summit: had ليز ساميت، ميزوري (title)
        "4499612": "وينستون-سالم",  # Winston-Salem: had وينستون-سالم، كارولاينا الشمالية (title)
        "4509884": "دايتون",  # Dayton: had دايتون، أوهايو (title)
        "4562407": "يورك",  # York: had يورك، بنسلفانيا (title)
        "4740328": "وكساهاتشي",  # Waxahachie: had وكساهاتشي، تكساس (title)
        "4903780": "نورمال",  # Normal: had نورمال، إلينوي (title)
        "4917592": "أندرسون",  # Anderson: had مدينة اندرسون (title)
        "4921402": "هايلاند",  # Highland: had هايلاند ،مقاطعة ليك (title)
        "4984029": "ألندل",  # Allendale: had بلدة ألندل (itself)
        "5139287": "سبرنغفيلد غاردنز",  # Springfield Gardens: had سبرنغفيلد غاردنز، كوينز (title)
        "5165101": "نورواك",  # Norwalk: had نورواك، أوهايو (title)
        "5375911": "مورييتا",  # Murrieta: had مورريتا، ريفيرسيدي، كاليفورنيا (files)
        "5380420": "باسيفيكا",  # Pacifica: had باسيفيكا، سان ماتيو، كاليفورنيا (title)
        "5391710": "سان بيرناردينو",  # San Bernardino: had سان بيرناردينو، كاليفورنيا (itself)
        "5462393": "كلوفيس",  # Clovis: had كلوفيس، نيومكسيكو (title)
        "5589173": "كور دالين",  # Coeur d'Alene: had كويور دي أليني، أيداهو (files)
        "5605242": "ريكسبورغ",  # Rexburg: had ريكسبورغ، أيداهو (title)
        "5655240": "غريت فولز",  # Great Falls: had غريت فولز، مونتانا (title)
        "5746545": "بورتلاند",  # Portland: had بورتلاند، أوريغون (title)
        "5884083": "ألما",  # Alma: had ألما، كيبك (title)
        "5884588": "أموس",  # Amos: had أموس، كيبك (title)
        "5889745": "بيه كومو",  # Baie-Comeau: had بيه كومو، كيبك (title)
        "5898138": "بيل أوي",  # Beloeil: had بيل أوي، كيبك (title)
        "5906267": "بوشرفيل",  # Boucherville: had بوشيفيل، كيبك (files)
        "5914826": "كاندياك",  # Candiac: had كاندياك، كيبك (title)
        "5919566": "شومبلي",  # Chambly: had شومبلي، كيبك (title)
        "5920433": "شاتوغيه",  # Châteauguay: had شاتوغيه، كيبك (title)
        "5940956": "دولار ديزورمو",  # Dollard-Des Ormeaux: had دولار ديزورمو، كيبك (title)
        "5941925": "دورفال",  # Dorval: had دورفال، كيبك (title)
        "5987650": "جولييت",  # Joliette: had جولييت، كيبك (title)
        "5992830": "كيركلاند",  # Kirkland: had كيركلاند، كيبك (title)
        "6049429": "لانغلي",  # Langley: had لانغلي، كولومبيا البريطانية (title)
        "6064180": "ماغوغ",  # Magog: had ماغوغ، كيبك (title)
        "6067494": "ماسكوش",  # Mascouche: had ماسكوش، كيبك (title)
        "6075061": "ميرابيل",  # Mirabel: had ميرابيل، كيبك (title)
        "6138374": "سان هياسنت",  # Saint-Hyacinthe: had سان هياسنت، كيبك (itself)
        "6138617": "سان لازار",  # Saint-Lazare: had سان لازار، كيبك (title)
        "6159905": "سوري",  # Surrey: had سوري، كولومبيا البريطانية (title)
        "6173017": "فال دور",  # Val-d'Or: had فال دور، كيبك (itself)
        "6698121": "تاغواتينغا",  # Taguatinga: had تاغواتينغا، القطاع الفدرالي (title)
        "6765385": "عنة",  # ‘Anah: had مدينة عنة الجديدة (alias)
        "6822153": "أوروما",  # Uruma: had يوروما، أوكيناوا (files)
        "6822158": "مياكوجيما",  # Miyakojima: had مياكوجيما، أوكيناوا (itself)
        "6822216": "كاني",  # Kani: had كاني غيفو (itself)
        "6822217": "مينوكامو",  # Minokamo: had مينوكامو غيفو (itself)
        "6822219": "غوجو",  # Gujō: had غوجو غيفو (itself)
        "6871926": "العلم",  # Al-'Alam: had ناحية العلم (itself)
        "7116866": "فيلا مرسيدس",  # Villa Mercedes: had فيلا مرسيدس، سان لويس (title)
        "7626461": "يارين",  # Yaren: had ضاحية يارين (title)
        "7645166": "سان ميغيل",  # San Miguel: had سان ميغيل، بوينس آيرس (label)
        "8594709": "با ريا",  # Thành Phố Bà Rịa: had ثان فو با ريا (English)
        "9253107": "ديرلوك",  # Dêrelûk Devera Nihêliya: had دیرلوك منطقه نهیلي (title)
        # WP73: a name in another alphabet's letters.
        "97417": "جمجمال",  # Jamjamāl: had چمچمال (title)
        "102744": "رماح",  # Rumāḩ: had Rumāḩ (label)
        "110619": "أبو عريش",  # Abū ‘Arīsh: had ٲبو عريش (title)
        "170959": "داعل",  # Dā‘il: had Dā‘il (title)
        "248923": "عزرا",  # ‘Izrā: had ‘Izrā (English)
        "287832": "إبراء",  # Ibrā’: had Ibrā’ (text)
        "683902": "برايلا",  # Brăila: had براila (title)
        "877178": "كاتيما موليلو",  # Katima Mulilo: had كاتيما مولিلو (title)
        "1061605": "ماناكارا",  # Manakara: had مانakارا (files)
        "1127110": "سربل",  # Sar-e Pul: had سرپل (title)
        "1130490": "بل خمري",  # Pul-e Khumrī: had پل خمری (title)
        "1134720": "لشكر كاه",  # Lashkar Gāh: had لشكرگاه (title)
        "1141089": "غرماتش",  # Ghormach: had غرماچ (itself)
        "1141540": "غريشك",  # Gereshk: had گریشک (itself)
        "1141857": "كرديز",  # Gardez: had گردیز (title)
        "1145352": "شاريكار",  # Charikar: had چاریکار (title)
        "1149698": "فيتشابوري",  # Phetchaburi: had เพชรบุรี (text)
        "1150007": "ترانغ",  # Trang: had ترัง (title)
        "1150490": "تاك",  # Tak: had ตาก (text)
        "1150515": "سورات ثاني",  # Surat Thani: had สุราษฎร์ธานี (label)
        "1150533": "سوكوتاي",  # Sukhothai: had สุโขทัย (text)
        "1150954": "راتشابوري",  # Ratchaburi: had ราชบุรี (text)
        "1150965": "رانونغ",  # Ranong: had ระนอง (text)
        "1151074": "براتشواب خيري خان",  # Prachuap Khiri Khan: had ประจวบคีรีขันธ์ (text)
        "1151426": "فاياو",  # Phayao: had พะเยา (text)
        "1151933": "ناخون سي ثامارات",  # Nakhon Si Thammarat: had นครศรีธรรมราช (label)
        "1152468": "لامفون",  # Lamphun: had ลำพูน (text)
        "1152473": "لامبانغ",  # Lampang: had ลำปาง (text)
        "1152633": "كرابي",  # Krabi: had กระบี่ (text)
        "1153081": "كانتشانابوري",  # Kanchanaburi: had กาญจนบุรี (text)
        "1153090": "كامفاينغ فيت",  # Kamphaeng Phet: had กำแพงเพชร (text)
        "1153557": "تشومفون",  # Chumphon: had ชุมพร (text)
        "1153669": "شيانغ راي",  # Chiang Rai: had เชียงราย (text)
        "1153671": "شيانغ ماي",  # Chiang Mai: had เชียงใหม่ (text)
        "1269126": "جاواد",  # Jāwad: had जावद (English)
        "1283465": "دانكوتا",  # Dhankutā: had ধনকوتा (files)
        "1513966": "كولستان",  # Guliston: had گولستان (title)
        "1604769": "ياسوثون",  # Yasothon: had ยโสธร (text)
        "1604870": "يالا",  # Yala: had ยะลา (title)
        "1605215": "أوتاراديت",  # Uttaradit: had อุตรดิตถ์ (text)
        "1605221": "أوثاي ثاني",  # Uthai Thani: had อุทัยธานี (text)
        "1605279": "ترات",  # Trat: had ตราด (text)
        "1606030": "سورين",  # Surin: had สุรินทร์ (title)
        "1606033": "سوفان بوري",  # Suphan Buri: had สุพรรณบุรี (text)
        "1606586": "ساموت سونغخرام",  # Samut Songkhram: had سامت سongخرام (text)
        "1608539": "ناخون نايوك",  # Nakhon Nayok: had نखون نايوك (text)
        "1720561": "كالابان",  # Calapan: had كالاپان (title)
        "2318123": "يناغوا",  # Yenagoa: had ينагوا (label)
        "2349276": "أسابا",  # Asaba: had أساба (title)
        "2468353": "قفصة",  # Gafsa: had ڤفصة (title)
        "2472431": "بنقردان",  # Ben Gardane: had بنڤردان (title)
        "2497411": "الوادي",  # El Oued: had اﻟﻮادى (title)
        "2958595": "آلباشتاد",  # Albstadt: had آلب‌اشتاد (title)
        "3140084": "ساربسبورغ",  # Sarpsborg: had سارپسبرج (itself)
        "8601412": "سانتو دومينغو إستي",  # Santo Domingo Este: had سانتو دومينغو إيسте (files)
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
        # WP73: another place's name.
        "147105": "শুশা",  # Shusha: had সুসা, Sousse, Tunisia (text)
        "1193745": "নগরনলুয়াকোট",  # Nagar Naluākot: had সুটরিয়া, Sutria, another village of the same union, a few km (text)
        "1249978": "বেনটোটা",  # Bentota: had চেস্কে বুদেজোভিসে, České Budějovice, Czechia, 7,697 km (text)
        "1254331": "তিরুভাল্লুর",  # Tiruvallur: had তিরুভারুর, Thiruvarur, Tamil Nadu, 265 km (text)
        "1269406": "জলগাঁও জামোদ",  # Jalgaon Jamod: had জালগাঁও, Jalgaon, Maharashtra, 101 km (title)
        "1275901": "ভিওয়ান্ডি",  # Bhiwandi: had ভিওয়াদি, Bhiwadi, Rajasthan, 1,063 km (title)
        "1788852": "শিনিং",  # Xining: had জিনিং, Jining, Shandong, 1,339 km (label)
        "1790630": "শিআন",  # Xi’an: had জিয়ান, Ji'an, Jiangxi, 982 km (title)
        "7926419": "পাওটানা হাট",  # Paotana Hat: had Shibdeb, another village of the same union, a few km (text)
        "8096217": "ইস্টভেল",  # Eastvale: had ডেন্টন, Denton, Texas, 1,891 km (text)
        # WP73: not the town's name: an ancient, a former or another language's one, a translation, a district's.
        "1177042": "হাসিলপুর",  # Hasilpur: had হাসিলপোর তেসিল, the tehsil (label)
        "1196292": "লক্ষ্মীপুর",  # Lakshmīpur: had লক্ষ্মীপুর জেলা, the district (title)
        "1265734": "কুলগাম",  # Kulgam: had কুলগাম তহসিল, the tehsil (text)
        "1280517": "নাগ-ছু",  # Nagqu: had নাগ-ছু বিভাগ, the prefecture (title)
        "1336136": "ভোলা",  # Bhola: had ভোলা জেলা, the district (title)
        "1349452": "সাভার",  # Savar: had সাভার উপজেলা, the upazila (alias)
        "2317397": "বান্দুন্দু",  # Bandundu Province: had বান্দুন্দু প্রদেশ, the former province (label)
        "3466779": "কাসকাভেল",  # Cascavel: had র‌্যাটল সাপ, the word "rattlesnake", translated (ear)
        "3530597": "মেক্সিকো সিটি",  # Mexico City: had মেক্সিকো, Mexico, the country (title)
        "5380626": "পাম ডেজার্ট",  # Palm Desert: had পাম মরুভুমি, "palm desert", translated and misspelt (text)
        # WP73: the name with a comment, a title or a place beside it.
        "1039536": "ম্যাসিসে",  # Maxixe: had ম্যাসিসে-মোজাম্বিক (itself)
        "1263080": "মহোও",  # Mhow: had মহোও সেনানিবাস (title)
        "1283613": "ভরতপুর",  # Bharatpur: had ভরতপুর মহানগর (title)
        "1563926": "ট্রা ভিনহ",  # Trà Vinh: had থান্থ ফো ট্রা ভিনহ (files)
        "2407656": "কইদুটাউন-সেফাদু",  # Koidu: had কইদুটাউন- সেফাদু (itself)
        "2640190": "প্লিমস্টক",  # Plymstock: had পলিমস্টক ড্যানস্টোন (alias)
        "2651654": "কামব্রান",  # Cwmbran: had কামব্রান সেন্ট্রাল (itself)
        "6690108": "পঞ্চকুলা",  # Panchkula: had পঞ্চকুলা উপ শহর (itself)
        # WP73: a name in another alphabet's letters.
        "932035": "তেয়াতেয়ানেং",  # Teyateyaneng: had তেয়াতেয়ানeng (files)
        "1192366": "পার-নওগাঁ",  # Pār Naogaon: had Pār Naogaon (text)
        "1205481": "উত্তর চরফ্যাশন",  # Uttar Char Fasson: had Uttar Char Fasson (text)
        "1208011": "বুড়িরচর",  # Burirchar: had Burirchar (text)
        "1212221": "আয়লা পাতাকাটা",  # Ayla Patakata: had Ayla Patakata (text)
        "1337239": "পীরগঞ্জ",  # Pīrgaaj: had Pīrgaaj (text)
        "1462674": "হাটহাজারী",  # Hāthazāri: had Hāthazāri (title)
        "7475889": "তালুকের চরদুয়ানী",  # Taluker Char Doani: had Taluker Char Doani (text)
        "7476237": "নলটোনা",  # Natona: had Natona (text)
        "7483743": "পুঠিয়া",  # Puthia: had Puthia (text)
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
        # WP73: another place's name.
        "92138": "القائم",  # Al Qā’im: had حصیبه, Husaybah, the next town (label)
        "284572": "عطاروت",  # ‘Aţārūt: had قلندیا, Qalandia, the village 1.0 km away (text)
        "866152": "اربونی",  # Erebuni: had دژ اربونی, the Erebuni fortress, a ruin and museum (label)
        "1263214": "میروت",  # Meerut: had مرتا, Merta, Rajasthan, 445 km (title)
        "1275716": "بیهار شریف",  # Bihār Sharīf: had بیهار, Bihar, the state (text)
        "1279681": "چوشو",  # Quxu: had شوی, Gonggar Xoi, a village 10.6 km away (title)
        "1292507": "تانبیوزایات",  # Thanbyuzayat: had تاگونداینگ, Tagundaing, another village (text)
        "1854807": "ناگایو",  # Obita: had ناگانو, Nagano, 870 km (text)
        "2068823": "کالگورلی",  # Kalgoorlie: had گلدفیلدز-اسپرانس, Goldfields-Esperance, the region around it (title)
        "2339354": "ایبادان",  # Ibadan: had ابادان, Abadan, Khuzestan, Iran, 5,275 km (title)
        "2429296": "لای",  # Laï: had لادی, Lodi, New Jersey, 9,357 km (title)
        "3982213": "تکومان",  # Tecomán: had کاندواکان, Cunduacán, Tabasco, 1,133 km (text)
        "4003757": "سیوداد بنیتو خوارس",  # Ciudad Benito Juárez: had خوارز, reads as Ciudad Juárez, Chihuahua, 917 km (title)
        "4013708": "سیوداد خوارس",  # Ciudad Juárez: had no name (title)
        "4377664": "بلو اسپرینگز",  # Blue Springs: had سنت پیترز, Saint Peters, Missouri, 317 km (title)
        "4407237": "سنت پیترز",  # Saint Peters: had بلو اسپرینگز, Blue Springs, Missouri, 317 km (title)
        "4586523": "مولدین",  # Mauldin: had ملدن, Malden, Massachusetts, 1,293 km (files)
        "5431710": "مونتروز",  # Montrose: had مونترو, Montreux, Switzerland, 8,564 km (files)
        "6822182": "یاچیو",  # Yachiyo: had یاشیو, Yashio, Saitama, 28 km (title)
        # WP73: not the town's name: an ancient, a former or another language's one, a translation, a district's.
        "161931": "قزل‌رباط",  # Gyzylarbat: had سردار, Serdar, the name before 2022 (title)
        "163808": "تدمر",  # Tadmur: had پالمیرا, the ancient city, 1.6 km (label)
        "186301": "مومباسا",  # Mombasa: had منباسه, an old Arabic form (title)
        "241131": "ویکتوریا",  # Victoria: had پورت‌ویکتوریا, Port Victoria, the older name (title)
        "289523": "ام صلال محمد",  # Umm Şalāl Muḩammad: had ام صلال, Umm Salal, the municipality around it (title)
        "320995": "بودروم",  # Bodrum: had هالیکارناس, Halicarnassus, the ancient city (title)
        "349653": "صان الحجر",  # Şān al Ḩajar al Qiblīyah: had تانیس, Tanis, the ancient city (text)
        "355595": "اهناسیا",  # Ihnāsyā al Madīnah: had هراکلئوپولیس, Heracleopolis, the ancient city (label)
        "601475": "کوراوغلو",  # Görogly: had تخته, Tagta, the former name (title)
        "699553": "زویاهل",  # Zvyahel: had نوووهراد-وولینسکیی, Novohrad-Volynskyi, the name before 2022 (title)
        "704422": "پوکرووسک",  # Pokrovsk: had کراسنوارمیسک, Krasnoarmiisk, the name before 2016 (title)
        "707688": "چورنومورسک",  # Chornomors’k: had ایلیچیفسک, Illichivsk, the name before 2016 (title)
        "709354": "تورتسک",  # Toretsk: had دزرژینسک, Dzerzhynsk, the name before 2016 (title)
        "709932": "کامیانسکه",  # Kamyanske: had دنیپرودزرژینسک, Dniprodzerzhynsk, the name before 2016 (title)
        "710554": "شپتیتسکی",  # Sheptytskyi: had چروونوهراد, Chervonohrad, the name before 2024 (title)
        "745028": "ازمیت",  # İzmit: had نیکومدیا, Nicomedia, the ancient city (label)
        "1216311": "قرشی",  # Qarshi: had نخشب, Nakhshab, the medieval name (title)
        "1519948": "قونایف",  # Konayev: had قپچاقای, Kapchagay, the name before 2022 (title)
        "1797333": "چوفو",  # Qufu: had تایفو, reads as "Taifu" (files)
        "2477528": "تازولت",  # Tazoult-Lambese: had لامبایزیس, Lambaesis, the ancient city (label)
        "3084840": "استارگارد",  # Stargard: had استارگارت اشچچینسکی, Stargard Szczeciński, the name before 2016 (text)
        "3979673": "سیواتانخو",  # Ixtapa-Zihuatanejo: had خوزه ازوتا, José Azueta, the municipality's former name (text)
        "4945121": "نیوبدفورد",  # New Bedford: had بدفورد جدید, the name translated, "new Bedford" (title)
        "5115962": "ایست ماساپکوا",  # East Massapequa: had ایست, "East", half of the name (title)
        "5349803": "فوت هیل فارمز",  # Foothill Farms: had فوت هیل, half of the name (text)
        "6992326": "موهالی",  # Mohali: had اجیتگارا, Ajitgarh, another name of it (text)
        # WP73: the name with a comment, a title or a place beside it.
        "161974": "برکت",  # Bereket: had برکت ترکمنستان (title)
        "162099": "بزمین",  # Abadan: had آبادان اترپ (title)
        "163915": "صوران",  # Şūrān: had صوران سوریه (title)
        "280425": "عالیه",  # Aley: had عالیه لبنان (title)
        "281161": "بریج",  # Al Burayj: had اردوگاه البریج (title)
        "744092": "قره‌سو",  # Karasu: had قره سو ترکیه (title)
        "789225": "میتروویتسا",  # Mitrovicë: had کوسوفسکا متروویسا (title)
        "935214": "سن-پیر",  # Saint-Pierre: had سن پیر رئونیون (title)
        "935221": "سن پول",  # Saint-Paul: had سن پول رئونیون (itself)
        "1168166": "پهالیه",  # Phalia: had تحصیل پهالیه (text)
        "1182665": "بهیره",  # Bhera: had تحصیل بهیره (text)
        "1207337": "چاندپور",  # Chāndpur: had چاندپور صدر (title)
        "1262578": "مکتسر",  # Muktsar: had سری موکستار صاحیب (title)
        "1269920": "هوبلی",  # Hubballi: had هوبلی -دارودا (text)
        "1278676": "اناندپور",  # Anandpur: had اناندپور سهیب (itself)
        "1279135": "اکبرپور",  # Akbarpur: had اکبرپور کنپور دهات (title)
        "1280281": "چامدو",  # Qamdo: had چنگوان چامدو (label)
        "1349452": "ساور",  # Savar: had ساور اوپازیلا (itself)
        "1564046": "ترانگ بانگ",  # Trảng Bàng: had منطقهٔ ترانگ بانگ (text)
        "1734539": "باو",  # Bau: had باو ساراواک (itself)
        "1795184": "شیلونگ",  # Shilong: had شیلونگ گوانگدونگ (itself)
        "1798655": "پینگشیانگ",  # Pingxiang: had پینگشیانگ گوانگشی (title)
        "2156578": "کوه مارتا",  # Mount Martha: had کوه مارتا ویکتوریا (itself)
        "2461034": "آندرامبوکان",  # Andéranboukan: had دایره آندرامبوکان (itself)
        "2647227": "هینور",  # Heanor: had هینور و لوسکو (text)
        "2651241": "دینینگتون",  # Dinnington: had دینینگتون سنت جونز (text)
        "2656039": "بدلینگتون",  # Bedlington: had وست بدلینگتون (text)
        "2656847": "آترتون",  # Atherton: had آترتون گریتر منچستر (itself)
        "3645213": "کورو",  # Coro: had سانتا آنا دکورو (title)
        "3981885": "تکیلا",  # Tequila: had سانتیاگو تکیلا (title)
        "4832038": "گلیندیل هایتس",  # Glendale Heights: had گلیندیل هایتس ایلینوی (itself)
        "5095325": "اونول",  # Avenel: had اونول نیوجرسی (itself)
        "5116004": "ایست پاچ‌آگ",  # East Patchogue: had ایست پاچ‌آگ نیویورک (itself)
        "5116508": "المونت",  # Elmont: had المونت نیویورک (itself)
        "5642934": "بیوت",  # Butte: had بوت-سیلور باو (title)
        "6087701": "نیومارکت",  # Newmarket: had نیومارکت در کانادا (title)
        "6544577": "باری گوتیک",  # Barri Gòtic: had گوتیک کوآرتر بارسلون (title)
    },
    "fr": {
        "359783": "Assiout",  # Assiut: GeoNames had no French name
        "1736376": "Kota Bharu",  # GeoNames had the variant Kota Bahru
        # WP73: another place's name.
        "879431": "Victoria Falls",  # Victoria Falls: had Chutes Victoria, the waterfall (title)
        "895953": "Zambezi",  # Zambezi: had Zambèze, the river (label)
        "1078171": "Brickaville (Vohibinany)",  # Ampasimanolotra: had Vohibinany, a name of its own beside it, 163 km (alias)
        "1183883": "Bahawalnagar",  # Bahawalnagar: had Bahawâlpur, 166 km (title)
        "1787824": "Tongshan",  # Tongshan: had Xuzhou, 12 km (title)
        "2270978": "Belém",  # Belém: had Tour de Belém, the tower (title)
        "2295458": "Sekondi-Takoradi",  # Sekondi-Takoradi: had Sékondi, 5 km, a row of its own (alias)
        "3073789": "Karviná",  # Karviná: had Fryštát, a quarter of the town (title)
        "3089658": "Oświęcim",  # Oświęcim: had Auschwitz, in French this name is the camp (title)
        "3110458": "San Lorenzo de El Escorial",  # San Lorenzo de El Escorial: had El Escorial, 2 km, a row of its own (label)
        "3184497": "Peqin",  # Peqin: had Pekin, Beijing, 7,700 km, but for an accent (title)
        "3429732": "Puerto Rico",  # Puerto Rico: had Porto Rico, the island, in French, 5,174 km (title)
        "3442585": "Florida",  # Florida: had Floride, the US state, in French (title)
        "3689560": "Armenia",  # Armenia: had Arménie, the country, in French (label)
        "3867291": "Filadelfia",  # Filadelfia: had Philadelphie, Philadelphia, United States, 7,102 km (title)
        "5373492": "Jurupa Valley",  # Jurupa Valley: had Mira Loma, 3 km, today a part of the city (title)
        "5855927": "Hilo",  # Hilo: had Baie de Hilo, the bay it lies on (title)
        "6087892": "Niagara Falls",  # Niagara Falls: had Chutes Niagara, the waterfall (title)
        # WP73: not the town's name: an ancient, a former or another language's one, a translation, a district's.
        "88962": "Al Jawf",  # Al Jawf: had El Giof, the Italian spelling (title)
        "293253": "Jaffa",  # Jaffa: had Jophé, the biblical name, misspelt (Joppé) (title)
        "295365": "Daliat el Karmel",  # Daliyat al Karmel: had Ir ha-Karmel, the name of a town that was undone in 2008 (title)
        "298333": "Şanlıurfa",  # Şanlıurfa: had Édesse, its ancient name, Edessa (title)
        "304531": "Mersin",  # Mersin: had Myrte, a translation: "myrtle" (title)
        "321426": "Bergama",  # Bergama: had Pergame, its ancient name, Pergamon (title)
        "692975": "Kadiïvka",  # Kadiyivka: had Stakhanov, its former name (title)
        "705797": "Khrestivka",  # Khrestivka: had Kirovske, its former name (title)
        "745026": "İznik",  # İznik: had Nicée, its ancient name, Nicaea (title)
        "1006984": "East London",  # East London: had KuGompo City, a new official name (title)
        "1562414": "Vũng Tàu",  # Vũng Tàu: had Cap-Saint-Jacques, its colonial name (title)
        "1790587": "Xiangyang",  # Xiangyang: had Xiangfan, its former name (title)
        "2065594": "Mount Isa",  # Mount Isa: had Mont Isa, a translation of Mount (title)
        "2156643": "Mount Gambier",  # Mount Gambier: had Mont Gambier, a translation of Mount (title)
        "2217362": "Gharyan",  # Gharyan: had Garyan, the Italian spelling (title)
        "2218840": "Beni Walid",  # Bani Walid: had Beni Ulid, the Italian spelling (title)
        "2397169": "Ntoum",  # Ntoum: had Nkan, not a name of it that I could find (title)
        "2484187": "Raïs Hamidou",  # Rais Hamidou: had Pointe-Pescade, its colonial name (title)
        "2491911": "Khemis Miliana",  # Khemis Miliana: had Affreville, its colonial name (title)
        "2508275": "Aïn Benian",  # ’Aïn Benian: had Guyoville, its colonial name, misspelt (Guyotville) (title)
        "2803723": "Zülpich",  # Zülpich: had Tolbiac, its Roman name, Tolbiacum (title)
        "3028263": "Castres",  # Castres: had Castres-sur-l'Agout, a longer name the town does not use (title)
        "3178999": "Cerveteri",  # Cerveteri: had Chisra, its Etruscan name (label)
        "3435963": "Coronel Brandsen",  # Coronel Brandsen: had Colonel Brandsen, a translation of Coronel (text)
        "3439748": "Trinidad",  # Trinidad: had Trinité, a translation: "Trinity" (title)
        "3853510": "Jesús María",  # Jesús María: had Jésus-María, a translation (title)
        "4174317": "Sun City Center",  # Sun City Center: had Greater Sun Center, an old name of the census place (alias)
        "4563243": "Carolina",  # Carolina: had Caroline, a translation (title)
        "5344817": "East Rancho Dominguez",  # East Rancho Dominguez: had East Compton, its former name (title)
        "5352963": "Goleta",  # Goleta: had Goélette, a translation: "schooner" (title)
        "5991055": "Kenora",  # Kenora: had Portage-aux-Rats, its former name (it is Rat Portage) (title)
        "6151350": "Sorel-Tracy",  # Sorel-Tracy: had Sorel, the name before the merger (title)
        "6155721": "Saint Catharines",  # St. Catharines: had Sainte-Catharine, a saint made a woman (title)
        "8030223": "Musina",  # Musina: had Messina, its old spelling, Messina, which it left in 2003 (title)
        "10630449": "Sunshine Coast",  # Sunshine Coast: had Côte du Soleil, a translation: "Sun Coast" (title)
        # WP73: the name with a comment, a title or a place beside it.
        "285111": "Béthanie",  # Al ‘Ayzarīyah: had Béthanie (Lazare) (title)
        "589426": "Pirita",  # Pirita: had Arrondissement de Pirita (alias)
        "589947": "Nõmme",  # Nõmme: had Arrondissement de Nõmme (title)
        "590775": "Lasnamäe",  # Lasnamäe: had Arrondissement de Lasnamäe (title)
        "794965": "Mustamäe",  # Mustamäe: had Arrondissement de Mustamäe (title)
        "795155": "Kesklinn",  # Kesklinn: had Arrondissement de Kesklinn (label)
        "1280517": "Nagchu",  # Nagqu: had Préfecture de Nagchu (alias)
        "1563926": "Trà Vinh",  # Trà Vinh: had Thanh pho Tra Vinh (title)
        "1621020": "Aranyaprathet",  # Aranyaprathet: had Amphoe Aranyaprathet (title)
        "1647142": "Cianjur",  # Cianjur: had Kabupaten de Cianjur (title)
        "1671467": "Neihu",  # Neihu: had District de Neihu (title)
        "1798636": "Pingyao",  # Gutao: had Xian de Pingyao (title)
        "1802656": "Longgang",  # Longgang: had District de Longgang (title)
        "1816373": "Bijie",  # Bijie: had Préfecture de Bijie (title)
        "1843082": "Gapyeong",  # Gapyeong: had District de Gapyeong (title)
        "1855078": "Noda",  # Noda: had Noda-Shi (title)
        "2646003": "Islington",  # Islington: had District londonien d'Islington (title)
        "2911288": "Hambourg-Mitte",  # Hamburg-Mitte: had Arrondissement de Hambourg-Mitte (title)
        "2911296": "Hambourg-Altona",  # Altona: had Arrondissement dAltona (label)
        "3174380": "Macerata",  # Macerata: had Province de Macerata (title)
        "3654410": "Manta",  # Manta: had Manta Ecuador (title)
        "6544104": "Sants-Montjuïc",  # Sants-Montjuïc: had District de Sants-Montjuïc (alias)
        "6697759": "Dublin Sud",  # South Dublin: had Comté de Dublin Sud (itself)
        "8354626": "Hambourg-Nord",  # Hamburg-Nord: had Arrondissement de Hambourg-Nord (title)
        "8435738": "Haabersti",  # Haabersti: had Arrondissement de Haabersti (label)
        "8435741": "Tallinn-Nord",  # Põhja-Tallinn: had Arrondissement de Tallin-Nord (alias)
        "8948694": "V.S.K.Valasai",  # V.S.K.Valasai (Dindigul-Dist.): had V.S.K.Valasai (Dindigul-Dist.) (title)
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
        # WP73: another place's name.
        "215976": "इलेबो",  # Ilebo: had कनंगा, Kananga, DR Congo, 267 km (label)
        "216449": "गांदाजीका",  # Gandajika: had इलेबो, Ilebo, DR Congo, 459 km (label)
        "1257093": "सावर",  # Sawar: had सरवाड़, Sarwar, bundled, 55 km (text)
        "1794903": "शीयान",  # Shiyan: had शियान, Xi'an, 248 km (text)
        "2224827": "न्गाउंडेरे",  # Ngaoundéré: had गोंडिया, Gondia, Maharashtra, India, 7,294 km (label)
        "2316748": "बोलोबो",  # Bolobo: had क्वामोउथ, Kwamouth, DR Congo, about 113 km (label)
        "2325506": "ओटान अयेग्बाजू",  # Otan Ayegbaju: had ओटा, Ota, Ogun State, 222 km (label)
        "2556464": "अज़रू",  # Azrou: had एज़ोव, reads as Azov, Russia, 4,016 km (files)
        "2778067": "ग्रात्स",  # Graz: had इनेरे श्टाट, Innere Stadt, the inner district of Graz (text)
        "2824801": "ज़ुल्सबाख-रोज़ेनबर्ग",  # Sulzbach-Rosenberg: had ज़ुल्सबाख, Sulzbach, Saarland, 340 km (files)
        "5324200": "एंटिओक",  # Antioch: had अन्ताकिया, ancient Antioch (Antakya), Turkey, 11,458 km (text)
        "6185607": "यॉर्कटन",  # Yorkton: had यॉर्कटाउन, Yorktown, another North American name (label)
        # WP73: not the town's name: an ancient, a former or another language's one, a translation, a district's.
        "169304": "जबला",  # Jablah: had गाबाला, Gabala, the ancient name (also a city in Azerbaijan) (files)
        "359304": "बल्तीम",  # Balţīm: had अल-बर्लस, El Burullus, the name of the row's item Q2510445 (files)
        "400809": "बाक़िरशहर",  # Bāqershahr: had बाग-ए-शहर (text)
        "465543": "ज़ाइन्स्क",  # Zainsk: had ज़ाय (files)
        "580850": "आर्स्क",  # Arsk: had अर्चा (files)
        "617026": "अबोव्यान",  # Abovyan: had अबवानबारेव वॉनक (text)
        "633591": "टूसुला",  # Tuusula: had हिर्ल्यो, Hyrylä, the municipality's centre village (files)
        "1220747": "बाख़्तर",  # Bokhtar: had क़ुरग़ोनतेप्पा (title)
        "1254089": "तुमकूर",  # Tumkūr: had तुमाकुरु, its new name, not the one the app shows in English (title)
        "1259385": "पोर्ट ब्लेयर",  # Port Blair: had श्री विजयपुरम, its name since 2024, not the one the app shows in English (title)
        "1261721": "नसरुल्लागंज",  # Nasrullāhganj: had भैरुंडा, its new name, not the one the app shows in English (title)
        "1268266": "कामां",  # Kāman: had कामवन, its old name (text)
        "1279396": "माउंट आबू",  # Ābu: had आबू राज (title)
        "1283401": "गौर",  # Gaur: had राष्ट्रीय युवा शक्ति संगठन (text)
        "1283499": "अमरगढ़ी",  # Amargaḍhi̇̄: had दादेलधुरा (text)
        "1605245": "उबोन रत्चथानी",  # Ubon Ratchathani: had उप्पल राजधानी (files)
        "1854186": "ओमाची",  # Ōmachi: had ओ, Ō, a dissolved municipality (the row's item Q11437983) (files)
        "2876187": "लोएने",  # Löhne: had लोएने-ऑर्ट (files)
        "3182884": "आरेत्सो",  # Arezzo: had अरेटियम (text)
        "3347019": "मोसामेदेस",  # Mossamedes: had नामईबे (files)
        "3658666": "क्वेंका",  # Cuenca: had तुमेबाम्बा (label)
        "3664464": "क्रुज़ेइरो दो सुल",  # Cruzeiro do Sul: had सदर्न क्रॉस (text)
        "5373492": "जरुप्पा वैली",  # Jurupa Valley: had मीरा लोमा, Mira Loma, one community inside the city (label)
        # WP73: the name with a comment, a title or a place beside it.
        "146638": "एगकोमी",  # Égkomi: had एगकोमी अमोखोस्तू (itself)
        "463829": "ज़ेलेनोग्राद",  # Zelenograd: had ज़ेलेनोग्रेडस्की एडमिनिस्ट्रेटिव ऑकरुग (files)
        "890983": "गोक्वे",  # Gokwe: had गोक्वे केंद्र (itself)
        "1207337": "चाँदपुर",  # Chāndpur: had चाँदपुर सदर उपज़िला (label)
        "1253559": "वाघोडीया",  # Vāghodia: had वाघोडीया आईएनए (text)
        "1279715": "शिगात्से",  # Rikaze: had शिगात्से विभाग (text)
        "1280517": "नगचु",  # Nagqu: had नगचु विभाग (itself)
        "1349452": "सावर",  # Savar: had साभार उपज़िला (text)
        "2327879": "ऑफा",  # Offa: had इजागबो ऑफा (label)
        "2395915": "अबोमी",  # Abomey: had अबोमी का राज महल (text)
        "2519402": "सियुदाद रेआल",  # Ciudad Real: had सियुदाद रेआल नगर (label)
        "2641617": "न्यू मॉल्डन",  # New Malden: had नया मॉल्डन (title)
        "2641673": "न्यूकैसल अपॉन टाइन",  # Newcastle upon Tyne: had न्यूकैसल अपॉन टाइन नोड (text)
        "2654269": "बर्नहैम-ऑन-सी",  # Burnham-on-Sea: had बर्नहैम-ऑन-सी और हाईब्रिज (itself)
        "3521108": "प्रोग्रेसो",  # Progreso: had प्रोग्रेसो यूकाटन (itself)
        "3522924": "मोटुल",  # Motul: had मोटुल यूकाटन (itself)
        "3619267": "एल विएहो",  # El Viejo: had स्यूदाद एल विएहो (alias)
        "6090785": "नॉर्थ वैंकूवर",  # North Vancouver: had डिस्ट्रिक्ट ऑफ़ नॉर्थ वैंकूवर (text)
        "6244895": "अपर हट",  # Upper Hutt: had ऊपरी हट (files)
        "8521418": "एस्पार्गोस",  # Espargos: had सिडाडे दे एस्पार्गोस (label)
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
        # WP73: another place's name.
        "147105": "Shusha",  # Shusha: had Susa, the ancient city in Iran and an Italian town (title)
        "1787824": "Tongshan",  # Tongshan: had Xuzhou, 12 km (label)
        "3429732": "Puerto Rico",  # Puerto Rico: had Puerto Riko, Puerto Rico, the island, 5,174 km (text)
        "3465059": "Cubatão",  # Cubatão: had Kuba, Cuba, the country (Kuba in Indonesian) (title)
        # WP73: not the town's name: an ancient, a former or another language's one, a translation, a district's.
        "321426": "Bergama",  # Bergama: had Pergamum, the ancient city (text)
        "745026": "İznik",  # İznik: had Nicea, Nicaea, the ancient city (title)
        "1790587": "Xiangyang",  # Xiangyang: had Xiangfan, the name before 2010 (title)
        "2218840": "Bani Walid",  # Bani Walid: had Beni Ulid, the Italian colonial spelling (label)
        "3435264": "Concepción del Uruguay",  # Concepción del Uruguay: had Konsepsi del Uruguay, "conception", translated (English)
        "3435352": "Colón",  # Colón: had Kolon, the word for the colon (text)
        "3435963": "Coronel Brandsen",  # Coronel Brandsen: had Kolosel Brandsen, "colonel", misspelt (English)
        "3438735": "Encarnación",  # Encarnación: had Enkarnasi, "incarnation", translated (title)
        "3438834": "Concepción",  # Concepción: had Konsepsi, "conception", translated (label)
        "3439101": "Ciudad del Este",  # Ciudad del Este: had Kota del Este, half translated (title)
        "3466779": "Cascavel",  # Cascavel: had Ular derik, the word for rattlesnake (English)
        "3572375": "Freeport",  # Freeport: had Pelabuhan Bebas, "a free port", translated (title)
        "3893894": "Concepción",  # Concepción: had Konsepsi, "conception", translated (title)
        "7529299": "Tuban",  # Tuban: had Tubangerya (title)
        # WP73: the name with a comment, a title or a place beside it.
        "309647": "Ağrı",  # Ağrı: had Provinsi Ağrı (title)
        "740483": "Rize",  # Rize: had Provinsi Rize (title)
        "750938": "Bayburt",  # Bayburt: had Provinsi Bayburt (title)
        "1563926": "Tra Vinh",  # Trà Vinh: had Thanh pho Tra Vinh (label)
        "1627549": "Serang",  # Serang: had Kabupaten Serang (label)
        "1636722": "Malang",  # Malang: had Kabupaten Malang (label)
        "1637090": "Lumajang",  # Lumajang: had Kabupaten Lumajang (title)
        "1639900": "Klaten",  # Klaten: had Kabupaten Klaten (title)
        "1671467": "Neihu",  # Neihu: had Distrik Neihu (English)
        "1700360": "Mati",  # Mati: had Kota Mati (title)
        "2317397": "Bandundu",  # Bandundu Province: had Provinsi Bandundu (label)
        "2476301": "Tindouf",  # Tindouf: had Provinsi Tindouf (title)
        "2613102": "Sønderborg",  # Sønderborg: had Munisipalitas Sønderborg (English)
        "2614600": "Rødovre",  # Rødovre: had Munisipalitas Rødovre (English)
        "2620425": "Herning",  # Herning: had Munisipalitas Herning (alias)
        "2621356": "Glostrup",  # Glostrup: had Munisipalitas Glostrup (English)
        "2624341": "Ballerup",  # Ballerup: had Munisipalitas Ballerup (English)
        "2624843": "Allerød",  # Allerød: had Munisipalitas Allerød (English)
        "2624906": "Albertslund",  # Albertslund: had Munisipalitas Albertslund (English)
        "3622247": "Limón",  # Limón: had Provinsi Limón (title)
        "13680164": "Nusantara",  # Nusantara: had Ibu Kota Negara Nusantara (title)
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
        # WP73: another place's name.
        "308224": "Kemalpaşa",  # Kemalpaşa: had Karabel, a mountain pass south of the town (title)
        "787157": "İpek",  # Pejë: had Peç, Pécs, Hungary, 413 km (title)
        "3184497": "Peklin",  # Peqin: had Pekin, Beijing (Pekin in Turkish), 7,700 km (title)
        "3429732": "Puerto Rico",  # Puerto Rico: had Porto Riko, the island of Puerto Rico, 5,174 km (text)
        "3689560": "Armenia",  # Armenia: had Ermenistan, Armenia, the country, 12,163 km (title)
        # WP73: not the town's name: an ancient, a former or another language's one, a translation, a district's.
        "56335": "Cevher",  # Jawhar: had Cavcavcal, a garbled word (title)
        "148354": "Beylegan",  # Beylagan: had Beylaganlı, "a person from Beylagan" (title)
        "258576": "Larisa",  # Lárisa: had Yenişehir, its Ottoman name (title)
        "278913": "Nabatiye",  # Nabatîyé et Tahta: had Nabatiye ve Tahta, Arabic et-Tahta (the lower) read as French "et" (title)
        "295365": "Daliyat el-Karmel",  # Daliyat al Karmel: had Kurmul City, "Carmel City", the merged town of 2003 to 2008, garbled (label)
        "521118": "Nijnekamsk",  # Nizhnekamsk: had Tübenkama, the Tatar name (title)
        "584716": "Göygöl",  # Goygol: had Xanlar, its name until 2008, in Azerbaijani letters (label)
        "593672": "Utena",  # Utena: had Utena ili, the county (title)
        "667873": "Satmar",  # Satu Mare: had Szatmárnémeti, the Hungarian name (title)
        "682321": "Cernavodă",  # Cernavodă: had Boğazköy, its Ottoman name (title)
        "730565": "Karlova",  # Karlovo: had Karlıova, Karlıova in Bingöl (label)
        "784097": "Vıçıtırın",  # Vushtrri: had Vuçitërn, the Albanian name (title)
        "1219002": "Kerki",  # Kerki: had Atamurat, its former name, given in 1999 (title)
        "2317397": "Bandundu",  # Bandundu Province: had Bandundu Bölgesi, the former province (title)
        "2624341": "Ballerup",  # Ballerup: had Ballerup Belediyesi, the municipality (title)
        "3530597": "Meksiko",  # Mexico City: had Ciudad de Mexico, the Spanish name (title)
        "4148411": "Boca Raton",  # Boca Raton: had WTA Boca Raton, a tennis tournament (title)
        # WP73: the name with a comment, a title or a place beside it.
        "712160": "Akkerman",  # Bilhorod-Dnistrovskyi: had Turla Akkerman (text)
        "1563926": "Trà Vinh",  # Trà Vinh: had Thanh pho Tra Vinh (title)
        "2686657": "Örebro",  # Örebro: had Örebro İsveç (title)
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
# city's English name; where the right name was certain it is in NAME_FIXES instead. No id may be in both. A name GeoNames
# would give a city is dropped the same way (ar, bn: finished_names).
NAME_DROPS = {
    "ar": {
        # WP73 (22 December 2026).
        "3836620": "San Ramon de la Nueva Oran: GeoNames had Oran's name, the Algerian city's; the right one would come before San Ramon in California for a person who types that",
    },
    "bn": {
        # WP73 (22 December 2026).
        "1185108": "Shibganj: GeoNames had it in Latin letters; the larger Shibganj, 123 km away in the same division, has no Bengali name, and this one would answer for it",
        "1194041": "Mohammadpur: GeoNames had it in Latin letters; the well-known one is a part of Dhaka, 224 km away and not in the list, and this one would answer for it",
    },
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
        # WP73 (22 December 2026).
        "1257093": "Sawar: the label is Sarwar, a town 55 km away; the item is Sarwar's",
        "1594402": "An Khe: the item and its label are An Tuc's, a commune about 560 km away",
        "3534749": "San German: the label is Urbano Noris, the municipality around it",
        "8504959": "Finlyandskiy: the item and its label are the Finland Station's",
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
        # WP73 (22 December 2026).
        "197335": "Upper Gilgil: the label is Gilgil, a town 33 km away",
        "1274468": "Chetwayi: the label is Chavakkad, the municipality beside it",
        "1514883": "Qayroqqum: the label is Guliston, the town's new name and that of a city in Uzbekistan 90 km away",
        "1786778": "Yezhou: the label leaves out the y and reads as Ezhou, 490 km away",
        "2213695": "Qasr al Qarabulli: the label is Qasr Khiyar, a town beside it",
        "2400555": "Franceville: the label is Bolobo, a town in the DR Congo 300 km away",
        "6648023": "Shuifu: the item and its label are Xiangjiaba's, a town 10 km away",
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
        # WP73 (22 December 2026).
        "463829": "Zelenograd: the label is its district's adjective, all but the name of Zelenogradsk",
        "1274468": "Chetwayi: the label is Chavakkad, the municipality beside it",
        "1279681": "Quxu: the label is Gonggar Xoi, a town 11 km away",
        "1857046": "Minoh: the label is Mino, a city in Gifu 153 km away",
        "3026613": "Charleville-Mezieres: the label is Charleville, one half of it",
        "3350917": "Cambundi Catembo: the label is half of the name, misspelt",
        "3645527": "Ciudad Ojeda: the label is Ciudad Urdaneta, not a name of this city",
        "3882428": "Los Angeles (Chile): the label adds Villa",
        "6648023": "Shuifu: the item and its label are Xiangjiaba's, a town 10 km away",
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


# --- Arabic's letters ---
# A few of GeoNames' Arabic names were typed on a Persian keyboard (فوکویاما), whose yeh and kaf an Arabic reader sees at
# once, and some end in a hidden mark that sets the writing's direction. arabic_name puts both right. Vowel marks stay: they
# are right, and the one in عمّان tells Amman from Oman.
ARABIC_FOLD = {chr(0x06CC): chr(0x064A), chr(0x06A9): chr(0x0643)}


def arabic_name(name: str) -> str:
    """[name] with Arabic's yeh and kaf for a Persian keyboard's, no hidden direction mark and plain spaces."""
    s = "".join(c for c in name if c not in DIRECTION_MARKS).translate(str.maketrans(ARABIC_FOLD))
    return " ".join(s.split())


LETTER_RULES = {"ar": arabic_name, "ur": urdu_name}


def finished_names(lang: str, names: dict, bundled) -> dict:
    """[names], geonameId -> the name GeoNames gave, as [lang]'s file holds them: Arabic's and Urdu's in their own letters,
    without the names of NAME_DROPS, and the hand-checked names of NAME_FIXES over them, which win over whatever GeoNames
    offered."""
    rule = LETTER_RULES.get(lang, str)
    out = {gid: rule(name) for gid, name in names.items()}
    for gid in NAME_DROPS.get(lang, {}):
        if gid not in bundled:
            print(f"name drop {lang} {gid} not applied: the city is not in the bundle", file=sys.stderr)
        out.pop(gid, None)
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
            if lang == "ar" and arabic_name(name) != name:
                sys.exit(f"name fix {lang} {gid} ({name!r}) is not written in Arabic's letters")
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

    # Nothing is downloaded or written on an argument this script does not know: a flag that is not --wikidata-only,
    # --urdu-only or --geonames-only, or more than one argument, or an alternate-names file that is not there.
    offline = sys.argv[1:] in (["--wikidata-only"], ["--urdu-only"], ["--geonames-only"])
    if len(sys.argv) > 2 or (len(sys.argv) == 2 and not offline
                             and (sys.argv[1].startswith("-") or not os.path.isfile(sys.argv[1]))):
        sys.exit(__doc__)

    if offline:
        with open(OUT, encoding="utf-8") as fh:
            bundled_rows = list(csv.DictReader(fh))
        if sys.argv[1] == "--wikidata-only":
            write_wikidata_names({r["id"]: (r["name"], float(r["lat"]), float(r["lon"])) for r in bundled_rows})
        else:
            finished = {}
            for lang in ["ur"] if sys.argv[1] == "--urdu-only" else LANGS:
                with open(f"{OUT_DIR}/city-names-{lang}.csv", encoding="utf-8") as fh:
                    names = {r["id"]: r["name"] for r in csv.DictReader(fh)}
                finished[lang] = finished_names(lang, names, {r["id"] for r in bundled_rows})
            for lang, names in finished.items():
                write_names(lang, names)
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


if __name__ == "__main__":
    main()
