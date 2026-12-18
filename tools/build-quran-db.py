#!/usr/bin/env python3
"""Build shared/src/commonMain/composeResources/files/quran.db from Tanzil, Tanzil translations
and the Madinah Mushaf page layout. Standard library only. Run from anywhere:

    python3 tools/build-quran-db.py            # download (cached), build, verify
    python3 tools/build-quran-db.py --verify   # verify an existing quran.db only

Sources are listed in docs/superpowers/specs/2026-09-07-taqwa-quran-reader-design.md §3.1; their
licences as they stand are in docs/ATTRIBUTION.md.
"""
from __future__ import annotations

import argparse
import json
import re
import sqlite3
import sys
import unicodedata
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CACHE = ROOT / "tools" / "cache"
OUT = ROOT / "shared" / "src" / "commonMain" / "composeResources" / "files" / "quran.db"
USER_VERSION = 8

TANZIL_TEXT = "https://tanzil.net/pub/download/index.php?quranType={kind}&marks=true&sajdah=true&rub=true&tatweel=false&outType=txt-2&agree=true"
TANZIL_TRANS = "https://tanzil.net/trans/?transID={id}&type=txt"
TANZIL_META = "https://tanzil.net/res/text/metadata/quran-data.xml"
LAYOUT = "https://raw.githubusercontent.com/zonetecde/mushaf-layout/refs/heads/main/mushaf/page-{n:03d}.json"

# id, language, name, translator, kind. A translation's name is its own title in its own language
# or its translator's name in the language's script; Malay's is the translator's, since Tanzil names
# no edition of Tafsir Pimpinan Ar-Rahman and the repaired text below is not JAKIM's.
TRANSLATIONS = [
    ("en.sahih", "en", "Saheeh International", "Saheeh International", "translation"),
    ("ar.muyassar", "ar", "التفسير الميسر", "مجمع الملك فهد لطباعة المصحف الشريف", "tafsir"),
    ("id.indonesian", "id", "Terjemahan Kementerian Agama", "Kementerian Agama Republik Indonesia", "translation"),
    ("ur.junagarhi", "ur", "ترجمہ محمد جوناگڑھی", "محمد جوناگڑھی", "translation"),
    ("bn.bengali", "bn", "মুহিউদ্দীন খান", "মুহিউদ্দীন খান", "translation"),
    ("tr.diyanet", "tr", "Diyanet İşleri", "Diyanet İşleri Başkanlığı", "translation"),
    ("fr.hamidullah", "fr", "Muhammad Hamidullah", "Muhammad Hamidullah", "translation"),
    ("fa.khorramdel", "fa", "مصطفی خرمدل", "مصطفی خرمدل", "translation"),
    ("ms.basmeih", "ms", "Abdullah Muhammad Basmeih", "Abdullah Muhammad Basmeih", "translation"),
    ("hi.farooq", "hi", "फ़ारूक़ ख़ान और अहमद", "मुहम्मद फ़ारूक़ ख़ान और मुहम्मद अहमद", "translation"),
    ("en.transliteration", "en", "Transliteration", "Tanzil Project", "transliteration"),
]
TANZIL_LICENCE = "Tanzil Project, non-commercial use, verbatim, credit the translator. tanzil.net/trans"
# The three texts user_version 7 adds are not stored verbatim (the Persian without its notes, the
# Malay and Hindi repaired, the Hindi in NFC), and their rows say so. The eight older rows keep the
# words they shipped with, so every row 1.8.0 had stays byte for byte, although the Bengali and
# Indonesian texts have been repaired since user_version 5 and the English since user_version 8
# (docs/ATTRIBUTION.md lists all three). Whether en.sahih should say "except the changes" is parked
# for the owner (decisions.md, 18 Dec 2026).
TANZIL_LICENCE_CHANGED = ("Tanzil Project, non-commercial use, verbatim except the changes listed in "
                          "docs/ATTRIBUTION.md, credit the translator. tanzil.net/trans")
CHANGED_LICENCE = {"fa.khorramdel", "ms.basmeih", "hi.farooq"}

# Tanzil's own files for five translations carry damage a reader sees under the ayah (Bengali and
# Indonesian found 27 Sep 2026, Malay and Hindi 3 Dec 2026, English and five more Bengali rows
# 18 Dec 2026). Each entry is (surah, ayah, the damaged
# text exactly as Tanzil has it, what replaces it); the build stops if an entry does not match its
# row exactly once, so a changed download is never patched blindly. A \uXXXX escape is the
# stray character: Python reads exactly four hex digits, so the digits after it are what is left
# of the reference.
#
# bn.bengali went through a legacy-font conversion that could not map some glyphs (a reph, a
# ya/ba/na-phala, the ন্ত conjunct). Each lost glyph left a byte behind that fused with what came
# next into a stray character: with the tail of an HTML numeric character reference for the
# following letter ("চিহি\u07e6#2468;", 2468 = ত, for চিহ্নিত), as "?" with that tail, or with a
# swallowed space. A glyph lost before a pre-base vowel sign also left the sign out of order
# ("সম্প\ua9a32503;ক" for সম্পর্কে), so an entry covers the whole damaged word; the six that stop
# early leave Tanzil's own encoding of য়, ো and ৌ untouched and name the whole word in their
# comment. Every word was read off the translation's 1992 King Fahd Complex print (archive.org item
# tafseer_maariful_quran_bangla, at the printed page given; the five added on 18 Dec 2026 (2:138,
# 4:11, 11:79, 37:35, 66:3) were read off the scan that day); it spells two of them the older way
# (খর্জ্জুর, সৌন্দর্য্য), and so do the damaged bytes. Tanzil's current download and the copies made
# from it (alquran.cloud, fawazahmed0/quran-api) carry the same damage. Those five are a stray
# vowel sign after a space (11:79 where the print has a dash, which Tanzil writes as a comma
# throughout, and 37:35's visual-order slip of নেই), a lost reph (4:11), a "?" for a lost
# apostrophe-like glyph or a swallowed space (4:11, 2:138) and a comma glued to a visarga (66:3).
#
# en.sahih: ten rows write "Allah 's" with a space, a conversion artefact; Saheeh International's
# own text (Quran.com's copy, resource 20) and every other possessive in the file write "Allah's".
#
# id.indonesian carries OCR slips: "]" for "l", "}" for ")", "0" for "-", and a stray "]" after a
# word, where a footnote marker was cut away: Kemenag's current edition (quran.com) has a footnote at
# exactly that spot in 3:130, 4:102 and 18:12, and a copy of the older edition reads 37:1 without it.
TRANSLATION_REPAIRS: dict[str, list[tuple[int, int, str, str]]] = {
    "en.sahih": [
        (2, 104, "Allah 's", "Allah's"),
        (2, 274, "Allah 's", "Allah's"),
        (5, 21, "Allah 's", "Allah's"),
        (7, 73, "Allah 's", "Allah's"),
        (8, 67, "Allah 's", "Allah's"),
        (9, 103, "Allah 's", "Allah's"),
        (11, 64, "Allah 's", "Allah's"),
        (11, 83, "Allah 's", "Allah's"),
        (24, 53, "Allah 's", "Allah's"),
        (30, 56, "Allah 's", "Allah's"),
    ],
    "bn.bengali": [
        (2, 138, "পারে?আমরা", "পারে? আমরা"),  # p. 69
        (2, 230, "কতৃ\ua9a32453;", "কর্তৃক"),  # p. 126
        (3, 33, "(আঃ)\u0360ও", "(আঃ) ও"),  # p. 173
        (3, 97, "সামর্থ?2480;", "সামর্থ্য র"),  # p. 186, সামর্থ্য রয়েছে
        (3, 125, "চিহি\u07e6#2468;", "চিহ্নিত"),  # p. 199
        (4, 11, "দু?জন", "দু জন"),  # p. 236
        (4, 11, "কতৃক", "কর্তৃক"),  # p. 236
        (5, 9, "তা\u02e6#2503;দরকে", "তাদেরকে"),  # p. 313
        (5, 64, "প্রজ্জ?482;িত", "প্রজ্জ্বলিত"),  # p. 343
        (6, 83, "সম্প্র\u07a6#2470;", "সম্প্রদ"),  # p. 394, সম্প্রদায়ের
        (6, 151, "দারিদ্রে?480;", "দারিদ্র্যের"),  # p. 419
        (9, 28, "দারিদ্রে?480;", "দারিদ্র্যের"),  # p. 563
        (9, 86, "সামর্থ?476;ান", "সামর্থ্যবান"),  # p. 584
        (10, 83, "কর্ত\ua9a32499;ত্বের", "কর্তৃত্বের"),  # p. 614
        (11, 40, "পূর্বহে\u07e6#2439;", "পূর্বাহ্নেই"),  # p. 630
        (11, 79, "বলল \u09c1 তুমি", "বলল, তুমি"),  # p. 638
        (12, 76, "কিু\u6826#2438;ল্লাহ", "কিন্তু আল্লাহ"),  # p. 681
        (13, 4, "খজ্জ\ua9a32497;র", "খর্জ্জুর"),  # p. 696
        (16, 5, "আহার্যে?2474;রিণত", "আহার্যে পরিণত"),  # p. 733
        (16, 7, "পরিশ্র\u06e6#2478;", "পরিশ্রম"),  # p. 735
        (16, 44, "নি\ua9a32503;দশাবলী", "নির্দেশাবলী"),  # p. 742
        (17, 59, "কতৃ\ua9a32453;", "কর্তৃক"),  # p. 781
        (17, 111, "মাহাত্ন?2476;র্ণনা", "মাহাত্ম্য বর্ণনা"),  # p. 794
        (18, 95, "সামর্থ?2470;", "সামর্থ্য দ"),  # p. 818, সামর্থ্য দিয়েছেন
        (20, 59, "পূর্বাহে\u07e0", "পূর্বাহ্নে "),  # p. 855, পূর্বাহ্নে লোকজন
        (20, 96, "পদচিহে\u07e6#2480;", "পদচিহ্নের"),  # p. 862
        (22, 3, "সম্প\ua9a32503;ক", "সম্পর্কে"),  # p. 893
        (22, 41, "শক্তি-সামর্থ?2470;ান", "শক্তি-সামর্থ্য দান"),  # p. 903
        (23, 68, "সম্প\ua9a32503;ক", "সম্পর্কে"),  # p. 918
        (23, 71, "মধ্যবর্ত\ua9a32496;", "মধ্যবর্তী"),  # p. 918
        (23, 88, "কতৃর্\ua9a32468;্ব", "কর্তৃত্ব"),  # p. 920
        (24, 55, "শাসনকতৃ\ua9a32468;্ব", "শাসনকর্তৃত্ব"),  # p. 949
        (24, 60, "ন্দর্য?2474;্রকাশ", "ন্দর্য্য প্রকাশ"),  # p. 952, সৌন্দর্য্য প্রকাশ
        (26, 211, "সামর্থ?451;", "সামর্থ্যও"),  # p. 984
        (27, 19, "সামর্থ?2470;াও", "সামর্থ্য দাও"),  # p. 991
        (27, 64, "মর্ত?2469;েকে", "মর্ত্য থেকে"),  # p. 1000
        (28, 40, "সমু\u02e6#2503;দ্র", "সমুদ্রে"),  # p. 1012
        (28, 46, "পূ\ua9a32503;ব", "পূর্বে"),  # p. 1013
        (28, 71, "কর্ণ\ua9a32474;াত", "কর্ণপাত"),  # p. 1020
        (30, 18, "অপরাহে\u07e0ও", "অপরাহ্নে ও"),  # p. 1040
        (30, 18, "মধ্যাহে\u07e6#2404;", "মধ্যাহ্নে।"),  # p. 1040
        (37, 35, "উপাস্য \u09c7নই", "উপাস্য নেই"),  # p. 1145
        (40, 3, "সামর্থ?476;ান", "সামর্থ্যবান"),  # p. 1184
        (46, 15, "শক্তি-সামর্থে?480;", "শক্তি-সামর্থ্যের"),  # p. 1247
        (47, 4, "তা\u02e6#2503;দরকে", "তাদেরকে"),  # p. 1254
        (51, 34, "চিহি\u07e6#2468;", "চিহ্নিত"),  # p. 1297
        (52, 48, "পালনকর্ত\ua9a32494;র", "পালনকর্তার"),  # p. 1301
        (59, 23, "মাহাত্ন?486;ীল", "মাহাত্ম্যশীল"),  # p. 1356
        (65, 6, "সামর্থ?2437;", "সামর্থ্য অ"),  # p. 1383, সামর্থ্য অনুযায়ী
        (66, 3, "বললেন,ঃ", "বললেনঃ"),  # p. 1386
        (82, 19, "কতৃ\ua9a32468;্ব", "কর্তৃত্ব"),  # p. 1441
    ],
    "id.indonesian": [
        (3, 130, "ganda]", "ganda"),
        (4, 102, "denganmu],", "denganmu,"),
        (5, 73, "orang0orang", "orang-orang"),
        (7, 192, "berha]a", "berhala"),
        (10, 64, "(dalam kehidupan}", "(dalam kehidupan)"),
        (11, 70, "ma]aikat", "malaikat"),
        (12, 58, "(ke Mesir}", "(ke Mesir)"),
        (16, 49, "ma]aikat", "malaikat"),
        (18, 12, "itu]", "itu"),
        (20, 53, "ja]an", "jalan"),
        (37, 1, "benarnya],", "benarnya,"),
    ],
    # ms.basmeih (Abdullah Muhammad Basmeih's Tafsir Pimpinan Ar-Rahman; Tanzil's last update 7 Sep
    # 2012, no edition named) differs in words from QuranEnc's copy of the same translation
    # (malay_basumayyah, read 3 Dec 2026) in 56 rows. Where Tanzil's file lost words, carries words the
    # translation does not, or has a slip no Malay word explains, the entry takes QuranEnc's reading,
    # with two exceptions: 6:93's "wahyupunr" takes the translation's own "wahyu" (44 times), where
    # QuranEnc writes "wahipun", and 12:50's "tatkata", which QuranEnc keeps, the reading QuranEnc gives
    # the same slip in 29:28. 92:11's "apabiha", which QuranEnc shares, takes Quran.com's (resource 39,
    # the only copy that differs there). The other 32 rows stay as Tanzil has them: the translation
    # writes those words both ways ("tinggalah", "pukulah", "batalah", "Beramalah" and "hamilah" here,
    # where QuranEnc doubles the l, yet both copies write "kekalah" 11 times; "matair" beside "mata
    # air"; "Tuhanmu lah", "jahannam" and 4:37's "kurnianya" in both), the two readings are one
    # ("sakratul-maut"; 35:19's "melihat" where QuranEnc has "celek", as both copies write "melihat" for
    # the seeing in 40:58), or QuranEnc slipped (35:33's "And" for 'Adn). Quran.com's copy is Tanzil's
    # but for five words.
    #
    # 3:183 lost words that no copy keeps in place: QuranEnc's and Quran.com's read "dengan (korban)
    # yang kamu membunuh mereka ... (dalam yang kamu dakwakan itu)", without the Arabic's "wa
    # bi-lladhi qultum fa-lima qataltumuhum" (that of which you speak; so why did you kill them).
    # Tanzil's 3:180 (and Quran.com's) carries them after its own last sentence, in a fragment of 3:183
    # that drops other words: "(korban) yang katakan, maka membunuh mereka ... (dalam apa yang kamu
    # dakwakan itu)". The 3:180 entry cuts that fragment and the two 3:183 entries put its words back
    # where 3:183 lost them, "katakan, maka" and "apa". Neither copy has the "why" (mengapa); the print
    # probably reads "maka mengapa kamu membunuh mereka", for the Malay reader to confirm.
    #
    # The last group are slips all three copies share, none of them a Malay word: a letter dropped,
    # doubled, swapped or mistyped ("tldak", "mendaapat", "barpaling"), and a lowercase l for a capital
    # I in names ("lblis", "lsrail"). Each takes the spelling the translation itself uses, counted in
    # Tanzil's own text beside the entry; 16:120's "takat" (a level) takes "taat", the translation's
    # word for qanit in 2:238, 3:17, 33:35, 39:9 and 66:12. On the owner's calls of 5 December 2026 the group
    # also puts right 2:255, 19:63 and 22:62 (QuranEnc's copy reads as Tanzil's at all three): 2:255's
    # sentence "yang mengetahui", which the translation capitalises as it does the ayah's "Yang tidak
    # mengantuk" and "Yang memiliki"; the full stop 2:255 and 22:62 lack after "lagi Maha Besar
    # (kekuasaanNya)", the words 31:30 and 42:4 end with a full stop (the other rows that end on a
    # bracket stay); and 19:63's stray full stop in "orang-orang. yang bertaqwa", words the translation
    # writes 61 times without it.
    # Every Malay entry needs a reader's check
    # against JAKIM's print, as the Bengali had against its own.
    "ms.basmeih": [
        (2, 60, "folalu", "lalu"),
        (3, 91, " JUZUK KEEMPAT", ""),  # the print's heading for the fourth juz, which begins at 3:92
        (3, 173, "Cukuplah untuk", "Cukuplah Allah untuk"),
        (3, 180, ' (mukjizat) yang nyata dan dengan (korban) yang katakan, maka membunuh mereka, jika kamu orang-orang yang benar (dalam apa yang kamu dakwakan itu)?"', ""),  # the words 3:183 lost, put back below
        (3, 183, "(korban) yang kamu membunuh", "(korban) yang kamu katakan, maka membunuh"),  # from 3:180's fragment, as above
        (3, 183, "(dalam yang kamu", "(dalam apa yang kamu"),  # from 3:180's fragment, as above
        (6, 93, "wahyupunr", "wahyupun"),  # QuranEnc "wahipun"; the translation spells it "wahyu" 44 times
        (6, 138, "bintang-bintang", "binatang-binatang"),  # stars for animals: "binatang-binatang ternak", as twice before
        (11, 7, "dalam masa", "dalam enam masa"),  # the six periods
        (12, 48, "tujuh tahun kemaraun yang besar", "tujuh tahun yang bersangatan kemaraunya"),
        (12, 50, "tatkata", "tatkala"),  # 29:28's slip, where QuranEnc reads "tatkala"; it keeps this one
        (12, 94, "menunju", "menuju"),
        (12, 105, "pagi dan datang", "pergi dan datang"),  # morning for going
        (18, 1, "terentu", "tertentu"),
        (18, 82, "kepuyaan", "kepunyaan"),
        (25, 65, "mengertikan", "mengerikan"),
        (27, 30, "(seperti berikut): `", "(seperti berikut): `Dengan nama Allah, Yang Maha Pemurah, lagi Maha Mengasihani."),  # the basmala, as 1:1
        (28, 26, "memjadi", "menjadi"),
        (28, 86, "Al-Qufsran", "Al-Quran"),
        (29, 28, "tatkata", "tatkala"),
        (33, 50, "buka bagi", "bukan bagi"),  # open for not
        (35, 19, "orang buat", "orang buta"),  # the blind; "melihat" stays, as above
        (43, 21, "Al-quran", "Al-Quran"),  # as 406 times
        (44, 17, "demi Sesungguhnya", "demi sesungguhnya"),  # as 131 times
        (51, 11, "tenggelam alam", "tenggelam dalam"),
        (51, 49, "supaya kami dan mengingati (kekuasaan kami", "supaya kamu mengingati (kekuasaan Kami"),
        (53, 23, "Allah sekali-kali", "Allah tidak sekali-kali"),  # the "not" that the meaning turns on
        (92, 11, "apabiha", "apabila"),  # Quran.com
        # Slips all three copies share, each put right to the translation's own spelling.
        (2, 76, "mengalahkah", "mengalahkan"),  # 25 times
        (2, 114, "sepatunya", "sepatutnya"),  # 26 times
        (2, 246, "lsrail", "Israil"),  # Bani Israil 44 times
        (2, 255, ". yang mengetahui", ". Yang mengetahui"),  # a sentence's first word, as the ayah's "Yang tidak" and "Yang memiliki"
        (2, 255, "Maha Besar (kekuasaanNya)", "Maha Besar (kekuasaanNya)."),  # the full stop the same words end 31:30 and 42:4 with
        (3, 64, "barpaling", "berpaling"),  # 103 times
        (3, 84, "lsmail", "Ismail"),  # 10 times
        (3, 105, "berceri-berai", "bercerai-berai"),  # 3 times
        (3, 140, "mendaapat", "mendapat"),  # 185 times
        (3, 145, "behagiannya", "bahagiannya"),  # 6 times
        (4, 11, "lbu-bapa", "Ibu-bapa"),  # Ibu 3 times, ibu 68
        (4, 77, "Harba", "Harta"),  # harta benda 65 times
        (4, 102, "hendakah", "hendaklah"),  # 183 times
        (5, 81, "Sekirany", "Sekiranya"),  # 11 times
        (6, 16, "sesugguhnya", "sesungguhnya"),  # 1,201 times
        (6, 137, "nengenai", "mengenai"),  # 151 times
        (7, 123, "akibatya", "akibatnya"),  # 19 times
        (7, 177, "merela", "mereka"),  # 6,405 times
        (10, 92, "itibar", "iktibar"),  # 19 times
        (10, 94, "turukan", "turunkan"),  # 43 times
        (11, 63, "mukjzat", "mukjizat"),  # 94 times
        (15, 36, "dibangitkan", "dibangkitkan"),  # 36 times
        (16, 20, "bahkah", "bahkan"),  # 143 times
        (16, 36, "oIeh", "oleh"),  # a capital I for the l; oleh 742 times
        (16, 95, "sesugguhnya", "sesungguhnya"),  # 1,201 times
        (16, 120, "takat", "taat"),  # qanit, as above
        (18, 96, "ddia", "dia"),  # 257 times
        (18, 105, "akibatya", "akibatnya"),  # 19 times
        (19, 63, "orang-orang. yang bertaqwa", "orang-orang yang bertaqwa"),  # 61 times without the stray full stop
        (20, 47, "lsrail", "Israil"),  # Bani Israil 44 times
        (20, 77, "memgembara", "mengembara"),  # 11 times
        (20, 80, "lsrail", "Israil"),  # Bani Israil 44 times
        (20, 94, "lsrail", "Israil"),  # Bani Israil 44 times
        (21, 37, "halya", "halnya"),  # "segala halnya", 58:11; the n dropped, as in "akibatya"
        (22, 62, "Maha Besar (kekuasaanNya)", "Maha Besar (kekuasaanNya)."),  # the full stop the same words end 31:30 and 42:4 with
        (23, 50, "lsa", "Isa"),  # Nabi Isa 28 times
        (24, 39, "meyempurnakan", "menyempurnakan"),  # 49 times
        (26, 103, "membukitkan", "membuktikan"),  # 75 times
        (26, 197, "lsrail", "Israil"),  # Bani Israil 44 times
        (27, 13, "Firan", "Firaun"),  # 127 times
        (27, 76, "lsrail", "Israil"),  # Bani Israil 44 times
        (27, 87, "dikekhendaki", "dikehendaki"),  # 26 times
        (28, 6, "bertindas", "tertindas"),  # "kaum yang tertindas", 28:5
        (31, 7, "seoleh-oleh", "seolah-olah"),  # 32 times
        (31, 20, "nikmat-nimatNya", "nikmat-nikmatNya"),  # 5 times
        (35, 18, "tldak", "tidak"),  # 2,704 times
        (36, 21, "kapada", "kepada"),  # 3,060 times
        (36, 21, "mandapat", "mendapat"),  # 185 times
        (38, 48, "lsmail", "Ismail"),  # 10 times
        (38, 75, "lblis", "Iblis"),  # 19 times
        (38, 88, "kabenaran", "kebenaran"),  # 229 times
        (41, 43, "terdahuhu", "terdahulu"),  # 65 times
        (45, 10, "menyelematkan", "menyelamatkan"),  # 41 times
        (48, 3, "sepunuh-penuh", "sepenuh-penuh"),  # "sepenuh-penuh pertolongan", 17:33
        (48, 27, "feadah", "faedah"),  # 56 times
        (48, 27, "berlakunnya", "berlakunya"),  # 52 times
        (70, 41, "makhluk-makluk", "makhluk-makhluk"),  # 81 times
        (87, 15, "mangerjakan", "mengerjakan"),  # 147 times
        (98, 7, "Seungguhnya", "Sesungguhnya"),  # 915 times
        (104, 8, "Sesungguhnnya", "Sesungguhnya"),  # 915 times
    ],
    # hi.farooq (Muhammad Farooq Khan and Muhammad Ahmed; Tanzil's last update 18 Mar 2011) has no
    # other copy to read against: QuranEnc and Quran.com do not carry it, and the copies that do are
    # Tanzil's. Its text went through a font conversion that misread conjuncts. It wrote स्पष्ट (clear)
    # for दृष्टि (sight) in 33 rows ("अल्लाह की स्पष्ट में" for "in the sight of Allah", 36:75's "की अपनी
    # स्पष्ट में", whose feminine अपनी is दृष्टि's, and 29:38's "तीक्ष्ण स्पष्ट वाले", sharp-sighted), and
    # after ष्ट, ष्टि, प्त, ह्य and ह्र it left a stray mark, letter or sign that makes no Hindi word:
    # स्पष्टा कर दे, पथभ्रष्टि, विनष्टम, सामर्थ्य प्राप्ती है, प्राप्त। करो, प्राप्त- नहीं, दृष्टि\ से,
    # वह्यक for वह्य (wahy), मह्रा for मह्र (mahr), यह्यार for the name Yahya (the double dandas are
    # TRANSLATION_LETTER_FIXES'). It split a word after ष्ट (निकृष्ट तम, पथभ्रष्ट ता, स्पष्ट तः), wrote "."
    # for य (अत्.न्त, and 36:47's ".दि" for यदि) and set a vowel sign or a virama on a vowel sign, which
    # draws as a dotted circle (किेए, तु्म्हें, याह्या्). With them stand a typist's slips: a nukta on a
    # letter that takes none or after a vowel sign, a dotted circle too (ची़ज़), a digit in a word
    # (26:216's मं1), a tab, a stray dot (26:227's ".याद"), a word ending in a virama, brackets left
    # open or never opened, a word lost from 33:33, the name of Allah misspelt twice and the Prophet's
    # once. Each entry's source is the same word or phrase as the translation writes it elsewhere,
    # named beside it; 4:59, 11:7 and 37:125 take the wording of 17:35, 67:2 and 23:14, and 2:175 the
    # word of 4:44, which translate the same Arabic. Left for a Hindi reader to correct against a
    # print: the misspellings of ordinary words (तम्हारे for तुम्हारे, बन्दही for बन्दगी, 2:252's रसूस for
    # रसूल, 89:13's अततः for अन्ततः; 5:101's बूरी for बुरी is put right above, on the
    # owner's call of 5 December 2026), 2:167's open bracket, whose closing point is not clear, 14:19's
    # सृष्टा and 52:35's स्रष्टाँ, whose meant word is not, and two readings that make Hindi sense yet may
    # be the conversion's स्पष्ट: 4:69's "अल्लाह की कृपा स्पष्ट रही" (the grace was evident), where 9:102
    # and 9:118 write कृपा-दृष्टि (HINDI_SPASHT_LEFT), and 52:41's "परोक्ष (स्पष्ट)", which 68:47 gives
    # for the same Arabic as "परोक्ष का ज्ञान". These entries apply to the NFC text (NFC_TRANSLATIONS),
    # after TRANSLATION_LETTER_FIXES.
    "hi.farooq": [
        (2, 54, "करनेवाले की स्पष्ट में", "करनेवाले की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (2, 68, "स्पष्टा कर", "स्पष्ट कर"),  # as स्पष्ट कर, 2:159
        (2, 142, "ची़ज़", "चीज़"),  # as चीज़ throughout, 2:282's last words
        (2, 153, "प्राप्त। करो", "प्राप्त करो"),  # as प्राप्त करो, 5:35
        (2, 187, "स्पष्टा दिखाई", "स्पष्ट दिखाई"),  # as स्पष्ट, 2:159
        (2, 209, "स्पष्टा दलीलों", "स्पष्ट दलीलों"),  # as स्पष्ट, 2:159
        (2, 217, "अल्लाह की स्पष्ट में", "अल्लाह की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (2, 253, "दर्जों की स्पष्ट से", "दर्जों की दृष्टि से"),  # as दर्जों की दृष्टि से, 17:21
        (2, 282, "अल्लाह की स्पष्ट से", "अल्लाह की दृष्टि से"),  # as 17:21, 18:46 and 25:24 write X की दृष्टि से
        (2, 282, "अधि\tक", "अधिक"),  # as अधिक twice before it in the ayah
        (2, 282, "आपम में", "आपस में"),  # as आपस में twice before it in the ayah
        (3, 17, "((", "("),  # one bracket, closed after मार्ग में
        (3, 19, "अल्लाह की स्पष्ट में", "अल्लाह की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (3, 84, "याकूब़", "याक़ूब"),  # as याक़ूब 2:132 and 13 more
        (3, 98, "दृष्टिअ में", "दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (3, 112, "वे ल्लाह के", "वे अल्लाह के"),  # the name of Allah, as 2,799 times
        (3, 156, "अल्लाह की स्पष्ट में", "अल्लाह की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (3, 163, "अल्लाह की स्पष्ट में", "अल्लाह की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (4, 24, "आपम में", "आपस में"),  # as आपस में 48 times
        (4, 59, "यदि उत्तम है और परिणाम की स्पष्ट से", "यही उत्तम है और परिणाम की दृष्टि से"),  # as 17:35, the same Arabic
        (4, 125, "(धर्म) की स्पष्ट से", "(धर्म) की दृष्टि से"),  # as 17:21, 18:46 and 25:24 write X की दृष्टि से
        (4, 141, "विजय़", "विजय"),  # as विजय, 2:250
        (4, 144, "स्पष्टा तर्क", "स्पष्ट तर्क"),  # as स्पष्ट, 2:159
        (4, 153, "स्पष्टा बल", "स्पष्ट बल"),  # as स्पष्ट, 2:159
        (5, 32, "स्पष्टि प्रमाण", "स्पष्ट प्रमाण"),  # as स्पष्ट प्रमाण 26 times
        (5, 60, "परिणाम की स्पष्ट से", "परिणाम की दृष्टि से"),  # as परिणाम की दृष्टि से, 17:35 and 18:46
        (5, 68, "दो, \N{DEVANAGARI VOWEL SIGN CANDRA E}\"ऐ", "दो, \"ऐ"),  # a candra e sign alone before the quote
        (5, 84, "प्रविष्ट, करेगा", "प्रविष्ट करेगा"),  # a comma inside the phrase
        (5, 101, "बूरी", "बुरी"),  # as बुरी 60 times; a misspelt ordinary word, put right on the owner's call
        (6, 6, "विनष्ट़", "विनष्ट"),  # as विनष्ट, 2:259
        (6, 76, "अतएवः", "अतएव"),  # as अतएव 16 times
        (6, 77, "पथभ्रष्ट! लोगों", "पथभ्रष्ट लोगों"),  # an exclamation mark inside the phrase
        (7, 89, "ज्ञान की स्पष्ट से", "ज्ञान की दृष्टि से"),  # as 17:21, 18:46 and 25:24 write X की दृष्टि से
        (7, 94, "गिड़गि़ड़ाए", "गिड़गिड़ाए"),  # as गिड़गिड़ाते, 6:63
        (7, 95, "अनततः", "अन्ततः"),  # as अन्ततः 78 times
        (7, 155, "विनष्ट़", "विनष्ट"),  # as विनष्ट, 2:259
        (8, 22, "अल्लाह की स्पष्ट में", "अल्लाह की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (8, 41, "अल्लाग", "अल्लाह"),  # the name of Allah, as 2,799 times
        (8, 42, "स्पष्ट़", "स्पष्ट"),  # as स्पष्ट प्रमाण 26 times
        (8, 55, "अल्लाह की स्पष्ट में", "अल्लाह की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (9, 99, "बद्दु,ओं", "बद्दुओं"),  # a comma inside the word
        (9, 102, "कृपा-स्पष्ट उनपर", "कृपा-दृष्टि उनपर"),  # as कृपा-दृष्टि, 9:118
        (9, 111, "खु़शियाँ", "ख़ुशियाँ"),  # as ख़ुशियों, 39:73
        (9, 121, "थो़ड़ा", "थोड़ा"),  # as थोड़ा throughout
        (11, 7, "कर्म की स्पष्ट से", "कर्म की दृष्टि से"),  # as 18:7 and 67:2 for the same words
        (11, 27, "पहली स्पष्ट में", "पहली दृष्टि में"),  # as हमारी दृष्टि में earlier in the ayah
        (11, 61, "बसायाय़", "बसाया"),  # a stray letter after the word
        (12, 78, "हमारी स्पष्ट में", "हमारी दृष्टि में"),  # as हमारी दृष्टि में, 11:27 and 12:81
        (14, 9, "स्पष्टि प्रमाण", "स्पष्ट प्रमाण"),  # as स्पष्ट प्रमाण 26 times
        (16, 39, "स्पष्ट। कर", "स्पष्ट कर"),  # a danda inside the phrase
        (16, 64, "स्पष्टा कर", "स्पष्ट कर"),  # as स्पष्ट कर, 2:159
        (17, 18, "प्राप्त, होनेवाली", "प्राप्त होनेवाली"),  # a comma inside the phrase
        (17, 21, "श्रेष्ठ़ता", "श्रेष्ठता"),  # a nukta on ठ, which takes none
        (17, 27, "फ़ु़ज़ूलख़र्ची", "फ़ुज़ूलख़र्ची"),  # a second nukta, after the vowel sign
        (17, 38, "रब की स्पष्ट में", "रब की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (17, 58, "विनष्टअ न", "विनष्ट न"),  # a stray letter after the word
        (17, 78, "नमाज़ः", "नमाज़)"),  # closes (अर्थात, as the visarga never ends this word
        (18, 15, "स्पष्ट, प्रमाण", "स्पष्ट प्रमाण"),  # as स्पष्ट प्रमाण 26 times
        (18, 44, "दिखाने की स्पष्ट से", "दिखाने की दृष्टि से"),  # as परिणाम की दृष्टि से, 18:46
        (18, 103, "कर्मों की स्पष्ट से", "कर्मों की दृष्टि से"),  # as कर्म की दृष्टि से, 18:7
        (19, 34, "बात की स्पष्ट से", "बात की दृष्टि से"),  # as 17:21, 18:46 and 25:24 write X की दृष्टि से
        (19, 73, "स्थान की स्पष्ट से", "स्थान की दृष्टि से"),  # as मजलिस की दृष्टि से in the same ayah
        (19, 75, "स्थान की स्पष्ट से", "स्थान की दृष्टि से"),  # as जत्थे की दृष्टि से in the same ayah
        (19, 76, "परिणाम की स्पष्ट से", "परिणाम की दृष्टि से"),  # as परिणाम की दृष्टि से, 18:46
        (20, 124, "मोडा़", "मोड़ा"),  # as मुँह मोड़ा, 20:100
        (21, 78, "कृपा-स्पष्ट की", "कृपा-दृष्टि की"),  # as कृपा-दृष्टि की, 9:118
        (21, 85, "कृपा-स्पष्ट की", "कृपा-दृष्टि की"),  # as कृपा-दृष्टि की, 9:118
        (24, 13, "अल्लाह की स्पष्ट में", "अल्लाह की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (24, 58, "स्पष्टप करता", "स्पष्ट करता"),  # as आयतों को स्पष्ट करता है, 24:59
        (25, 33, "स्पष्टीतकरण की स्पष्ट से", "स्पष्टीकरण की दृष्टि से"),  # as स्पष्टीकरण, 17:41; X की दृष्टि से, 25:24
        (25, 66, "दृष्टि! से", "दृष्टि से"),  # as स्थान की दृष्टि से in the same ayah
        (26, 216, "मं1", "मैं"),  # as मैं बरी हूँ, 10:41
        (26, 227, "अधिक .याद", "अधिक याद"),  # a stray dot; as अल्लाह को अधिक याद करो, 33:41
        (28, 2, "स्पष्ट। किताब", "स्पष्ट किताब"),  # as स्पष्ट किताब, 12:1
        (29, 38, "तीक्ष्ण स्पष्ट वाले", "तीक्ष्ण दृष्टि वाले"),  # mustabsirin, sharp-sighted; दृष्टि as in 3:13's दृष्टिवान
        (33, 52, "अल्लाह की स्पष्ट हर", "अल्लाह की दृष्टि हर"),  # as अल्लाह की दृष्टि सब बन्दों पर है, 40:44
        (33, 73, "कृपा-स्पष्ट करे", "कृपा-दृष्टि करे"),  # as कृपा-दृष्टि, 9:118
        (34, 43, "स्पष्ट़", "स्पष्ट"),  # as स्पष्ट आयतें, 65:11
        (36, 75, "अपनी स्पष्ट में", "अपनी दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19; the feminine अपनी is दृष्टि's
        (37, 31, "मजा़", "मज़ा"),  # as मज़ा चखो, 3:106
        (37, 117, "स्पष्टा किताब", "स्पष्ट किताब"),  # as स्पष्ट किताब, 12:1
        (40, 21, "दृष्टि\\ से", "दृष्टि से"),  # as निशानियों की दृष्टि से, 40:82
        (40, 35, "दृष्टि) में", "दृष्टि में"),  # as उन लोगों की दृष्टि में after it
        (41, 29, "पथभ्रष़्ट", "पथभ्रष्ट"),  # as पथभ्रष्ट, 34:50
        (41, 53, "स्पष्टा हो", "स्पष्ट हो"),  # as स्पष्ट हो, 2:256
        (41, 53, "दृष्टि, से", "दृष्टि से"),  # a comma before the postposition
        (42, 16, "रब की स्पष्ट में", "रब की दृष्टि में"),  # as अल्लाह की दृष्टि में, 3:59 and 9:19
        (43, 86, "प्राप्त, है", "प्राप्त है"),  # a comma inside the phrase
        (53, 2, "मुहम्मह", "मुहम्मद"),  # the Prophet's name, as 47:2 and 48:29
        (56, 32, "स्वादिष्ट; फल", "स्वादिष्ट फल"),  # as स्वादिष्ट फल, 37:42
        (65, 1, "स्पष्ट। अशोभनीय", "स्पष्ट अशोभनीय"),  # a danda inside the phrase
        (71, 1, "कौ़म", "क़ौम"),  # as क़ौम throughout
        (76, 17, "जाम़", "जाम"),  # a nukta on म, which takes none
        # The conversion's stray mark, letter or sign after ष्ट, प्त, ह्य and ह्र, and one misread letter.
        (2, 175, "पथभ्रष्टका", "पथभ्रष्टता"),  # the word 4:44 gives the same Arabic, which ली agrees with
        (2, 236, "(मह्रन)", "(मह्र)"),  # mahr, as मह्र पूरा अदा कर दे, 2:237
        (2, 237, "मह्र- निश्चित", "मह्र निश्चित"),  # as मह्र पूरा later in the ayah
        (2, 237, "मह्रह", "मह्र"),  # as मह्र पूरा later in the ayah
        (3, 39, "यह्याि", "यह्या"),  # the name Yahya, as 6:85
        (3, 187, "स्पट् करोगे", "स्पष्ट करोगे"),  # as स्पष्ट कर 16 times
        (4, 4, "मह्रा", "मह्र"),  # as 2:237
        (4, 24, "(मह्रि)", "(मह्र)"),  # as 2:237
        (4, 79, "प्राप्त\" होती", "प्राप्त होती"),  # a quotation mark the row never opens; प्राप्त होती 4 times
        (4, 113, "पथभ्रष्टि कर", "पथभ्रष्ट कर"),  # as पथभ्रष्ट कर 12 times
        (4, 163, "वह्यड", "वह्य"),  # wahy, as 3:44
        (4, 163, "वह्यु", "वह्य"),  # as 3:44
        (4, 163, "वह्यक", "वह्य"),  # as 3:44
        (5, 23, "प्रविष्टि हो", "प्रविष्ट हो"),  # as प्रविष्ट हो earlier in the ayah
        (6, 19, "वह्यी", "वह्य"),  # as 3:44
        (6, 50, "वह्यं", "वह्य"),  # as 3:44
        (6, 93, "(वह्य,)", "(वह्य)"),  # as 3:44
        (6, 106, "वह्यो", "वह्य"),  # as 3:44
        (6, 119, "पथभ्रष्टो करते", "पथभ्रष्ट करते"),  # as पथभ्रष्ट कर 12 times
        (6, 153, "पथभ्रष्ट ता", "पथभ्रष्टता"),  # split after ष्ट, as 16:70's; पथभ्रष्टता, 4:44, 10:32 and 71:24
        (7, 4, "विनष्टम कर", "विनष्ट कर"),  # as विनष्ट कर 47 times
        (8, 12, "(वह्य्)", "(वह्य)"),  # as 3:44
        (9, 31, "इष्टि-पूज्य", "इष्ट-पूज्य"),  # as इष्ट-पूज्य 19 times
        (9, 122, "प्राप्ति करते", "प्राप्त करते"),  # as प्राप्त कर 40 times; प्राप्ति is nowhere else
        (10, 108, "पथभ्रष्टि होगा", "पथभ्रष्ट होगा"),  # as पथभ्रष्ट होगा earlier in the ayah
        (12, 8, "स्पष्ट तः", "स्पष्टतः"),  # split after ष्ट, as 16:70's; -तः joined to its word, as अन्ततः 78 times and पूर्णतः
        (16, 2, "(वह्यल)", "(वह्य)"),  # as 3:44
        (16, 70, "निकृष्ट तम", "निकृष्टतम"),  # as 39:35, 41:27 and 95:5
        (16, 77, "सामर्थ्य प्राप्ती है", "सामर्थ्य प्राप्त है"),  # as सामर्थ्य प्राप्त है 35 times
        (17, 7, "विनष्टि कर", "विनष्ट कर"),  # as विनष्ट कर 47 times
        (17, 15, "पथभ्रष्टो हुआ", "पथभ्रष्ट हुआ"),  # as पथभ्रष्ट हो 8 times
        (18, 27, "(वह्यस)", "(वह्य)"),  # as 3:44
        (19, 7, "यह्यार", "यह्या"),  # as 6:85
        (19, 12, "यह्याऔ", "यह्या"),  # as 6:85
        (22, 6, "सामर्थ्य प्राप्ती है", "सामर्थ्य प्राप्त है"),  # as सामर्थ्य प्राप्त है 35 times
        (26, 91, "पथभ्रष्टि लोगों", "पथभ्रष्ट लोगों"),  # as 6:77 and 26:86
        (27, 92, "पथभ्रष्टि रहा", "पथभ्रष्ट रहा"),  # as पथभ्रष्ट हो 8 times
        (30, 50, "सामर्थ्य प्राप्ती है", "सामर्थ्य प्राप्त है"),  # as सामर्थ्य प्राप्त है 35 times
        (33, 50, "मह्रक", "मह्र"),  # as 2:237
        (35, 11, "प्राप्ति करनेवाला", "प्राप्त करनेवाला"),  # as प्राप्त करता later in the ayah
        (36, 47, "जिसे .दि", "जिसे यदि"),  # the conversion's "." for य, as 41:12's; यदि 732 times
        (37, 125, "सृष्टा। को", "स्रष्टा को"),  # a danda inside the phrase, and स्रष्टा as 23:14's सबसे उत्तम स्रष्टा for the same Arabic
        (39, 61, "अनिष्ट् छू", "अनिष्ट छू"),  # as अनिष्ट, 13:11 and 40:9
        (39, 65, "वह्यस", "वह्य"),  # as 3:44
        (40, 46, "निकृष्ट तम", "निकृष्टतम"),  # as 39:35, 41:27 and 95:5
        (40, 46, "प्रविष्टी कराओ", "प्रविष्ट कराओ"),  # as प्रविष्ट कराता, 57:6
        (40, 67, "प्राप्ति हो", "प्राप्त हो"),  # as प्राप्त हो 36 times
        (41, 12, "अत्.न्त", "अत्यन्त"),  # as अत्यन्त प्रभुत्वशाली, सर्वज्ञ, 27:78 and 43:9
        (42, 3, "(वह्यप)", "(वह्य)"),  # as 3:44
        (42, 22, "जन्न्तों", "जन्नतों"),  # as जन्नतों 7 times
        (45, 21, "पथभ्रष्ट ता", "पथभ्रष्टता"),  # as 6:153
        (46, 25, "विनष्ट- कर", "विनष्ट कर"),  # as विनष्ट कर 47 times
        (47, 13, "विनष्टम कर", "विनष्ट कर"),  # as विनष्ट कर 47 times
        (55, 10, "सृष्टल", "सृष्ट"),  # a stray letter after ष्ट, as 24:58's स्पष्टप; सृष्ट प्राणी, created beings
        (55, 76, "उत्कृष्ट् और", "उत्कृष्ट और"),  # a virama after ष्ट, as 39:61's
        (59, 6, "सामर्थ्य प्राप्ति है", "सामर्थ्य प्राप्त है"),  # as सामर्थ्य प्राप्त है 35 times
        (75, 40, "प्राप्त- नहीं", "प्राप्त नहीं"),  # a hyphen inside the phrase, as 46:25's; प्राप्त नहीं 12 times
        # A vowel sign or virama on a vowel sign, or a sign after a space or a virama: each draws as a
        # dotted circle. And two words that end in a virama.
        (2, 148, "किेए", "किए"),  # as किए 157 times
        (2, 196, "फ़िद्याी", "फ़िद्या"),  # a second vowel sign after the first; फ़िद्‌या, 2:48
        (2, 203, "लिेए", "लिए"),  # as लिए 1,603 times
        (2, 277, "की्य और", "की और"),  # as नमाज़ क़ायम की और 3 times
        (3, 96, "निस्ंसदेह", "निस्संदेह"),  # as निस्संदेह 302 times
        (4, 51, "दिय् गया", "दिया गया"),  # as दिया गया 42 times
        (6, 30, "किेए", "किए"),  # as किए 157 times
        (8, 4, "लिेए", "लिए"),  # as लिए 1,603 times
        (8, 26, "तु्म्हें", "तुम्हें"),  # as तुम्हें 789 times
        (9, 94, "तु्म्हारी", "तुम्हारी"),  # as तुम्हारी 262 times
        (12, 108, "! ृृ- और", "! - और"),  # two vocalic r signs after a space; the dash closes the one before महिमावान
        (15, 94, "तु्म्हें", "तुम्हें"),  # as तुम्हें 789 times
        (21, 57, "अवश्य्", "अवश्य"),  # as अवश्य 124 times
        (21, 90, "याह्या्", "यह्या"),  # the name, as 6:85
        (26, 127, "ज़ि्म्मे", "ज़िम्मे"),  # as ज़िम्मे 65 times
        (29, 65, "शु्ष्क", "शुष्क"),  # as शुष्क twice
        (33, 35, "निष्ठा्पूर्वक", "निष्ठापूर्वक"),  # as निष्ठापूर्वक twice
        (35, 37, "ज़ालिमोंं", "ज़ालिमों"),  # one anusvara, as ज़ालिमों 31 times
        (42, 41, "ज़ु्ल्म", "ज़ुल्म"),  # as ज़ुल्म 61 times
        (46, 12, "ज़ु्ल्म", "ज़ुल्म"),  # as ज़ुल्म 61 times
        (57, 7, "तु्म्हें", "तुम्हें"),  # as तुम्हें 789 times
        (60, 4, "इूबराहीम", "इबराहीम"),  # as इबराहीम 67 times
        (63, 1, "किेन्तु", "किन्तु"),  # as किन्तु 347 times
        (76, 28, "किेए", "किए"),  # as किए 157 times
        (80, 14, "प्रतिष्ठि्त", "प्रतिष्ठित"),  # as प्रतिष्ठित 23 times
        (80, 32, "लिेए", "लिए"),  # as लिए 1,603 times
        # Brackets and a lost word.
        (2, 133, "मौजूद थे? या", "मौजूद थे?) या"),  # closes the question the translator adds before the Arabic's "or"
        (4, 46, "योग्य नहीं हो और", "योग्य नहीं हो) और"),  # closes the gloss of इसम'अ ग़ै-र मुसम'इन, as each quoted phrase's is
        (33, 33, "तुम्हें तरह", "तुम्हें अच्छी तरह"),  # the word lost before तरह: अच्छी तरह पाक, 5:6 and 8:11
        (44, 58, "प्राप्त (करें", "प्राप्त करें"),  # a bracket opened at the ayah's end, never closed; प्राप्त करें 4 times
        (53, 37, "जिसने अल्लाह", "जिसने (अल्लाह"),  # opens the bracket closed after बन्दगी का, round the words added to the Arabic
    ],
}

# Characters standard Hindi never writes, which hi.farooq carries throughout: (what its NFC text has,
# what replaces it, how many times the file has it). A changed download stops the build, as an entry
# above that no longer matches does.
TRANSLATION_LETTER_FIXES: dict[str, list[tuple[str, str, int]]] = {
    "hi.farooq": [
        ("\N{DEVANAGARI LETTER RRA}", "\N{DEVANAGARI LETTER RA}", 85),  # र with a nukta: औऱ for और 79 times, धऱती, भऱोसा
        ("\N{DEVANAGARI LETTER NNNA}", "\N{DEVANAGARI LETTER NA}", 12),  # न with a nukta: पत्ऩी for पत्नी, as 2:35
        ("\N{DEVANAGARI SIGN NUKTA}" * 2, "\N{DEVANAGARI SIGN NUKTA}", 12),  # a nukta twice over (2:178's ग़ुलाम)
        ("\N{DEVANAGARI VOWEL SIGN SHORT E}", "\N{DEVANAGARI VOWEL SIGN E}", 26),  # the short e of the Dravidian scripts (9:12's तुम्हारॆ)
        ("\N{DEVANAGARI VOWEL SIGN SHORT O}", "\N{DEVANAGARI VOWEL SIGN O}", 17),  # and their short o (9:12's क़समॊं)
        ("\N{ZERO WIDTH JOINER}", "", 5),  # a joiner no conjunct asks for, inside 15:5's निश्चित, which hid the word from search
        ("\N{DEVANAGARI DOUBLE DANDA}", "", 15),  # a double danda inside a sentence, after ष्ट or प्त (12:24's स्पष्ट॥ प्रमाण)
    ],
}

# hi.farooq writes a nukta letter two ways (27 as one code point, क़ U+0958; the rest as the letter and
# U+093C) and puts the nukta after the virama in seven words. It is stored in NFC, which writes every
# one as letter, nukta, virama, so the stored text spells each word one way; the translation search
# (QuranRepository.searchTranslation, TranslationSearchFold) drops the nukta from the query and the
# row alike and reads a precomposed letter as its bare one, so a word typed without the dot finds it.
# Every other text is stored as Tanzil publishes it.
NFC_TRANSLATIONS = {"hi.farooq"}

# fa.khorramdel ends 6,087 of its 6,236 rows in one [[...]] block: Khorramdel's notes on the words,
# their grammar and their cross-references, which Tanzil's file carries as footnote markup (its log
# for the file, 19 Mar 2011: "Removed empty footnontes"). They are half the file's text and not the
# translation, so the build keeps each row up to its block; a block anywhere but at a row's end stops
# the build.
FOOTNOTED_TRANSLATIONS = {"fa.khorramdel"}

# Each Tanzil text file ends in a copyright block Tanzil asks never to be removed or changed. Its
# terms want that block in every file derived from the text, and CC BY 3.0 wants the licence's URI
# with every copy (tanzil.net/docs/text_license), so quran.db carries both in its `notice` table.
# (notice.source, quranType) for the two texts the database holds.
TANZIL_NOTICES = (("tanzil-uthmani", "uthmani"), ("tanzil-simple-clean", "simple-clean"))
TANZIL_NOTICE_START = "# PLEASE DO NOT REMOVE OR CHANGE THIS COPYRIGHT BLOCK"
TANZIL_TEXT_LICENCE_URL = "https://creativecommons.org/licenses/by/3.0/"

# The Latin surah names shown in the app: the spellings most readers meet (quran.com's), in place
# of Tanzil's own ("Al-Faatiha", "Aal-i-Imraan", "Al-Mursalaat"), which read oddly and defeated the
# filter for anyone typing the usual form. Tanzil's spelling is kept as a filter alias, plus a few
# other names a surah is commonly known by. Metadata, not Quran text, so curating it is allowed.
LATIN_NAMES = {
    1: "Al-Fatihah", 2: "Al-Baqarah", 3: "Ali 'Imran", 4: "An-Nisa", 5: "Al-Ma'idah", 6: "Al-An'am",
    7: "Al-A'raf", 8: "Al-Anfal", 9: "At-Tawbah", 10: "Yunus", 11: "Hud", 12: "Yusuf", 13: "Ar-Ra'd",
    14: "Ibrahim", 15: "Al-Hijr", 16: "An-Nahl", 17: "Al-Isra", 18: "Al-Kahf", 19: "Maryam", 20: "Taha",
    21: "Al-Anbiya", 22: "Al-Hajj", 23: "Al-Mu'minun", 24: "An-Nur", 25: "Al-Furqan", 26: "Ash-Shu'ara",
    27: "An-Naml", 28: "Al-Qasas", 29: "Al-'Ankabut", 30: "Ar-Rum", 31: "Luqman", 32: "As-Sajdah",
    33: "Al-Ahzab", 34: "Saba", 35: "Fatir", 36: "Ya-Sin", 37: "As-Saffat", 38: "Sad", 39: "Az-Zumar",
    40: "Ghafir", 41: "Fussilat", 42: "Ash-Shura", 43: "Az-Zukhruf", 44: "Ad-Dukhan", 45: "Al-Jathiyah",
    46: "Al-Ahqaf", 47: "Muhammad", 48: "Al-Fath", 49: "Al-Hujurat", 50: "Qaf", 51: "Adh-Dhariyat",
    52: "At-Tur", 53: "An-Najm", 54: "Al-Qamar", 55: "Ar-Rahman", 56: "Al-Waqi'ah", 57: "Al-Hadid",
    58: "Al-Mujadilah", 59: "Al-Hashr", 60: "Al-Mumtahanah", 61: "As-Saff", 62: "Al-Jumu'ah",
    63: "Al-Munafiqun", 64: "At-Taghabun", 65: "At-Talaq", 66: "At-Tahrim", 67: "Al-Mulk", 68: "Al-Qalam",
    69: "Al-Haqqah", 70: "Al-Ma'arij", 71: "Nuh", 72: "Al-Jinn", 73: "Al-Muzzammil", 74: "Al-Muddaththir",
    75: "Al-Qiyamah", 76: "Al-Insan", 77: "Al-Mursalat", 78: "An-Naba", 79: "An-Nazi'at", 80: "'Abasa",
    81: "At-Takwir", 82: "Al-Infitar", 83: "Al-Mutaffifin", 84: "Al-Inshiqaq", 85: "Al-Buruj", 86: "At-Tariq",
    87: "Al-A'la", 88: "Al-Ghashiyah", 89: "Al-Fajr", 90: "Al-Balad", 91: "Ash-Shams", 92: "Al-Layl",
    93: "Ad-Duha", 94: "Ash-Sharh", 95: "At-Tin", 96: "Al-'Alaq", 97: "Al-Qadr", 98: "Al-Bayyinah",
    99: "Az-Zalzalah", 100: "Al-'Adiyat", 101: "Al-Qari'ah", 102: "At-Takathur", 103: "Al-'Asr",
    104: "Al-Humazah", 105: "Al-Fil", 106: "Quraysh", 107: "Al-Ma'un", 108: "Al-Kawthar", 109: "Al-Kafirun",
    110: "An-Nasr", 111: "Al-Masad", 112: "Al-Ikhlas", 113: "Al-Falaq", 114: "An-Nas",
}
EXTRA_ALIASES = {
    1: "Fatiha", 2: "Baqara", 3: "Al Imran|Aal Imran|Imran", 9: "Bara'ah", 17: "Bani Isra'il", 20: "Ta-Ha",
    21: "Al-Anbya", 35: "Al-Mala'ikah", 36: "Yaseen|Yasin", 40: "Al-Mu'min", 41: "Ha-Mim Sajdah",
    42: "Ash-Shuraa", 55: "Ar-Rahmaan", 67: "Tabarak", 76: "Ad-Dahr", 93: "Ad-Duhaa", 94: "Al-Inshirah",
    111: "Al-Lahab", 112: "Ikhlaas|Ikhlas",
}

# Tanzil writes a silent letter's sign as U+06DF and a sounded sukun as U+0652. Until 1.5.1 clean() mapped
# U+06DF to U+0652, because the Hafs font draws U+06DF as an inline ring (spike §12), which threw away
# the difference the print shows. Since 1.5.1 (42)'s marks hotfix (user_version 6) the stored text keeps
# Tanzil's own bytes and HafsSpelling makes the swap on the way to the screen (R1): U+0652 draws as the
# head of kha (U+06E1), U+06DF as the ring (U+0652).
SILENT_LETTER_SIGN = "۟"
SUKUN = "ْ"
SIGN_TOKENS = {"۞", "۩"}          # ۞ rub el hizb, ۩ sajdah, standalone tokens in Tanzil
RUB_EL_HIZB = "۞"
NBSP = "\u00a0"                    # QuranText.MARKER_SEPARATOR: glues an ayah's digits to its last word
PAUSE_MARKS = set("ۖۗۘۙۚۛۜ")
ARABIC_INDIC = "٠١٢٣٤٥٦٧٨٩"
# A layout word can carry a trailing ayah-ending digit ("الٓمٓ ١") or a trailing pause mark
# ("افْتَرَاهُ ۖ") glued on with a space. When a layout word's letters are corrected (see the
# LAYOUT CORRECTION rule below), this suffix is not part of the correction and must be kept as-is.
TRAILING_SUFFIX = re.compile(r"(\s*[" + ARABIC_INDIC + "".join(PAUSE_MARKS) + r"]+)$")

# U+06E2 (small high meem isolated form, marks iqlab) and U+06ED (small low meem, marks
# ghunnah/idgham) are tajweed annotation marks that Tanzil's plain Uthmani text and the Madinah
# Mushaf layout include at very different densities for the same underlying letters: across the
# corpus the layout carries 2,445 / 4,807 occurrences of U+06E2 / U+06ED respectively, against only
# 510 / 99 in Tanzil. Both are legitimate readings of the same text, not content errors, so they are
# stripped for the cross-check comparison only -- `ayah.text_uthmani`, `line_word.text` and
# `page_line.text` all keep exactly what their own source provided. U+200E/U+200F (directional
# marks) are stripped for the same reason: the layout attaches a stray U+200F to some standalone
# sign tokens (e.g. the 27:26 sajdah mark), which would otherwise fail the SIGN_TOKENS match.
COMPARE_STRIP_CHARS = "ۭۢ‎‏"


def fetch(url: str, name: str) -> bytes:
    CACHE.mkdir(parents=True, exist_ok=True)
    p = CACHE / name
    if not p.exists():
        req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0 (Taqwa build)"})
        with urllib.request.urlopen(req, timeout=120) as r:
            p.write_bytes(r.read())
        print(f"  fetched {name} ({p.stat().st_size:,} bytes)")
    return p.read_bytes()


def clean(s: str) -> str:
    """Tanzil's text as published: only the byte-order mark and the surrounding whitespace go."""
    return s.replace("﻿", "").strip()


def parse_tanzil_text(raw: bytes) -> dict[tuple[int, int], str]:
    out = {}
    for line in raw.decode("utf-8").splitlines():
        line = line.replace("﻿", "")
        if not line or not line[0].isdigit():
            continue
        s, a, text = line.split("|", 2)
        out[(int(s), int(a))] = clean(text)
    assert len(out) == 6236, f"expected 6236 ayahs, got {len(out)}"
    return out


def tanzil_notice(raw: bytes) -> str:
    """The copyright block a Tanzil text file ends with, from its first line to the end of the file.
    Nothing is stripped or re-wrapped: the block forbids changes, and seven of its lines end in a
    space."""
    text = raw.decode("utf-8")
    start = text.find("\n" + TANZIL_NOTICE_START) + 1
    assert start > 0, "Tanzil's copyright block not found"
    return text[start:]


def parse_translation(raw: bytes, order: list[tuple[int, int]]) -> dict[tuple[int, int], str]:
    lines = [l for l in raw.decode("utf-8").replace("﻿", "").splitlines()]
    # Tanzil translation files: one ayah per line, then a blank line and a comment block.
    body = []
    for l in lines:
        if l.startswith("#"):
            continue
        body.append(l)
    while body and not body[-1].strip():
        body.pop()
    assert len(body) == 6236, f"translation has {len(body)} lines"
    # The transliteration marks letters with <u>, <b>, <i> and once <strong>, and the reader draws
    # plain text, so every tag goes; until user_version 7 only <u> and <b> did, and 746 rows showed
    # the rest as written. No other file carries a tag.
    tag = re.compile(r"</?[A-Za-z]+>")
    return {k: re.sub(r"  +", " ", tag.sub("", v)).strip() for k, v in zip(order, body)}


def strip_footnotes(tid: str, text: dict[tuple[int, int], str]) -> int:
    """Cut each row of a FOOTNOTED_TRANSLATIONS file at its [[...]] block, in place; returns how many."""
    if tid not in FOOTNOTED_TRANSLATIONS:
        return 0
    cut = 0
    for (s, a), row in text.items():
        head, opened, note = row.partition("[[")
        if not opened:
            if "]]" in row:
                raise SystemExit(f"{tid} {s}:{a}: a footnote block closed and never opened")
            continue
        if not head.strip() or "[" in head or "]" in head or not note.endswith("]]") or "[[" in note or "]]" in note[:-2]:
            raise SystemExit(f"{tid} {s}:{a}: a footnote block that is not the row's last thing")
        text[(s, a)] = head.rstrip()
        cut += 1
    return cut


def normalise_nfc(text: dict[tuple[int, int], str]) -> int:
    """Write every row of one parsed translation in NFC, in place; returns how many rows changed."""
    changed = 0
    for key, row in text.items():
        if not unicodedata.is_normalized("NFC", row):
            text[key] = unicodedata.normalize("NFC", row)
            changed += 1
    return changed


def fix_letters(tid: str, text: dict[tuple[int, int], str]) -> int:
    """Apply TRANSLATION_LETTER_FIXES[tid] to every row in place; returns how many characters changed."""
    total = 0
    for damaged, repaired, expected in TRANSLATION_LETTER_FIXES.get(tid, []):
        found = sum(row.count(damaged) for row in text.values())
        if found != expected:
            raise SystemExit(f"{tid}: expected {damaged!r} {expected} time(s), found it {found} time(s)")
        for key, row in text.items():
            text[key] = row.replace(damaged, repaired)
        total += found
    return total


def repair_translation(tid: str, text: dict[tuple[int, int], str]) -> int:
    """Apply TRANSLATION_REPAIRS[tid] to one parsed translation in place; returns how many."""
    repairs = TRANSLATION_REPAIRS.get(tid, [])
    for s, a, damaged, repaired in repairs:
        if tid in NFC_TRANSLATIONS and not (unicodedata.is_normalized("NFC", damaged) and unicodedata.is_normalized("NFC", repaired)):
            raise SystemExit(f"{tid} {s}:{a}: the entry is not in NFC, and the text it applies to is")
        found = text[(s, a)].count(damaged)
        if found != 1:
            raise SystemExit(f"{tid} {s}:{a}: expected {damaged!r} once, found it {found} time(s)")
        text[(s, a)] = text[(s, a)].replace(damaged, repaired)
    return len(repairs)


def parse_meta(raw: bytes):
    root = ET.fromstring(raw)
    suras = [dict(e.attrib) for e in root.find("suras")]
    juzs = [(int(e.get("index")), int(e.get("sura")), int(e.get("aya"))) for e in root.find("juzs")]
    quarters = [(int(e.get("index")), int(e.get("sura")), int(e.get("aya"))) for e in root.find("hizbs")]
    pages = [(int(e.get("index")), int(e.get("sura")), int(e.get("aya"))) for e in root.find("pages")]
    sajdas = {(int(e.get("sura")), int(e.get("aya"))): (2 if e.get("type") == "obligatory" else 1) for e in root.find("sajdas")}
    assert len(suras) == 114 and len(juzs) == 30 and len(quarters) == 240 and len(pages) == 604
    return suras, juzs, quarters, pages, sajdas


def boundary_lookup(order, boundaries):
    """Map every (surah, ayah) to the index of the last boundary at or before it."""
    result, current, bi = {}, 0, 0
    starts = [(s, a) for _, s, a in boundaries]
    for key in order:
        while bi < len(starts) and starts[bi] <= key:
            current = boundaries[bi][0]
            bi += 1
        result[key] = current
    return result


BASMALA_SIMPLE = "بسم الله الرحمن الرحيم"
ARABIC_MARKS = set(chr(c) for c in range(0x0610, 0x061B)) | set(chr(c) for c in range(0x064B, 0x0660)) | {chr(0x0670), chr(0x0640)} | set(chr(c) for c in range(0x06D6, 0x06EE))


def bare_letters(token: str) -> str:
    """Letters only: harakat and Quranic signs dropped, the alef variants folded to a plain alef."""
    t = "".join(c for c in unicodedata.normalize("NFC", token) if c not in ARABIC_MARKS)
    return t.replace("ٱ", "ا").replace("أ", "ا").replace("إ", "ا").replace("آ", "ا")


def strip_leading_basmala(text: str, surah: int, ayah: int) -> str:
    """Tanzil prefixes the basmala to ayah 1 of every surah except Al-Fatiha (where it IS ayah 1)
    and At-Tawbah (which has none). The app renders the basmala as its own line above the
    surah, so the stored ayah text must not carry it. Matched on bare letters because two
    surahs (95, 97) spell the prefix with a different shadda placement."""
    if ayah != 1 or surah in (1, 9):
        return text
    tokens = text.split()
    if len(tokens) > 4 and " ".join(bare_letters(t) for t in tokens[:4]) == BASMALA_SIMPLE:
        return " ".join(tokens[4:])
    raise SystemExit(f"expected a leading basmala in {surah}:{ayah}, got: {text[:60]}")


def strip_for_compare(text: str) -> str:
    """Normalize text for the Tanzil/layout cross-check only. Never applied to stored text.

    Pause marks (U+06D6-U+06DC) are also stripped char-wise rather than only when they form a
    whole token: Tanzil sometimes emits a pause mark as its own token (space-separated) where the
    layout fuses it onto the end of the preceding word with no space (e.g. 18:1's closing
    "...عِوَجَا" + "ۖ" in Tanzil vs "...عِوَجَاۜ" in the layout) -- same letters, same recitation
    annotation, different tokenisation.

    Text is also put through Unicode canonical (NFC) normalization first: a handful of layout
    words order two combining diacritics (e.g. damma then shadda) differently from Tanzil's Uthmani
    text for the same reading (e.g. 52:1's "وَٱلطُّورِ"); NFC's canonical combining-class ordering
    makes such byte-level differences compare equal without touching which characters are present.
    """
    text = unicodedata.normalize("NFC", text)
    tokens = []
    for t in text.split():
        t = "".join(c for c in t if c not in COMPARE_STRIP_CHARS and c not in PAUSE_MARKS)
        if not t or t in SIGN_TOKENS:
            continue
        tokens.append(t)
    return " ".join(tokens)


def fuse_sign_tokens(tokens: list[str]) -> list[str]:
    """Tanzil writes every pause mark, the sajdah sign and the rub-el-hizb star as a token of
    its own, space-separated. The Mushaf layout counts them as part of a neighbouring word:
    a pause mark or sajdah sign belongs to the word before it, the rub-el-hizb star to the
    word after it. This re-groups Tanzil's tokens the same way -- the space is kept inside the
    fused word, so the stored text keeps Tanzil's characters apart from the basmala taken off
    each surah's first ayah."""
    fused: list[str] = []
    carry = ""
    for t in tokens:
        if t == RUB_EL_HIZB:
            carry = t + " "
        elif fused and all(c in PAUSE_MARKS or c in SIGN_TOKENS or unicodedata.category(c).startswith("M") for c in t):
            fused[-1] = fused[-1] + " " + t
        else:
            fused.append(carry + t)
            carry = ""
    if carry:
        raise SystemExit(f"rub-el-hizb star with no word after it in {tokens}")
    return fused


DIGIT_SUFFIX = re.compile(r"\s*([" + ARABIC_INDIC + r"]+)$")


def retext_from_tanzil(entries: list[dict], tanzil_tokens: list[str], key: tuple[int, int]) -> None:
    """Replace every layout word's text for one ayah with Tanzil's own words (spec §3.2).

    The layout's word *segmentation* (which word sits on which line) is trusted; its word *text*
    is not: the layout source encodes the sequential-tanween forms with extra small-meem signs
    (U+06E2/U+06ED) that the Hafs font draws as a literal small meem, which the printed Mushaf
    does not show. Tanzil's Uthmani text is what the reader already displays, so after this the
    two modes show the same characters and every Mushaf word is verifiable against `ayah`.

    Words are aligned by their bare letters: a layout word may span two Tanzil tokens (the
    layout writes "بَعْدَ مَا" and "إِلْ يَاسِينَ" as one word), so each layout word consumes
    Tanzil tokens until the letters match exactly. The ayah's trailing digits are re-attached to
    its last word with a non-breaking space, the separator QuranText.withMarker uses."""
    tokens = fuse_sign_tokens(tanzil_tokens)
    i = 0
    for entry in entries:
        # The layout attaches a stray U+200F to a few standalone signs (27:26's sajdah mark);
        # it has no place in the text and would break the letter match below.
        entry["text"] = entry["text"].replace("\u200e", "").replace("\u200f", "")
        m = DIGIT_SUFFIX.search(entry["text"])
        digits = m.group(1) if m else ""
        # Spaces dropped on both sides: a layout word that spans two Tanzil tokens keeps its own
        # inner space, and a fused pause mark or sign brings one too.
        target = bare_letters(entry["text"][: m.start()] if m else entry["text"]).replace(" ", "")
        taken: list[str] = []
        got = ""
        while got != target:
            if i >= len(tokens) or len(got) >= len(target):
                raise SystemExit(f"cannot align layout word {entry['s']}:{entry['a']}:{entry['wi']} "
                                 f"({entry['text']!r}) with Tanzil tokens {tokens}")
            taken.append(tokens[i])
            got += bare_letters(tokens[i]).replace(" ", "")
            i += 1
        entry["text"] = " ".join(taken) + (NBSP + digits if digits else "")
    if i != len(tokens):
        raise SystemExit(f"{key}: {len(tokens) - i} Tanzil token(s) left over after aligning the layout words")


def load_layout() -> list[dict]:
    pages = []
    for n in range(1, 605):
        pages.append(json.loads(fetch(LAYOUT.format(n=n), f"page-{n:03d}.json").decode("utf-8")))
    return pages


def derive_surah_headers(pages_out: list[tuple[int, list[dict]]]):
    """The upstream layout JSON is unreliable about chapter headers: 17 surahs have no
    surah-header line anywhere, 13+ surahs have a second surah-header line sitting where the
    *next* surah begins but mislabelled with the current surah's number, and at least one surah
    (9, at page 207 line 1) has a spurious header stuck mid-surah that belongs nowhere. Two
    surahs (81, 85) are also missing their basmala line.

    Rather than trust the layout's `surah` field, headers are derived positionally: for every
    surah S in 2..114 (S=1's header is already correct on page 1 line 1), the line carrying
    S:1:1 must be immediately preceded by a basmala (except S==9, which has none) and that, in
    turn, immediately preceded by a surah-header -- "immediately before" may cross a page
    boundary. A header found there is relabelled to S regardless of its json value; a missing
    header/basmala is synthesised; any surah-header line never claimed by this process is
    spurious and dropped. Mutates `pages_out` in place (insertions, deletions, and a final
    renumbering of `line` 1..n per page) and returns the logs.
    """
    def flatten():
        flat = []
        for pi, (pn, lines_out) in enumerate(pages_out):
            for li, L in enumerate(lines_out):
                flat.append((pi, li, L))
        return flat

    flat0 = flatten()
    first = flat0[0][2]
    assert first["type"] == "surah" and first["surah"] == 1, "page 1 line 1 must be the Al-Fatiha header"
    first["_claimed"] = True

    relabelled: list[tuple[int, int, int, int]] = []
    synth_headers: list[tuple[int, int]] = []
    synth_basmalas: list[tuple[int, int]] = []

    for s in range(2, 115):
        flat = flatten()
        idx = next(i for i, (_, _, L) in enumerate(flat)
                   if L["type"] == "text" and L["words"][0]["s"] == s
                   and L["words"][0]["a"] == 1 and L["words"][0]["wi"] == 1)
        pi_text, li_text, _ = flat[idx]
        pn_text = pages_out[pi_text][0]

        basmala_entry = None
        if s != 9 and idx - 1 >= 0 and flat[idx - 1][2]["type"] == "basmala":
            basmala_entry = flat[idx - 1]

        header_search_i = idx - 2 if basmala_entry else idx - 1
        header_entry = None
        if header_search_i >= 0 and flat[header_search_i][2]["type"] == "surah":
            header_entry = flat[header_search_i]

        insert_pos = li_text
        if header_entry is not None:
            hpi, hli, hdict = header_entry
            if hdict["surah"] != s:
                relabelled.append((pages_out[hpi][0], hdict.get("line"), hdict["surah"], s))
                hdict["surah"] = s
            hdict["_claimed"] = True
        else:
            new_header = {"type": "surah", "surah": s, "_claimed": True}
            if basmala_entry is not None:
                b_pi, b_li, _ = basmala_entry
                pages_out[b_pi][1].insert(b_li, new_header)
                if b_pi == pi_text:
                    insert_pos += 1
            else:
                pages_out[pi_text][1].insert(insert_pos, new_header)
                insert_pos += 1
            synth_headers.append((s, pn_text))

        if s != 9 and basmala_entry is None:
            pages_out[pi_text][1].insert(insert_pos, {"type": "basmala"})
            synth_basmalas.append((s, pn_text))

    dropped: list[tuple[int, int, int]] = []
    for pi, (pn, lines_out) in enumerate(pages_out):
        keep = []
        for L in lines_out:
            if L["type"] == "surah" and not L.get("_claimed"):
                dropped.append((pn, L.get("line"), L["surah"]))
                continue
            L.pop("_claimed", None)
            keep.append(L)
        pages_out[pi] = (pn, keep)

    for pn, lines_out in pages_out:
        for li, L in enumerate(lines_out, start=1):
            L["line"] = li

    for pn, line, json_surah, actual in relabelled:
        print(f"RELABELLED HEADER page {pn} line {line} json={json_surah} actual={actual}")
    for s, pn in synth_headers:
        print(f"SYNTHESISED HEADER surah {s} on page {pn}")
    for s, pn in synth_basmalas:
        print(f"SYNTHESISED BASMALA surah {s} on page {pn}")
    for pn, line, json_surah in dropped:
        print(f"DROPPED HEADER page {pn} line {line} (json surah={json_surah})")

    return relabelled, synth_headers, synth_basmalas, dropped


def build(conn: sqlite3.Connection):
    print("Downloading and parsing")
    uthmani = parse_tanzil_text(fetch(TANZIL_TEXT.format(kind="uthmani"), "uthmani.txt"))
    simple = parse_tanzil_text(fetch(TANZIL_TEXT.format(kind="simple-clean"), "simple-clean.txt"))
    order = sorted(uthmani)
    suras, juzs, quarters, pages, sajdas = parse_meta(fetch(TANZIL_META, "quran-data.xml"))
    juz_of = boundary_lookup(order, juzs)
    quarter_of = boundary_lookup(order, quarters)
    page_of = boundary_lookup(order, pages)
    layout = load_layout()

    print("Writing schema")
    conn.executescript(open(ROOT / "tools" / "quran-schema.sql", encoding="utf-8").read())

    print("Tanzil's notices")
    for source, kind in TANZIL_NOTICES:
        raw = fetch(TANZIL_TEXT.format(kind=kind), f"{kind}.txt")
        conn.execute("INSERT INTO notice VALUES (?,?,?)", (source, TANZIL_TEXT_LICENCE_URL, tanzil_notice(raw)))

    print("Surahs and ayahs")
    for s in suras:
        n = int(s["index"])
        first = (n, 1)
        aliases = [s["tname"]] + EXTRA_ALIASES.get(n, "").split("|")
        aliases = "|".join(dict.fromkeys(a for a in aliases if a and a != LATIN_NAMES[n]))
        conn.execute(
            "INSERT INTO surah VALUES (?,?,?,?,?,?,?,?,?)",
            (n, s["name"], LATIN_NAMES[n], aliases, s["ename"], "Makki" if s["type"] == "Meccan" else "Madani",
             int(s["ayas"]), page_of[first], juz_of[first]),
        )
    for key in order:
        s, a = key
        conn.execute(
            "INSERT INTO ayah VALUES (?,?,?,?,?,?,?,?)",
            (s, a, strip_leading_basmala(uthmani[key], s, a), strip_leading_basmala(simple[key], s, a),
             page_of[key], juz_of[key], quarter_of[key], sajdas.get(key, 0)),
        )
    for idx, s, a in juzs:
        conn.execute("INSERT INTO juz VALUES (?,?,?)", (idx, s, a))

    print("Translations")
    for tid, lang, name, translator, kind in TRANSLATIONS:
        licence = TANZIL_LICENCE_CHANGED if tid in CHANGED_LICENCE else TANZIL_LICENCE
        conn.execute("INSERT INTO translation VALUES (?,?,?,?,?,?,?)",
                     (tid, lang, name, translator, licence, f"https://tanzil.net/trans/{tid}", kind))
        text = parse_translation(fetch(TANZIL_TRANS.format(id=tid), f"{tid}.txt"), order)
        if cut := strip_footnotes(tid, text):
            print(f"  {tid}: {cut} footnote block(s) cut")
        if tid in NFC_TRANSLATIONS:
            print(f"  {tid}: {normalise_nfc(text)} row(s) written in NFC")
        if fixed := fix_letters(tid, text):
            print(f"  {tid}: {fixed} character(s) from TRANSLATION_LETTER_FIXES")
        if repaired := repair_translation(tid, text):
            print(f"  {tid}: {repaired} repair(s) from TRANSLATION_REPAIRS")
        conn.executemany("INSERT INTO ayah_translation VALUES (?,?,?,?)",
                         [(tid, s, a, text[(s, a)]) for (s, a) in order])

    print("Pages, lines, words: reading layout")
    # Materialize every text line's words as mutable entries (not yet written to the DB) so the
    # cross-check below can apply a rule-based correction to a word's text before anything is
    # inserted. `rebuilt` collects each ayah's word entries in reading order for the comparison.
    rebuilt: dict[tuple[int, int], list[dict]] = {}
    pages_out = []
    for p in layout:
        lines_out = []
        for L in p["lines"]:
            t = L["type"]
            if t == "surah-header":
                lines_out.append({"type": "surah", "line": L["line"], "surah": int(L["surah"])})
            elif t == "basmala":
                lines_out.append({"type": "basmala", "line": L["line"]})
            else:
                entries = []
                for pos, w in enumerate(L["words"], start=1):
                    s, a, wi = (int(x) for x in w["location"].split(":"))
                    entry = {"pos": pos, "s": s, "a": a, "wi": wi, "text": clean(w["word"])}
                    entries.append(entry)
                    rebuilt.setdefault((s, a), []).append(entry)
                lines_out.append({"type": "text", "line": L["line"], "words": entries})
        pages_out.append((p["page"], lines_out))

    print("Deriving surah headers positionally (layout's surah-header placement is unreliable)")
    relabelled, synth_headers, synth_basmalas, dropped_headers = derive_surah_headers(pages_out)
    print(f"  {len(relabelled)} header(s) relabelled, {len(synth_headers)} header(s) synthesised, "
          f"{len(synth_basmalas)} basmala(s) synthesised, {len(dropped_headers)} spurious header(s) dropped")

    print("Cross-checking layout words against Tanzil, applying rule-based corrections")
    # Every surah's ayah 1 except Al-Fatiha (1, itself the basmala) and At-Tawbah (9, which has
    # none) carries the basmala inline in Tanzil's ayah text, while the layout stores it as its own
    # `basmala` line with no words (spec §3.2). The basmala is always exactly 4 words, so that known
    # prefix is stripped by count, not by matching it against a reference spelling: Tanzil writes it
    # with an extra shadda ("بِّسْمِ") for at-Tin (95) and al-Qadr (97), a legitimate recitation
    # variant, not a different-length prefix.
    BASMALA_WORD_COUNT = len(uthmani[(1, 1)].split())
    bad = 0
    second_tier: list[tuple[int, int]] = []
    corrections = 0
    for key in order:
        s, a = key
        tanzil_words = uthmani[key].split()
        if a == 1 and s not in (1, 9) and len(tanzil_words) > BASMALA_WORD_COUNT:
            tanzil_words = tanzil_words[BASMALA_WORD_COUNT:]

        entries = rebuilt.get(key, [])
        layout_words = [e["text"].rstrip(ARABIC_INDIC).rstrip() for e in entries]
        expect = strip_for_compare(" ".join(tanzil_words))
        got = strip_for_compare(" ".join(layout_words))
        if expect == got:
            continue
        if expect.replace(" ", "") == got.replace(" ", ""):
            second_tier.append(key)
            continue

        # Word-align on the *comparable* words only: a token that strip_for_compare reduces to
        # nothing (a standalone pause mark or sign token present on one side only) is not a "word"
        # for the purposes of "the word lists have the same length" -- keep the raw word alongside
        # its normalized form so a real content difference can still be found and corrected by
        # position, without off-by-one drift from those dropped tokens.
        tanzil_aligned = [(w, n) for w in tanzil_words if (n := strip_for_compare(w))]
        layout_aligned = [(e, n) for e, w in zip(entries, layout_words) if (n := strip_for_compare(w))]
        diffs = [] if len(tanzil_aligned) != len(layout_aligned) else [
            i for i in range(len(tanzil_aligned)) if tanzil_aligned[i][1] != layout_aligned[i][1]
        ]
        if len(diffs) == 1:
            i = diffs[0]
            tanzil_word = tanzil_aligned[i][0]
            entry = layout_aligned[i][0]
            m = TRAILING_SUFFIX.search(entry["text"])
            digits = m.group(1) if m else ""
            print(f"LAYOUT CORRECTION {entry['s']}:{entry['a']}:{entry['wi']}  "
                  f"layout={entry['text']}  tanzil={tanzil_word}")
            entry["text"] = tanzil_word + digits
            corrections += 1
            continue

        bad += 1
        if bad <= 10:
            print(f"  MISMATCH {key}:\n    tanzil: {expect}\n    layout: {got}")
    if second_tier:
        print(f"  {len(second_tier)} ayah(s) needed the second-tier (spacing-only) comparison: {second_tier}")
    if corrections:
        print(f"  {corrections} layout word(s) corrected to match Tanzil")
    if corrections > 5:
        raise SystemExit(f"{corrections} layout corrections needed -- expected at most 5, investigate before proceeding")
    if bad:
        raise SystemExit(f"{bad} ayahs differ between Tanzil and the layout")

    print("Rewriting every Mushaf word from Tanzil's text")
    for key in order:
        s, a = key
        retext_from_tanzil(rebuilt.get(key, []), strip_leading_basmala(uthmani[key], s, a).split(), key)

    print("Writing pages, lines, words")
    for pn, lines_out in pages_out:
        first_ayah = None
        for L in lines_out:
            if L["type"] == "surah":
                conn.execute("INSERT INTO page_line (page, line, type, surah) VALUES (?,?,?,?)",
                             (pn, L["line"], "surah", L["surah"]))
            elif L["type"] == "basmala":
                conn.execute("INSERT INTO page_line (page, line, type) VALUES (?,?,?)", (pn, L["line"], "basmala"))
            else:
                entries = L["words"]
                fs, fa = entries[0]["s"], entries[0]["a"]
                ls, la = entries[-1]["s"], entries[-1]["a"]
                if first_ayah is None:
                    first_ayah = (fs, fa)
                last_word_text = entries[-1]["text"]
                ends_ayah = last_word_text and last_word_text[-1] in ARABIC_INDIC
                ends_surah = 1 if ends_ayah and la == int(next(x for x in suras if int(x["index"]) == ls)["ayas"]) else 0
                line_text = " ".join(e["text"] for e in entries)
                conn.execute(
                    "INSERT INTO page_line VALUES (?,?,?,?,?,?,?,?,?,?)",
                    (pn, L["line"], "text", None, line_text, fs, fa, ls, la, ends_surah),
                )
                for e in entries:
                    conn.execute("INSERT INTO line_word VALUES (?,?,?,?,?,?,?)",
                                 (pn, L["line"], e["pos"], e["s"], e["a"], e["wi"], e["text"]))
        if first_ayah is None:
            raise SystemExit(f"page {pn} has no text line")
        conn.execute("INSERT INTO page VALUES (?,?,?)", (pn, first_ayah[0], first_ayah[1]))

    conn.execute(f"PRAGMA user_version = {USER_VERSION}")
    conn.commit()


def verify(conn: sqlite3.Connection):
    def one(sql, *args):
        return conn.execute(sql, args).fetchone()[0]
    assert one("SELECT count(*) FROM surah") == 114
    assert len(LATIN_NAMES) == 114 and all(LATIN_NAMES[i] for i in range(1, 115))
    assert one("SELECT name_en FROM surah WHERE number = 77") == "Al-Mursalat"
    assert "Al-Mursalaat" in one("SELECT aliases_en FROM surah WHERE number = 77").split("|")
    assert one("SELECT count(*) FROM ayah") == 6236
    assert one("SELECT count(*) FROM juz") == 30
    assert one("SELECT count(*) FROM page") == 604
    assert one("SELECT count(*) FROM translation") == len(TRANSLATIONS)
    assert one("SELECT count(*) FROM ayah_translation") == 6236 * len(TRANSLATIONS)

    # Every page from 3 to 604 must have between 13 and 16 lines: the header-derivation pass
    # (see derive_surah_headers) inserts up to 2 synthetic lines (header + basmala) or drops a
    # spurious one, so the old fixed "15 lines, with two documented exceptions" assertion no
    # longer holds. Print the distribution so a real regression (e.g. a page collapsing to 1
    # line) is easy to spot even though the bound is loose.
    rows = conn.execute(
        "SELECT page, count(*) FROM page_line WHERE page BETWEEN 3 AND 604 GROUP BY page"
    ).fetchall()
    assert len(rows) == 602, f"expected 602 pages (3..604), got {len(rows)}"
    dist = {}
    for _, c in rows:
        dist[c] = dist.get(c, 0) + 1
    print(f"  page_line line-count distribution (pages 3-604): {dict(sorted(dist.items()))}")
    bad_pages = [(p, c) for p, c in rows if not (13 <= c <= 16)]
    assert not bad_pages, f"page(s) with line count outside [13,16]: {bad_pages}"

    # Exactly one surah-header line per surah, 1..114.
    surah_rows = conn.execute(
        "SELECT surah, count(*) FROM page_line WHERE type='surah' GROUP BY surah ORDER BY surah"
    ).fetchall()
    assert [r[0] for r in surah_rows] == list(range(1, 115)), \
        f"surah header numbers wrong: {[r[0] for r in surah_rows]}"
    assert all(r[1] == 1 for r in surah_rows), f"surah(s) with != 1 header: {surah_rows}"

    # Exactly 112 basmala lines: every surah except Al-Fatiha (1) and At-Tawbah (9).
    assert one("SELECT count(*) FROM page_line WHERE type='basmala'") == 112

    # For every surah 2..114, the basmala (or, for surah 9, the header itself) is immediately
    # followed -- in page/line order -- by a text line whose first word is S:1:1.
    flat = conn.execute("SELECT page, line, type, surah FROM page_line ORDER BY page, line").fetchall()
    header_pos = {r[3]: i for i, r in enumerate(flat) if r[2] == "surah"}
    for s in range(2, 115):
        i = header_pos[s] + 1
        if s != 9:
            assert flat[i][2] == "basmala", f"surah {s}: header not immediately followed by basmala"
            i += 1
        tpage, tline, ttype, _ = flat[i]
        assert ttype == "text", f"surah {s}: expected a text line at {(tpage, tline)}, got {ttype}"
        w = conn.execute(
            "SELECT surah, ayah, word FROM line_word WHERE page=? AND line=? AND position=1", (tpage, tline)
        ).fetchone()
        assert w == (s, 1, 1), f"surah {s}: first word after header/basmala is {w}, expected ({s}, 1, 1)"

    verify_tanzil_bytes(conn)
    assert one("SELECT text_uthmani FROM ayah WHERE surah=1 AND number=1").startswith("بِسْمِ")
    # The basmala is a line of its own in the app; no stored ayah 1 may still start with it.
    for s_, t_ in conn.execute("SELECT surah, text_uthmani FROM ayah WHERE number = 1 AND surah NOT IN (1, 9)"):
        assert " ".join(bare_letters(w) for w in t_.split()[:4]) != BASMALA_SIMPLE, f"basmala still prefixed in {s_}:1"
    assert one("SELECT text_uthmani FROM ayah WHERE surah=2 AND number=1").startswith("الٓمٓ")
    assert one("SELECT text_search FROM ayah WHERE surah=2 AND number=1") == "الم"
    assert one("SELECT page FROM ayah WHERE surah=2 AND number=255") == 42
    assert one("SELECT juz FROM ayah WHERE surah=114 AND number=6") == 30
    # Android's system SQLite has no FTS5 module, so search reads ayah.text_search in Kotlin
    # (see QuranRepository.searchArabic). No FTS shadow table may be left in the file.
    assert one("SELECT count(*) FROM sqlite_master WHERE name LIKE 'ayah_fts%'") == 0, "FTS table present"
    assert one("SELECT count(*) FROM ayah WHERE instr(text_search, 'الحمد') > 0") >= 20
    verify_mushaf_text(conn)
    verify_iqlab_marks(conn)
    verify_glyphs(conn)
    # Tanzil's notice for each of its texts, exactly as the cached source file ends it.
    notices = dict(conn.execute("SELECT source, text FROM notice"))
    assert sorted(notices) == sorted(s for s, _ in TANZIL_NOTICES), f"notice rows: {sorted(notices)}"
    assert one("SELECT count(*) FROM notice WHERE licence_url = ?", TANZIL_TEXT_LICENCE_URL) == len(TANZIL_NOTICES)
    for source, kind in TANZIL_NOTICES:
        assert notices[source].startswith(TANZIL_NOTICE_START + "\n"), f"{source}: not Tanzil's block"
        cached = CACHE / f"{kind}.txt"
        if cached.exists():
            assert notices[source] == tanzil_notice(cached.read_bytes()), f"{source} differs from {cached.name}"
    verify_translation_repairs(conn)
    assert one("PRAGMA user_version") == USER_VERSION
    print("verify: ok")


def verify_tanzil_bytes(conn: sqlite3.Connection):
    """`ayah.text_uthmani` is Tanzil's Uthmani file byte for byte, apart from the basmala taken off
    the first ayah of each surah that carries it: the silent-letter sign stays U+06DF (R1 in
    HafsSpelling draws it as the ring), and the Mushaf's words copy the same bytes (verify_mushaf_text).
    Checked against the cached download itself, not against clean()'s output."""
    def one(sql, *args):
        return conn.execute(sql, args).fetchone()[0]
    cached = CACHE / "uthmani.txt"
    if cached.exists():
        raw = {}
        for line in cached.read_bytes().decode("utf-8").splitlines():
            line = line.replace("\ufeff", "")
            if line and line[0].isdigit():
                s, a, text = line.split("|", 2)
                raw[(int(s), int(a))] = text.strip()
        stored = {(s, a): t for s, a, t in conn.execute("SELECT surah, number, text_uthmani FROM ayah")}
        assert sorted(stored) == sorted(raw), "ayah references differ from Tanzil's file"
        differ = [k for k in sorted(raw) if stored[k] != strip_leading_basmala(raw[k], *k)]
        assert not differ, f"{len(differ)} ayah(s) differ from Tanzil's bytes, first: {differ[:5]}"
    marks = one("SELECT sum(length(text_uthmani) - length(replace(text_uthmani, char(1759), ''))) FROM ayah")
    ayahs = one("SELECT count(*) FROM ayah WHERE instr(text_uthmani, char(1759)) > 0")
    words = one("SELECT sum(length(text) - length(replace(text, char(1759), ''))) FROM line_word")
    assert (marks, ayahs, words) == (3988, 2240, 3988), f"silent-letter signs: {marks} in {ayahs} ayahs, {words} in the Mushaf"
    print(f"  tanzil bytes: all 6236 ayahs are Tanzil's own, {marks} silent-letter signs (U+06DF) kept in {ayahs} ayahs")


MARKUP = re.compile(r"<[^<>]*>")
# The slips TRANSLATION_REPAIRS takes out of ms.basmeih that are no Malay word, and 16:120's "takat".
MALAY_SLIPS = re.compile(
    r"\b(folalu|wahyupunr|menunju|terentu|kepuyaan|mengertikan|memjadi|Al-Qufsran|tatkata|kemaraun|apabiha|Al-quran"
    r"|mengalahkah|sepatunya|lsrail|barpaling|lsmail|berceri|mendaapat|behagiannya|lbu|Harba|hendakah|Sekirany"
    r"|sesugguhnya|nengenai|akibatya|merela|itibar|turukan|mukjzat|dibangitkan|bahkah|oIeh|takat|ddia|memgembara"
    r"|halya|lsa|meyempurnakan|membukitkan|Firan|dikekhendaki|bertindas|seoleh|nimatNya|tldak|kapada|mandapat"
    r"|lblis|kabenaran|terdahuhu|menyelematkan|sepunuh|feadah|berlakunnya|makluk|mangerjakan|Seungguhnya"
    r"|Sesungguhnnya)\b")
# स्पष्ट (clear) where hi.farooq's conversion meant दृष्टि (sight), or with a stray sign after it: "की
# स्पष्ट में" with or without a word between (36:75's "की अपनी स्पष्ट में"), कृपा-स्पष्ट or कृपा स्पष्ट,
# and "स्पष्ट वाले" (29:38's तीक्ष्ण स्पष्ट वाले, sharp-sighted).
HINDI_SPASHT = re.compile(r"की (?:\S+ )?स्पष्ट (से|में|हर)|कृपा[- ]स्पष्ट|स्पष्ट वाले|स्पष्ट[ापि] ")
# The one row it finds that TRANSLATION_REPAIRS leaves, for a Hindi reader: 4:69's "अल्लाह की कृपा
# स्पष्ट रही" reads as Hindi (the grace was evident), though 9:102 and 9:118 write कृपा-दृष्टि.
HINDI_SPASHT_LEFT = {(4, 69)}
# The rest of the conversion's damage around ष्ट, ष्टि, प्त, ह्य and ह्र: the words it left (पथभ्रष्टि,
# प्राप्ती), वह्य (wahy), मह्र (mahr) and the name यह्या with anything but a space, a bracket or a
# sentence mark after them, a word split after ष्ट (निकृष्ट तम, पथभ्रष्ट ता, स्पष्ट तः), a dot against a
# Devanagari letter (अत्.न्त, .दि, .याद), a punctuation mark between such a word and the postposition
# or verb it belongs to (प्राप्त। करो, दृष्टि\ से), and a hyphen and a space after ष्ट, प्त, ह्य or ह्र,
# whatever follows (विनष्ट- कर, प्राप्त- नहीं).
HINDI_CONVERSION = re.compile(
    r"(?<![\u0900-\u097F])(?:पथभ्रष्ट(?:ि|ो|का)|विनष्ट(?:ि|म)|प्राप्त(?:ि|ी)|सृष्टल|प्रविष्ट(?:ि|ी)|इष्टि"
    r"|स्पट्|अनिष्ट्|उत्कृष्ट्|जन्न्तों|याह्या)(?![\u0900-\u097F])"
    r"|ष्ट (?:ता|तः|तम)(?![\u0900-\u097F])|(?:^|[\s\u0900-\u097F])\.[\u0900-\u097F]"
    r"|वह्य(?![\s)]|$)|मह्र(?![\s)ो]|$)|यह्या(?![\s,!?।)]|$)"
    r"|(?:ष्ट|ष्टि|ष्टा|प्त|ह्य|ह्र)[,;!।\-\"\\]\s(?:को|की|के|का|से|में|पर|कर|हो|है|लोग|किताब|प्रमाण|फल|अशोभनीय|निश्चित)"
    r"|(?:ष्ट|प्त|ह्य|ह्र)-\s")
HINDI_NUKTA_LETTERS = "कखगजडढफ"
HINDI_CONSONANTS = {chr(c) for c in range(0x0915, 0x093A)}
HINDI_VOWEL_SIGNS = {chr(c) for c in range(0x093E, 0x094D)} | {"\u0962", "\u0963"}
HINDI_INDEPENDENT_VOWELS = {chr(c) for c in range(0x0904, 0x0915)} | {"\u0960", "\u0961"}
HINDI_SIGNS = {"\u0901", "\u0902", "\u0903"}  # candrabindu, anusvara, visarga
VIRAMA, NUKTA, ZWNJ = "\u094d", "\u093c", "\u200c"
# The one hi.farooq row whose bracket TRANSLATION_REPAIRS leaves open: where it closes is a Hindi
# reader's call (TRANSLATION_REPAIRS' comment).
HINDI_OPEN_BRACKETS = {(2, 167)}
# TranslationTextDbTest's own copy of TRANSLATION_REPAIRS, which pins every entry in the bundled
# file: verify() holds the two to the same entries, so an entry added, changed or dropped here must
# be added, changed or dropped there too.
REPAIR_MIRROR = ROOT / "shared" / "src" / "androidHostTest" / "kotlin" / "world" / "taqwa" / "app" / "quran" / "TranslationRepairTable.kt"
MIRROR_ENTRY = re.compile(r'^\s*TranslationRepair\("([a-z.]+)", (\d+), (\d+), "((?:[^"\\]|\\.)*)", "((?:[^"\\]|\\.)*)"\),\s*$')


def kotlin_string(literal: str) -> str:
    """The text of a Kotlin string literal's body, its escapes read."""
    simple = {"t": "\t", "b": "\b", "n": "\n", "r": "\r", '"': '"', "'": "'", "\\": "\\", "$": "$"}
    return re.sub(r"\\(u[0-9A-Fa-f]{4}|.)", lambda m: chr(int(m.group(1)[1:], 16)) if len(m.group(1)) == 5 else simple[m.group(1)], literal)


def verify_repair_mirror():
    """TranslationTextDbTest's table of every TRANSLATION_REPAIRS entry lists exactly those entries."""
    assert REPAIR_MIRROR.exists(), f"{REPAIR_MIRROR} is missing"
    mirror = []
    for line in REPAIR_MIRROR.read_text(encoding="utf-8").splitlines():
        if line.strip().startswith("TranslationRepair("):
            m = MIRROR_ENTRY.match(line)
            assert m, f"{REPAIR_MIRROR.name}: cannot read {line.strip()!r}"
            mirror.append((m.group(1), int(m.group(2)), int(m.group(3)), kotlin_string(m.group(4)), kotlin_string(m.group(5))))
    listed = [(tid, s, a, damaged, repaired) for tid, entries in TRANSLATION_REPAIRS.items() for s, a, damaged, repaired in entries]
    missing = [e for e in listed if e not in mirror]
    extra = [e for e in mirror if e not in listed]
    assert not missing and not extra and len(mirror) == len(listed), \
        f"{REPAIR_MIRROR.name} differs from TRANSLATION_REPAIRS: not mirrored {missing[:3]}, not listed {extra[:3]}"
    print(f"  repair mirror: TranslationRepairTable.kt pins all {len(listed)} TRANSLATION_REPAIRS entries")


def hindi_marks_misplaced(t: str) -> bool:
    """A vowel sign or virama not on a consonant (or its nukta), a candrabindu, anusvara or visarga on
    neither a letter nor a vowel sign, or a virama before anything but a consonant, a vowel letter
    (2:85's फिद्ए and 17:79's तद्अधिक break the syllable on purpose), a non-joiner or a hyphen: each
    draws as a dotted circle or a stray halant."""
    for i, c in enumerate(t):
        before = t[i - 1] if i else " "
        if c in HINDI_VOWEL_SIGNS or c == VIRAMA:
            if before not in HINDI_CONSONANTS and before != NUKTA:
                return True
        elif c in HINDI_SIGNS:
            if before not in HINDI_CONSONANTS | HINDI_VOWEL_SIGNS | HINDI_INDEPENDENT_VOWELS and before != NUKTA:
                return True
        if c == VIRAMA and (i + 1 == len(t) or (t[i + 1] not in HINDI_CONSONANTS | HINDI_INDEPENDENT_VOWELS and t[i + 1] not in (ZWNJ, "-"))):
            return True
    return False


def brackets_balance(t: str) -> bool:
    depth = 0
    for c in t:
        if c == "(":
            depth += 1
        elif c == ")":
            if not depth:
                return False
            depth -= 1
    return depth == 0


def verify_translation_repairs(conn: sqlite3.Connection):
    """No stored row carries the damage TRANSLATION_REPAIRS removes: a character reference's tail or
    a stray character in the Bengali, a closing bracket the Indonesian never opened or a digit inside
    one of its words, a juz heading or a known slip in the Malay, and in the Hindi a character Hindi
    never writes, a misplaced nukta, vowel sign or virama, the conversion's स्पष्ट or its other stray
    marks, or a bracket left open but 2:167's. Nor does any text keep a tag, the Persian a footnote,
    or the Hindi a form other than NFC. Every entry's repaired text is in its row, and its damaged
    text is not, unless the repair itself writes it. A download with more of it stops the build
    instead of reaching a reader."""
    def rows(tid):
        return conn.execute("SELECT surah, number, text FROM ayah_translation WHERE translation_id = ?", (tid,))

    assert all(unicodedata.is_normalized("NFC", field) for entry in TRANSLATIONS for field in entry), "a TRANSLATIONS name is not in NFC"
    for tid, *_ in TRANSLATIONS:
        for s, a, t in rows(tid):
            assert not MARKUP.search(t), f"{tid} {s}:{a} carries markup"
    for s, a, t in rows("fa.khorramdel"):
        assert "[" not in t and "]" not in t, f"fa.khorramdel {s}:{a} keeps a footnote"
    for s, a, t in rows("ms.basmeih"):
        assert "JUZUK" not in t, f"ms.basmeih {s}:{a} carries a juz heading"
        assert not MALAY_SLIPS.search(t), f"ms.basmeih {s}:{a} carries a slip"
    letters = [damaged for damaged, _, _ in TRANSLATION_LETTER_FIXES["hi.farooq"]]
    for s, a, t in rows("hi.farooq"):
        assert unicodedata.is_normalized("NFC", t), f"hi.farooq {s}:{a} is not in NFC"
        assert not any(c in t for c in letters), f"hi.farooq {s}:{a} carries a character Hindi never writes"
        assert not re.search(r"[\t\\0-9]", t), f"hi.farooq {s}:{a} carries a tab, a backslash or a digit"
        assert all(i and t[i - 1] in HINDI_NUKTA_LETTERS for i, c in enumerate(t) if c == "\N{DEVANAGARI SIGN NUKTA}"), f"hi.farooq {s}:{a} has a nukta off its letter"
        assert bool(HINDI_SPASHT.search(t)) == ((s, a) in HINDI_SPASHT_LEFT), \
            f"hi.farooq {s}:{a} " + ("no longer carries the स्पष्ट HINDI_SPASHT_LEFT names" if (s, a) in HINDI_SPASHT_LEFT else "carries the conversion's स्पष्ट")
        assert not HINDI_CONVERSION.search(t), f"hi.farooq {s}:{a} carries the conversion's {HINDI_CONVERSION.search(t).group(0)!r}"
        assert not hindi_marks_misplaced(t), f"hi.farooq {s}:{a} has a vowel sign, virama or sign off its letter"
        assert brackets_balance(t) != ((s, a) in HINDI_OPEN_BRACKETS), f"hi.farooq {s}:{a}: brackets {'balance' if brackets_balance(t) else 'do not balance'}"
    for tid, entries in TRANSLATION_REPAIRS.items():
        for s, a, damaged, repaired in entries:
            (t,) = conn.execute("SELECT text FROM ayah_translation WHERE translation_id = ? AND surah = ? AND number = ?", (tid, s, a)).fetchone()
            assert repaired in t, f"{tid} {s}:{a} lacks its repair {repaired!r}"
            assert t.count(damaged) == repaired.count(damaged), f"{tid} {s}:{a} still carries {damaged!r}"
    verify_repair_mirror()

    def own_bengali(c):
        return 0x0980 <= ord(c) <= 0x09FF or 0x20 <= ord(c) <= 0x7E or ord(c) in (0x0964, 0x2018, 0x2019)

    for s, a, t in rows("bn.bengali"):
        assert not re.search("#?[0-9]{3,4};", t), f"bn.bengali {s}:{a} carries a character reference's tail"
        assert all(own_bengali(c) for c in t), f"bn.bengali {s}:{a} carries a stray character"
    for s, a, t in rows("id.indonesian"):
        opened = {"]": 0, "}": 0}
        for c in t:
            if c in "[{":
                opened["]" if c == "[" else "}"] += 1
            elif c in "]}":
                assert opened[c], f"id.indonesian {s}:{a} closes a {c} it never opened"
                opened[c] -= 1
        assert not re.search("[A-Za-z][0-9]+[A-Za-z]", t), f"id.indonesian {s}:{a} has a digit inside a word"
    for s, a, t in rows("en.sahih"):
        assert "Allah 's" not in t, f"en.sahih {s}:{a} keeps a space before an apostrophe"
    for s, a, t in rows("bn.bengali"):
        assert not re.search(r"(?<=\s)[\u09be-\u09cd]", t), f"bn.bengali {s}:{a} has a vowel sign after a space"
        assert not re.search(r"[\u0980-\u09ff]\?[\u0980-\u09ff]", t), f"bn.bengali {s}:{a} has a question mark inside a word"
        assert ",\u0983" not in t, f"bn.bengali {s}:{a} has a comma before a visarga"
    print("  translations: no markup, no Persian footnote, no damaged English, Bengali, Indonesian, Malay or Hindi row")


# Every code point the stored Quran text may contain: Arabic letters, harakat, the Quranic
# annotation signs, tatweel, superscript alef, the two spaces and the Arabic-Indic digits.
ALLOWED_CODEPOINTS = (
    set(range(0x0621, 0x063B)) | set(range(0x0640, 0x0656)) | {0x0670, 0x0671}
    | set(range(0x06D6, 0x06EE)) | set(range(0x0660, 0x066A)) | {0x0020, 0x00A0}
)


def verify_mushaf_text(conn: sqlite3.Connection):
    """The Mushaf shows exactly the reader's text: for every one of the 6,236 ayahs, its words in
    page/line/position order, digits removed, joined with single spaces, are byte-for-byte the
    `ayah.text_uthmani` row; word indices run 1..n with no gap; only an ayah's last word carries
    digits and they spell its own number; and no character outside the Quranic set slipped in."""
    words: dict[tuple[int, int], list[tuple[int, str]]] = {}
    for s, a, wi, text in conn.execute(
        "SELECT surah, ayah, word, text FROM line_word ORDER BY page, line, position"
    ):
        words.setdefault((s, a), []).append((wi, text))
        for ch in text:
            assert ord(ch) in ALLOWED_CODEPOINTS, f"{s}:{a}:{wi} carries U+{ord(ch):04X}"
    count = 0
    for s, a, expected in conn.execute("SELECT surah, number, text_uthmani FROM ayah ORDER BY surah, number"):
        for ch in expected:
            assert ord(ch) in ALLOWED_CODEPOINTS, f"ayah {s}:{a} carries U+{ord(ch):04X}"
        entries = words.get((s, a))
        assert entries, f"ayah {s}:{a} has no Mushaf words"
        assert [wi for wi, _ in entries] == list(range(1, len(entries) + 1)), f"{s}:{a} word indices not 1..n in order"
        texts = [t for _, t in entries]
        for t in texts[:-1]:
            assert NBSP not in t and not DIGIT_SUFFIX.search(t), f"{s}:{a}: digits on a word that does not end the ayah"
        last, sep, digits = texts[-1].rpartition(NBSP)
        assert sep and digits == "".join(ARABIC_INDIC[int(d)] for d in str(a)), f"{s}:{a}: last word {texts[-1]!r} lacks its own number"
        joined = " ".join(texts[:-1] + [last])
        assert joined == expected, f"{s}:{a}: Mushaf words differ from ayah text\n  mushaf: {joined}\n  ayah:   {expected}"
        count += 1
    assert count == 6236
    print(f"  mushaf text: all {count} ayahs match text_uthmani word for word")


ARABIC_LETTERS = set(chr(c) for c in range(0x0621, 0x063B)) | set(chr(c) for c in range(0x0641, 0x064B)) | {"\u0671"}
SMALL_MEEMS = "\u06e2\u06ed"   # small high meem, small low meem: the printed Mushaf's iqlab sign
FATHATAN = "\u064b"
BEH = "\u0628"


def verify_iqlab_marks(conn: sqlite3.Connection):
    """Every small meem in the text is an iqlab sign and sits where the Madinah Mushaf puts one: on
    a noon sakinah or a tanween whose next sounded letter is a beh -- in the same word, in the next
    word, at the start of the next ayah, or (at a surah's last ayah) in the basmala that follows
    when recitation continues. A fathatan's own silent alef is skipped. The review of 8 September
    2026 asked for exactly this sweep after a stray meem was suspected; the Tanzil text passes it
    in full, and this keeps it that way."""
    rows = conn.execute("SELECT surah, number, text_uthmani FROM ayah ORDER BY surah, number").fetchall()
    last_ayah = {}
    for s, a, _ in rows:
        last_ayah[s] = max(last_ayah.get(s, 0), a)
    text_of = {(s, a): t for s, a, t in rows}

    def first_letter(t: str):
        return next((c for c in t if c in ARABIC_LETTERS), None)

    total = 0
    bad = []
    for s, a, t in rows:
        for i, c in enumerate(t):
            if c not in SMALL_MEEMS:
                continue
            total += 1
            letters = [ch for ch in t[i + 1:] if ch in ARABIC_LETTERS]
            if letters and letters[0] in "\u0627\u0649" and t[i - 1] == FATHATAN:
                letters = letters[1:]
            if letters:
                ok = letters[0] == BEH
            elif a < last_ayah[s]:
                ok = first_letter(text_of[(s, a + 1)]) == BEH
            else:
                ok = True  # the next surah's basmala begins with beh
            if not ok:
                bad.append((s, a, t[max(0, i - 12):i + 8]))
    assert total == 609, f"expected 609 small meems in the text, found {total}"
    assert not bad, f"{len(bad)} small meem(s) not before a beh: {bad[:5]}"
    print(f"  iqlab: all {total} small meems sit before a beh")


def verify_glyphs(conn: sqlite3.Connection):
    """Shape every stored line, word and ayah with the bundled Hafs font and refuse any run that
    needs a glyph the font lacks (.notdef) or a dotted circle (an orphaned combining mark). This
    is the same HarfBuzz the app's text stack uses on both platforms. Optional: needs the
    `uharfbuzz` package (pip install uharfbuzz); skipped with a warning without it."""
    try:
        import uharfbuzz as hb  # type: ignore
    except ImportError:
        print("  glyphs: uharfbuzz not installed, shaping check skipped (pip install uharfbuzz)")
        return
    font_path = ROOT / "shared" / "src" / "commonMain" / "composeResources" / "font" / "uthmanic_hafs.ttf"
    face = hb.Face(hb.Blob.from_file_path(str(font_path)))
    font = hb.Font(face)
    dotted_circle = font.get_nominal_glyph(0x25CC)
    bad = []

    def check(label: str, text: str, bot: bool):
        buf = hb.Buffer()
        buf.add_str(text)
        buf.guess_segment_properties()
        if bot:
            buf.flags = hb.BufferFlags.BOT | hb.BufferFlags.EOT
        hb.shape(font, buf)
        for info in buf.glyph_infos:
            if info.codepoint == 0 or info.codepoint == dotted_circle:
                bad.append((label, text, info.cluster))
                return

    n = 0
    for page, line, text in conn.execute("SELECT page, line, text FROM page_line WHERE type='text'"):
        check(f"page {page} line {line}", text, bot=True)
        n += 1
    for page, line, pos, text in conn.execute("SELECT page, line, position, text FROM line_word"):
        # Each word is shaped on its own by the Mushaf renderer, so it is checked as a run start.
        check(f"page {page} line {line} word {pos}", text, bot=True)
        n += 1
    for s, a, text in conn.execute("SELECT surah, number, text_uthmani FROM ayah"):
        check(f"ayah {s}:{a}", text, bot=True)
        n += 1
    assert not bad, f"{len(bad)} run(s) shape to a missing glyph or dotted circle, first: {bad[:5]}"
    print(f"  glyphs: {n} runs shaped with the Hafs font, no missing glyph, no dotted circle")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--verify", action="store_true")
    args = ap.parse_args()
    if args.verify:
        with sqlite3.connect(OUT) as conn:
            verify(conn)
        return
    OUT.parent.mkdir(parents=True, exist_ok=True)
    if OUT.exists():
        OUT.unlink()
    conn = sqlite3.connect(OUT)
    conn.execute("PRAGMA journal_mode = OFF")
    build(conn)
    verify(conn)
    conn.execute("VACUUM")
    conn.close()
    print(f"wrote {OUT} ({OUT.stat().st_size / 1e6:.1f} MB)")


if __name__ == "__main__":
    main()
