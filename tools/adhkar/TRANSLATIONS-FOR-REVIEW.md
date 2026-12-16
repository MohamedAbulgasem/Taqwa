# Adhkar translations for review

Drafts by Claude for one reviewer per language: Bengali, French, Indonesian, Turkish and Urdu on 11 October 2026, each reviewed against the Arabic by an independent reading (not a native speaker’s) and shipped since (`tools/adhkar/review/`), and Hindi, Malay and Persian on 3 December 2026. None of the eight has had a native reader yet. In those three, every du‘a was checked twice, independently, against the Arabic and published translations, on 5 December 2026, and the app shows them from 1.9.0. A language ships only after review: that independent reading for the five October languages, those two checks for the three December ones.

**The release switch.** Every file in `shared/src/commonMain/composeResources/files/adhkar/text/` travels in every build, but the app shows a language’s du‘a translations only when its file says `"reviewed": true`; a file that says `false` reads exactly as no file. All eight say `true`: the five October languages since their review, and Hindi, Malay and Persian since 5 December 2026, once every du‘a in them had passed the two checks (see the decisions below). For a language added later, flipping its `reviewed` to `true` once it has passed is what ships it, and nothing else does (move the language from `DRAFTS` to `REVIEWED` in `AdhkarTranslationsTest` in the same change). `en.json`, OpenDua’s published English, is `true`.

## Decisions taken

1. **hisn-085: وَشَرَكِهِ or وَشِرْكِهِ.** Decided by the owner on 11 October 2026: the Arabic stays vowelled وَشَرَكِهِ, *sharakihi*, “his snares”, and the English says what the Arabic on screen says. OpenDua publishes “the evil and shirk of the devil”; `en.json` ships “the evil and snares of the devil” (a `TRANSLATION_REPAIRS` entry in `build_items.py`, so a rebuild writes it again), and all eight translations say snare.
2. **Bengali loanword spelling.** য for ز and ذ in transliterated religious terms: the Lead’s decision in the Bengali review (`review/bn.md`), applied to the shipped text. The one word kept with জ is ওজন (hisn-094), from Arabic وزن: an everyday Bengali word, spelt so in standard dictionaries and in the app’s own Quran translation.
3. **Urdu hisn-078: بِكَ أَصْبَحْنَا.** **تجھ ہی سے**, the literal “by You alone”, in place of the draft’s تیرے ساتھ ہم نے صبح کی: the Urdu review (`review/ur.md`), applied to both wordings.
4. **Persian, Malay and Hindi, without native readers.** The owner’s answer of 5 December 2026: no native reader is available, so each du‘a translation shows only once a strict independent check has passed it. Every du‘a in the three languages was checked twice, independently, against the Arabic and published translations, on 5 December 2026: once for faithfulness to the Arabic and once for how it reads. Malay and Hindi passed all 15 as drafted. Persian passed 13 as drafted; hisn-077 and hisn-094 were corrected and hisn-091 was aligned with hisn-094 (see the Persian section), and the three corrected texts passed both checks again. No native speaker has read any of the three yet; the review lines below stay open for one.
5. **Malay Tasbeeh meaning.** The Tasbeeh screen’s Malay meaning of لا إله إلا الله (`dhikr_meaning_la_ilaha_illallah` in `values-ms`) read «Tiada tuhan melainkan Allah»; since 5 December 2026 it reads «Tiada Tuhan melainkan Allah», capital T, as the Malay du‘a text and Basmeih write it.

## About the drafts

The 15 du‘a of the Morning & Evening Adhkar (Hisn al-Muslim 77–97), translated into Bengali, French, Indonesian, Turkish and Urdu (October) and Hindi, Malay and Persian (December) **from the Arabic**, with OpenDua’s English (CC BY 4.0) as a cross-check only. The four Quran items (Ayat al-Kursi and the three Quls) have no entry: the app shows its own Quran translation for them.

Rules the drafts follow: “Allah” untranslated (আল্লাহ, اللہ); ﷺ after the Prophet’s name; the language’s usual word for رب; no explanatory additions; the Arabic’s sentence boundaries; typographic apostrophes; the register of a careful mosque booklet. Hisn 77 and 78 have a morning and an evening wording, both listed; Hisn 90 is read in the morning only. A first reader’s corrections (the same day) are already in; that reading is not the review.

**How to review.** Each draft is followed by a review line. Tick it if the draft is right as it stands, or write the corrected text after “correction:”. Sign the language’s header when done. Corrections go into `text/<lang>.json` (keep the keys), then `python3 -I tools/adhkar/check_items.py` must pass. Only then is `reviewed` flipped to `true` (see the release switch above).

## Points for every reviewer

- **hisn-084 أَنْ أُغْتَالَ مِنْ تَحْتِي.** The drafts keep the sense of being destroyed unawares from beneath. OpenDua’s English gives the narrator’s explanation instead (“lest I be swallowed up by the earth”).
- **hisn-078 بِكَ أَصْبَحْنَا.** The drafts keep the literal “by You”. Some booklets gloss it as “by Your power” or “by Your grace”; that is an addition the rules leave out, but say if the literal form reads badly.
- **hisn-077 وَأَصْبَحَ الْمُلْكُ لِلَّهِ.** OpenDua’s English shortens this to “all sovereignty belongs to Allah”; the drafts keep that the dominion too has entered the morning (evening), belonging to Allah, as far as the language allows.
- **Sentences.** Each draft breaks where the Arabic does, like the English, except hisn-079, which is five sentences at its five clauses (the English has two), and hisn-088, which ends a sentence before the imperative أَصْلِحْ.
- **The app’s own wording.** Where the app already translates the same words (the Tasbeeh screen’s meanings of سبحان الله وبحمده, لا إله إلا الله, الحمد لله and أستغفر الله), the drafts start from that wording (hisn-077, 091–094, 096), so the same dhikr reads the same in both places.

## Languages

- [Bengali (বাংলা)](#bengali-bn) — `text/bn.json`
- [French (Français)](#french-fr) — `text/fr.json`
- [Hindi (हिन्दी)](#hindi-hi) — `text/hi.json`
- [Indonesian (Bahasa Indonesia)](#indonesian-id) — `text/id.json`
- [Malay (Bahasa Melayu)](#malay-ms) — `text/ms.json`
- [Persian (فارسی)](#persian-fa) — `text/fa.json`
- [Turkish (Türkçe)](#turkish-tr) — `text/tr.json`
- [Urdu (اردو)](#urdu-ur) — `text/ur.json`

---

## Bengali (bn)

বাংলা · `shared/src/commonMain/composeResources/files/adhkar/text/bn.json` · `"reviewed": true` (shown in the app)

Reviewer: ______________________ Date: ____________

Verdict: [ ] ships as drafted [ ] ships with the corrections below [ ] does not ship yet

**Choices to weigh**

- رب is **রব** (as Bengali Hisn al-Muslim booklets print it), not Muhiuddin Khan’s পালনকর্তা; Allah is addressed as **আপনি**; شر is অনিষ্ট throughout, kept apart from سوء الكبر, **বার্ধক্যের মন্দ অবস্থা**; عذاب আযাব, النار জাহান্নাম.
- hisn-085 عالم is **জ্ঞাতা**; hisn-095 متقبلا is **কবুলকৃত** (accepted); hisn-097 is refuge *in* the words, **বাণীসমূহের আশ্রয়**.
- hisn-078 **আপনার দ্বারাই** is the literal “by You”; আপনারই অনুগ্রহে would be the gloss.
- The য/জ spelling of Arabic loans is a decision for the owner (above). hisn-090 writes **মুহাম্মাদ ﷺ-এর** (the case ending after the sign). Typed in NFC (য় as য + ়).

### bn · hisn-077, morning wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذَا الْيَوْمِ وَخَيرَ مَا بَعْدَهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذَا الْيَوْمِ وَشَرِّ مَا بَعْدَهُ، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the morning, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this day and what follows it. I seek refuge in You from the evil of this day and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** আমরা সকালে উপনীত হয়েছি, আর আল্লাহর রাজত্বও সকালে উপনীত হয়েছে। সমস্ত প্রশংসা আল্লাহর জন্য। আল্লাহ ছাড়া কোনো ইলাহ নেই, তিনি একক, তাঁর কোনো শরিক নেই। রাজত্ব তাঁরই এবং প্রশংসাও তাঁরই, আর তিনি সবকিছুর ওপর ক্ষমতাবান। হে আমার রব! আমি আপনার কাছে এই দিনের কল্যাণ এবং এর পরে যা আসে তার কল্যাণ চাই। আমি এই দিনের অনিষ্ট এবং এর পরে যা আসে তার অনিষ্ট থেকে আপনার আশ্রয় চাই। হে আমার রব! আমি অলসতা ও বার্ধক্যের মন্দ অবস্থা থেকে আপনার আশ্রয় চাই। হে আমার রব! আমি জাহান্নামের আযাব ও কবরের আযাব থেকে আপনার আশ্রয় চাই।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-077, evening wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذِهِ اللَّيْلَةِ وَخَيرَ مَا بَعْدَهَا، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذِهِ اللَّيْلَةِ وَشَرِّ مَا بَعْدَهَا، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the evening, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this night and what follows it. I seek refuge in You from the evil of this night and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** আমরা সন্ধ্যায় উপনীত হয়েছি, আর আল্লাহর রাজত্বও সন্ধ্যায় উপনীত হয়েছে। সমস্ত প্রশংসা আল্লাহর জন্য। আল্লাহ ছাড়া কোনো ইলাহ নেই, তিনি একক, তাঁর কোনো শরিক নেই। রাজত্ব তাঁরই এবং প্রশংসাও তাঁরই, আর তিনি সবকিছুর ওপর ক্ষমতাবান। হে আমার রব! আমি আপনার কাছে এই রাতের কল্যাণ এবং এর পরে যা আসে তার কল্যাণ চাই। আমি এই রাতের অনিষ্ট এবং এর পরে যা আসে তার অনিষ্ট থেকে আপনার আশ্রয় চাই। হে আমার রব! আমি অলসতা ও বার্ধক্যের মন্দ অবস্থা থেকে আপনার আশ্রয় চাই। হে আমার রব! আমি জাহান্নামের আযাব ও কবরের আযাব থেকে আপনার আশ্রয় চাই।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-078, morning wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ
- **English (OpenDua):** O Allah, by You we enter the morning, and by You we enter the evening. By You we live and by You we die, and to You is the resurrection.
- **Draft:** হে আল্লাহ! আপনার দ্বারাই আমরা সকালে উপনীত হয়েছি এবং আপনার দ্বারাই আমরা সন্ধ্যায় উপনীত হয়েছি। আপনার দ্বারাই আমরা জীবিত থাকি এবং আপনার দ্বারাই আমরা মৃত্যুবরণ করি, আর আপনার দিকেই পুনরুত্থান।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-078, evening wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ
- **English (OpenDua):** O Allah, by You we enter the evening, and by You we enter the morning. By You we live and by You we die, and to You is our return.
- **Draft:** হে আল্লাহ! আপনার দ্বারাই আমরা সন্ধ্যায় উপনীত হয়েছি এবং আপনার দ্বারাই আমরা সকালে উপনীত হয়েছি। আপনার দ্বারাই আমরা জীবিত থাকি এবং আপনার দ্বারাই আমরা মৃত্যুবরণ করি, আর আপনার দিকেই প্রত্যাবর্তন।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-079

Hisn al-Muslim 79, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلاَّ أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لاَ يَغْفِرُ الذُّنوبَ إِلاَّ أَنْتَ
- **English (OpenDua):** O Allah, You are my Lord, none has the right to be worshipped except You, You created me and I am Your servant and I abide to Your covenant and promise as best I can, I take refuge in You from the evil of which I have committed. I acknowledge Your favour upon me and I acknowledge my sin, so forgive me, for verily none can forgive sin except You.
- **Draft:** হে আল্লাহ! আপনি আমার রব, আপনি ছাড়া কোনো ইলাহ নেই। আপনি আমাকে সৃষ্টি করেছেন এবং আমি আপনার বান্দা। আমি আমার সাধ্যমতো আপনার অঙ্গীকার ও প্রতিশ্রুতির ওপর আছি। আমি যা করেছি তার অনিষ্ট থেকে আপনার আশ্রয় চাই। আমার প্রতি আপনার নিয়ামত আমি আপনার কাছে স্বীকার করি এবং আমার গুনাহও স্বীকার করি, অতএব আমাকে ক্ষমা করুন, কেননা আপনি ছাড়া আর কেউ গুনাহ ক্ষমা করে না।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-084

Hisn al-Muslim 84, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ: فِي دِينِي وَدُنْيَايَ وَأَهْلِي، وَمَالِي، اللَّهُمَّ اسْتُرْ عَوْرَاتِي، وَآمِنْ رَوْعَاتِي، اللَّهُمَّ احْفَظْنِي مِنْ بَينِ يَدَيَّ، وَمِنْ خَلْفِي، وَعَنْ يَمِينِي، وَعَنْ شِمَالِي، وَمِنْ فَوْقِي، وَأَعُوذُ بِعَظَمَتِكَ أَنْ أُغْتَالَ مِنْ تَحْتِي
- **English (OpenDua):** O Allah, I ask You for pardon and well-being in this life and the next. O Allah, I ask You for pardon and well-being in my religious and worldly affairs, and my family and my wealth. O Allah, veil my weaknesses and set at ease my dismay. O Allah, preserve me from the front and from behind and on my right and on my left and from above, and I take refuge with You lest I be swallowed up by the earth.
- **Draft:** হে আল্লাহ! আমি আপনার কাছে দুনিয়া ও আখিরাতে ক্ষমা ও নিরাপত্তা চাই। হে আল্লাহ! আমি আপনার কাছে আমার দ্বীন, আমার দুনিয়া, আমার পরিবার ও আমার সম্পদে ক্ষমা ও নিরাপত্তা চাই। হে আল্লাহ! আমার দোষত্রুটি ঢেকে রাখুন এবং আমার ভয়ভীতি থেকে আমাকে নিরাপদ রাখুন। হে আল্লাহ! আমার সামনে থেকে, আমার পেছন থেকে, আমার ডান দিক থেকে, আমার বাম দিক থেকে এবং আমার ওপর থেকে আমাকে রক্ষা করুন, আর আমার নিচ থেকে অতর্কিতে ধ্বংস হওয়া থেকে আমি আপনার মহত্ত্বের আশ্রয় চাই।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-085

Hisn al-Muslim 85, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ عَالِمَ الغَيْبِ وَالشَّهَادَةِ فَاطِرَ السَّمَوَاتِ وَالْأَرْضِ، رَبَّ كُلِّ شَيْءٍ وَمَلِيكَهُ، أَشْهَدُ أَنْ لاَ إِلَهَ إِلاَّ أَنْتَ، أَعُوذُ بِكَ مِنْ شَرِّ نَفْسِي، وَمِنْ شَرِّ الشَّيْطانِ وَشَرَكِهِ، وَأَنْ أَقْتَرِفَ عَلَى نَفْسِي سُوءاً، أَوْ أَجُرَّهُ إِلَى مُسْلِمٍ
- **English (OpenDua):** O Allah, Knower of the unseen and the seen, Creator of the heavens and the Earth, Lord and Sovereign of all things, I bear witness that none has the right to be worshipped except You. I take refuge in You from the evil of my soul and from the evil and shirk of the devil, and from committing wrong against my soul or bringing such upon another Muslim.
- **Draft:** হে আল্লাহ! অদৃশ্য ও দৃশ্যের জ্ঞাতা, আসমান ও জমিনের স্রষ্টা, সবকিছুর রব ও মালিক! আমি সাক্ষ্য দিচ্ছি যে, আপনি ছাড়া কোনো ইলাহ নেই। আমি আমার নফসের অনিষ্ট থেকে, শয়তানের অনিষ্ট ও তার ফাঁদ থেকে, এবং নিজের ওপর কোনো মন্দ কাজ করা অথবা তা কোনো মুসলিমের দিকে টেনে আনা থেকে আপনার আশ্রয় চাই।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-086

Hisn al-Muslim 86, read morning and evening, said 3 times.

- **Arabic:** بِسْمِ اللَّهِ الَّذِي لاَ يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلاَ فِي السّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ
- **English (OpenDua):** In the name of Allah with whose name nothing is harmed on earth nor in the heavens, and He is the All-Hearing, the All-Knowing.
- **Draft:** আল্লাহর নামে, যাঁর নামের সাথে জমিনে ও আসমানে কোনো কিছুই ক্ষতি করতে পারে না, আর তিনি সর্বশ্রোতা, সর্বজ্ঞ।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-088

Hisn al-Muslim 88, read morning and evening, said once.

- **Arabic:** يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغيثُ أَصْلِحْ لِي شَأْنِيَ كُلَّهُ وَلاَ تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ
- **English (OpenDua):** O Ever Living, O Self-Subsisting and Supporter of all, by Your mercy I seek assistance, rectify for me all of my affairs and do not leave me to myself, even for the blink of an eye.
- **Draft:** হে চিরঞ্জীব, হে সবকিছুর ধারক! আমি আপনার রহমতের মাধ্যমে সাহায্য প্রার্থনা করি। আমার সকল বিষয় সংশোধন করে দিন এবং এক পলকের জন্যও আমাকে আমার নিজের ওপর ছেড়ে দেবেন না।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-090, morning wording only

Hisn al-Muslim 90, read morning only, said once.

- **Arabic:** أَصْبَحْنَا عَلَى فِطْرَةِ الْإِسْلاَمِ، وَعَلَى كَلِمَةِ الْإِخْلاَصِ، وَعَلَى دِينِ نَبِيِّنَا مُحَمَّدٍ صلى الله عليه وسلم، وَعَلَى مِلَّةِ أَبِينَا إِبْرَاهِيمَ، حَنِيفاً مُسْلِماً وَمَا كَانَ مِنَ الْمُشْرِكِينَ
- **English (OpenDua):** We have entered the morning upon the natural way of Islam, the declaration of sincere faith, the religion of our Prophet Muhammad (may Allah’s peace and blessings be upon him), and the faith of our forefather Ibraheem, who was upright, a Muslim, and not among those who associate partners with Allah.
- **Draft:** আমরা সকালে উপনীত হয়েছি ইসলামের ফিতরাতের ওপর, ইখলাসের কালিমার ওপর, আমাদের নবী মুহাম্মাদ ﷺ-এর দ্বীনের ওপর এবং আমাদের পিতা ইবরাহীমের মিল্লাতের ওপর, যিনি ছিলেন একনিষ্ঠ মুসলিম এবং মুশরিকদের অন্তর্ভুক্ত ছিলেন না।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-091

Hisn al-Muslim 91, read morning and evening, said 100 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him.
- **Draft:** আমি আল্লাহর পবিত্রতা ও প্রশংসা ঘোষণা করি।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-092

Hisn al-Muslim 92, read morning and evening, said 10 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** আল্লাহ ছাড়া কোনো ইলাহ নেই, তিনি একক, তাঁর কোনো শরিক নেই, রাজত্ব তাঁরই এবং প্রশংসাও তাঁরই, আর তিনি সবকিছুর ওপর ক্ষমতাবান।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-093

Hisn al-Muslim 93, read morning only, said 100 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ، وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** আল্লাহ ছাড়া কোনো ইলাহ নেই, তিনি একক, তাঁর কোনো শরিক নেই, রাজত্ব তাঁরই এবং প্রশংসাও তাঁরই, আর তিনি সবকিছুর ওপর ক্ষমতাবান।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-094

Hisn al-Muslim 94, read morning only, said 3 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ: عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him by the number of His creation and His pleasure, and by the weight of His throne, and the ink of His words.
- **Draft:** আমি আল্লাহর পবিত্রতা ও প্রশংসা ঘোষণা করি তাঁর সৃষ্টির সংখ্যার সমান, তাঁর নিজের সন্তুষ্টির সমান, তাঁর আরশের ওজনের সমান এবং তাঁর বাণীসমূহের কালির সমান।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-095

Hisn al-Muslim 95, read morning only, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ عِلْماً نَافِعاً، وَرِزْقاً طَيِّباً، وَعَمَلاً مُتَقَبَّلاً
- **English (OpenDua):** O Allah, I ask You for knowledge which is beneficial and sustenance which is good, and deeds which are acceptable.
- **Draft:** হে আল্লাহ! আমি আপনার কাছে উপকারী জ্ঞান, পবিত্র রিযিক এবং কবুলকৃত আমল চাই।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-096

Hisn al-Muslim 96, read morning and evening, said 100 times a day.

- **Arabic:** أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ
- **English (OpenDua):** I seek Allah’s forgiveness and I turn to Him in repentance.
- **Draft:** আমি আল্লাহর কাছে ক্ষমা চাই এবং তাঁর কাছে তাওবা করি।
- **Review:** [ ] correct as drafted · correction:

### bn · hisn-097

Hisn al-Muslim 97, read evening only, said 3 times.

- **Arabic:** أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ
- **English (OpenDua):** I take refuge in Allah’s perfect words from the evil He has created.
- **Draft:** আমি আল্লাহর পরিপূর্ণ বাণীসমূহের আশ্রয় চাই, তিনি যা সৃষ্টি করেছেন তার অনিষ্ট থেকে।
- **Review:** [ ] correct as drafted · correction:

---

## French (fr)

Français · `shared/src/commonMain/composeResources/files/adhkar/text/fr.json` · `"reviewed": true` (shown in the app)

Reviewer: ______________________ Date: ____________

Verdict: [ ] ships as drafted [ ] ships with the corrections below [ ] does not ship yet

**Choices to weigh**

- رب is **Seigneur**; Allah is addressed as **Tu/Toi/Ton** with capitals; “Il n’y a de dieu qu’Allah” as the app already writes it.
- hisn-090 has **Abraham**, the French name Hamidullah’s translation in the app uses (Ibrahim is the alternative), and **monothéiste pur, musulman** for حنيفا مسلما. كلمة الإخلاص is the literal **la parole de la sincérité**; “la parole du monothéisme pur” would gloss it.
- hisn-084 أُغْتَالَ is **anéanti à l’improviste**; hisn-088 أَصْلِحْ لِي is **Arrange pour moi**; hisn-096 أَتُوبُ إِلَيْهِ is **je reviens à Lui repentant**. السميع العليم is **l’Audient, l’Omniscient** (Hamidullah).
- No : ; ! ? appear, so no narrow no-break space is needed; a correction that adds one should use U+202F as the app’s French strings do.

### fr · hisn-077, morning wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذَا الْيَوْمِ وَخَيرَ مَا بَعْدَهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذَا الْيَوْمِ وَشَرِّ مَا بَعْدَهُ، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the morning, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this day and what follows it. I seek refuge in You from the evil of this day and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** Nous voici au matin, et au matin la royauté appartient à Allah. Toute louange revient à Allah. Il n’y a de dieu qu’Allah, seul, sans associé. À Lui la royauté et à Lui la louange, et Il est capable de toute chose. Seigneur, je Te demande le bien de ce jour et le bien de ce qui le suit. Je cherche refuge auprès de Toi contre le mal de ce jour et le mal de ce qui le suit. Seigneur, je cherche refuge auprès de Toi contre la paresse et les maux de la vieillesse. Seigneur, je cherche refuge auprès de Toi contre un châtiment dans le Feu et un châtiment dans la tombe.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-077, evening wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذِهِ اللَّيْلَةِ وَخَيرَ مَا بَعْدَهَا، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذِهِ اللَّيْلَةِ وَشَرِّ مَا بَعْدَهَا، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the evening, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this night and what follows it. I seek refuge in You from the evil of this night and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** Nous voici au soir, et au soir la royauté appartient à Allah. Toute louange revient à Allah. Il n’y a de dieu qu’Allah, seul, sans associé. À Lui la royauté et à Lui la louange, et Il est capable de toute chose. Seigneur, je Te demande le bien de cette nuit et le bien de ce qui la suit. Je cherche refuge auprès de Toi contre le mal de cette nuit et le mal de ce qui la suit. Seigneur, je cherche refuge auprès de Toi contre la paresse et les maux de la vieillesse. Seigneur, je cherche refuge auprès de Toi contre un châtiment dans le Feu et un châtiment dans la tombe.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-078, morning wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ
- **English (OpenDua):** O Allah, by You we enter the morning, and by You we enter the evening. By You we live and by You we die, and to You is the resurrection.
- **Draft:** Ô Allah, c’est par Toi que nous sommes parvenus au matin et par Toi que nous sommes parvenus au soir. Par Toi nous vivons et par Toi nous mourons, et vers Toi est la résurrection.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-078, evening wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ
- **English (OpenDua):** O Allah, by You we enter the evening, and by You we enter the morning. By You we live and by You we die, and to You is our return.
- **Draft:** Ô Allah, c’est par Toi que nous sommes parvenus au soir et par Toi que nous sommes parvenus au matin. Par Toi nous vivons et par Toi nous mourons, et vers Toi est le retour.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-079

Hisn al-Muslim 79, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلاَّ أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لاَ يَغْفِرُ الذُّنوبَ إِلاَّ أَنْتَ
- **English (OpenDua):** O Allah, You are my Lord, none has the right to be worshipped except You, You created me and I am Your servant and I abide to Your covenant and promise as best I can, I take refuge in You from the evil of which I have committed. I acknowledge Your favour upon me and I acknowledge my sin, so forgive me, for verily none can forgive sin except You.
- **Draft:** Ô Allah, Tu es mon Seigneur, il n’y a de dieu que Toi. Tu m’as créé et je suis Ton serviteur. Je reste fidèle à Ton pacte et à Ta promesse autant que je le peux. Je cherche refuge auprès de Toi contre le mal de ce que j’ai fait. Je reconnais devant Toi Ton bienfait envers moi, et je reconnais mon péché, pardonne-moi donc, car nul autre que Toi ne pardonne les péchés.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-084

Hisn al-Muslim 84, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ: فِي دِينِي وَدُنْيَايَ وَأَهْلِي، وَمَالِي، اللَّهُمَّ اسْتُرْ عَوْرَاتِي، وَآمِنْ رَوْعَاتِي، اللَّهُمَّ احْفَظْنِي مِنْ بَينِ يَدَيَّ، وَمِنْ خَلْفِي، وَعَنْ يَمِينِي، وَعَنْ شِمَالِي، وَمِنْ فَوْقِي، وَأَعُوذُ بِعَظَمَتِكَ أَنْ أُغْتَالَ مِنْ تَحْتِي
- **English (OpenDua):** O Allah, I ask You for pardon and well-being in this life and the next. O Allah, I ask You for pardon and well-being in my religious and worldly affairs, and my family and my wealth. O Allah, veil my weaknesses and set at ease my dismay. O Allah, preserve me from the front and from behind and on my right and on my left and from above, and I take refuge with You lest I be swallowed up by the earth.
- **Draft:** Ô Allah, je Te demande le pardon et la préservation dans ce monde et dans l’au-delà. Ô Allah, je Te demande le pardon et la préservation dans ma religion, ma vie d’ici-bas, ma famille et mes biens. Ô Allah, voile mes défauts et apaise mes frayeurs. Ô Allah, protège-moi par-devant et par-derrière, à ma droite et à ma gauche, et par en haut, et je cherche refuge auprès de Ta grandeur pour ne pas être anéanti à l’improviste par en bas.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-085

Hisn al-Muslim 85, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ عَالِمَ الغَيْبِ وَالشَّهَادَةِ فَاطِرَ السَّمَوَاتِ وَالْأَرْضِ، رَبَّ كُلِّ شَيْءٍ وَمَلِيكَهُ، أَشْهَدُ أَنْ لاَ إِلَهَ إِلاَّ أَنْتَ، أَعُوذُ بِكَ مِنْ شَرِّ نَفْسِي، وَمِنْ شَرِّ الشَّيْطانِ وَشَرَكِهِ، وَأَنْ أَقْتَرِفَ عَلَى نَفْسِي سُوءاً، أَوْ أَجُرَّهُ إِلَى مُسْلِمٍ
- **English (OpenDua):** O Allah, Knower of the unseen and the seen, Creator of the heavens and the Earth, Lord and Sovereign of all things, I bear witness that none has the right to be worshipped except You. I take refuge in You from the evil of my soul and from the evil and shirk of the devil, and from committing wrong against my soul or bringing such upon another Muslim.
- **Draft:** Ô Allah, Connaisseur de l’invisible et du visible, Créateur des cieux et de la terre, Seigneur et Souverain de toute chose, j’atteste qu’il n’y a de dieu que Toi. Je cherche refuge auprès de Toi contre le mal de mon âme, contre le mal de Satan et contre ses pièges, et contre le fait de commettre un mal contre moi-même ou de l’attirer sur un musulman.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-086

Hisn al-Muslim 86, read morning and evening, said 3 times.

- **Arabic:** بِسْمِ اللَّهِ الَّذِي لاَ يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلاَ فِي السّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ
- **English (OpenDua):** In the name of Allah with whose name nothing is harmed on earth nor in the heavens, and He is the All-Hearing, the All-Knowing.
- **Draft:** Au nom d’Allah, avec le nom duquel rien ne peut nuire, ni sur la terre ni dans le ciel, et Il est l’Audient, l’Omniscient.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-088

Hisn al-Muslim 88, read morning and evening, said once.

- **Arabic:** يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغيثُ أَصْلِحْ لِي شَأْنِيَ كُلَّهُ وَلاَ تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ
- **English (OpenDua):** O Ever Living, O Self-Subsisting and Supporter of all, by Your mercy I seek assistance, rectify for me all of my affairs and do not leave me to myself, even for the blink of an eye.
- **Draft:** Ô Vivant, ô Toi qui subsistes par Toi-même, c’est par Ta miséricorde que j’implore secours. Arrange pour moi toutes mes affaires et ne m’abandonne pas à moi-même, ne serait-ce que le temps d’un clin d’œil.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-090, morning wording only

Hisn al-Muslim 90, read morning only, said once.

- **Arabic:** أَصْبَحْنَا عَلَى فِطْرَةِ الْإِسْلاَمِ، وَعَلَى كَلِمَةِ الْإِخْلاَصِ، وَعَلَى دِينِ نَبِيِّنَا مُحَمَّدٍ صلى الله عليه وسلم، وَعَلَى مِلَّةِ أَبِينَا إِبْرَاهِيمَ، حَنِيفاً مُسْلِماً وَمَا كَانَ مِنَ الْمُشْرِكِينَ
- **English (OpenDua):** We have entered the morning upon the natural way of Islam, the declaration of sincere faith, the religion of our Prophet Muhammad (may Allah’s peace and blessings be upon him), and the faith of our forefather Ibraheem, who was upright, a Muslim, and not among those who associate partners with Allah.
- **Draft:** Nous voici au matin sur la nature originelle de l’islam, sur la parole de la sincérité, sur la religion de notre Prophète Muhammad ﷺ et sur la voie de notre père Abraham, qui était un monothéiste pur, musulman, et n’était pas du nombre des associateurs.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-091

Hisn al-Muslim 91, read morning and evening, said 100 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him.
- **Draft:** Gloire et louange à Allah.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-092

Hisn al-Muslim 92, read morning and evening, said 10 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** Il n’y a de dieu qu’Allah, seul, sans associé, à Lui la royauté et à Lui la louange, et Il est capable de toute chose.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-093

Hisn al-Muslim 93, read morning only, said 100 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ، وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** Il n’y a de dieu qu’Allah, seul, sans associé, à Lui la royauté et à Lui la louange, et Il est capable de toute chose.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-094

Hisn al-Muslim 94, read morning only, said 3 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ: عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him by the number of His creation and His pleasure, and by the weight of His throne, and the ink of His words.
- **Draft:** Gloire et louange à Allah, selon le nombre de Ses créatures, Son propre agrément, le poids de Son Trône et l’encre de Ses paroles.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-095

Hisn al-Muslim 95, read morning only, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ عِلْماً نَافِعاً، وَرِزْقاً طَيِّباً، وَعَمَلاً مُتَقَبَّلاً
- **English (OpenDua):** O Allah, I ask You for knowledge which is beneficial and sustenance which is good, and deeds which are acceptable.
- **Draft:** Ô Allah, je Te demande une science utile, une subsistance pure et une œuvre acceptée.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-096

Hisn al-Muslim 96, read morning and evening, said 100 times a day.

- **Arabic:** أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ
- **English (OpenDua):** I seek Allah’s forgiveness and I turn to Him in repentance.
- **Draft:** Je demande pardon à Allah et je reviens à Lui repentant.
- **Review:** [ ] correct as drafted · correction:

### fr · hisn-097

Hisn al-Muslim 97, read evening only, said 3 times.

- **Arabic:** أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ
- **English (OpenDua):** I take refuge in Allah’s perfect words from the evil He has created.
- **Draft:** Je cherche refuge auprès des paroles parfaites d’Allah contre le mal de ce qu’Il a créé.
- **Review:** [ ] correct as drafted · correction:

## Hindi (hi)

हिन्दी · `shared/src/commonMain/composeResources/files/adhkar/text/hi.json` · `"reviewed": true` (shown in the app)

Drafted 3 December 2026 from the Arabic, with OpenDua’s English as a cross-check, by the rules above. A second reader went through every wording the same day, against the Arabic, hi.farooq and the reviewed Urdu, and found nothing to correct in the text; its notes are in the list below. That reading is not the review: no native speaker has read the draft yet.

**Checked:** every du‘a in this section was checked twice, independently, against the Arabic and published translations, on 5 December 2026, and the app shows it from 1.9.0; no native speaker has read it yet.

Reviewer: ______________________ Date: ____________

Verdict: [ ] ships as drafted [ ] ships with the corrections below [ ] does not ship yet

**Choices to weigh**

- Register: the Hindustani of Indian Muslims’ du‘a books, in standard Devanagari. Allah is addressed as **तू / तेरा / तुझसे**, with imperatives in the तू-form (**माफ़ कर दे**, **हिफ़ाज़त कर**). The vocative is **ऐ**, not हे. Verbs are masculine, as booklets print them; a woman reads करती हूँ, चाहती हूँ.
- Terms. رب is **रब** (“ऐ मेरे रब!”), as the app’s Hindi Quran translation (hi.farooq) writes it. لا إله إلا الله is **अल्लाह के सिवा कोई इबादत के लायक़ नहीं**; **माबूद** is the one-word alternative. أعوذ is **पनाह चाहता हूँ**; hi.farooq’s Quls say **शरण लेता हूँ**, though it has पनाह too (an-Nahl 98: अल्लाह की पनाह माँग लिया करो). أسأل is **माँगता हूँ**, not the Urdu calque सवाल करता हूँ.
- More terms. شر is **बुराई** throughout, as hi.farooq has it in al-Falaq and an-Nas, and سوء الكبر is kept apart as **बुढ़ापे की बुरी हालत**. الملك is **बादशाही** (hi.farooq, at-Taghabun 1). قدير is **हर चीज़ पर क़ुदरत रखता है**; the booklet form is **क़ादिर है**. غفر is **माफ़**; the booklet form is **बख़्श दे**. النار is **जहन्नम** and عذاب is **अज़ाब**.
- Quranic phrases follow hi.farooq’s meaning, and its words where they are plain:
  - hisn-078: النشور is **दोबारा उठकर जाना** (al-Mulk 15). The दोबारा is hi.farooq’s; without it, उठकर जाना also reads “get up and go”. المصير is **तेरी ही ओर लौटना है**, word for word as al-Baqarah 285.
  - hisn-088: القيوم is **सबको सँभालने और क़ायम रखने वाले**, as hi.farooq’s Ayat al-Kursi has it, in the same sets.
  - hisn-090: حنيفا is **सबसे कटकर एक अल्लाह के हो गए थे** (an-Nisa 125). hi.farooq has “एक का”; अल्लाह is named here because “एक के” alone reads cryptic, and al-Baqarah 135 puts it in brackets. The Arabic’s حَنِيفاً مُسْلِماً وَمَا كَانَ مِنَ الْمُشْرِكِينَ is word for word Al Imran 67, where hi.farooq has एक ओर को होकर रहनेवाला मुस्लिम … मुशरिकों में से न था; the draft takes an-Nisa’s clearer wording for حنيفا and Al Imran’s **मुशरिकों में से न थे**.
  - hisn-097: **जो कुछ भी उसने पैदा किया उसकी बुराई से** is al-Falaq 2, word for word. The Urdu review aligned the same three words with Junagarhi in the same way.
- hisn-096: أتوب إليه is **उसके आगे तौबा करता हूँ** (hi.farooq, at-Tahrim 8 and al-Ahqaf 15). Avoid “अल्लाह से तौबा करता हूँ”: in Hindi, “X से तौबा” means swearing X off.
- Single items:
  - hisn-078: بِكَ is **तुझी से**, “by You alone”, the Urdu review’s تجھ ہی سے.
  - hisn-084: أُغْتَالَ is **अचानक हलाक कर दिया जाऊँ**, destroyed unawares from beneath, not OpenDua’s gloss. آمِنْ رَوْعَاتِي is **मुझे मेरी घबराहटों से अमन दे**.
  - hisn-085: عالم الغيب والشهادة is **छिपे और खुले को जानने वाले** (hi.farooq, al-An‘am 73: छिपी और खुली चीज़); ग़ैब और ज़ाहिर is the Islamic-term alternative. az-Zumar 46 calls on Allah by the same two names, and there hi.farooq has the learned परोक्ष और प्रत्यक्ष के जाननेवाले; the plain words are kept here. أقترف على نفسي سوءًا is **अपने आप पर कोई बुराई करूँ**, with hi.farooq’s own अपने आप पर (Al Imran 135: अपने आप पर ज़ुल्म), and أجره is **खींच ले जाऊँ**.
  - hisn-090: Ibrahim is **पिता**. hi.farooq’s al-Hajj 78 has बाप, which reads blunt in written Hindi. There is no अलैहिस्सलाम, since the Arabic has none. The name is **इब्राहीम**, the usual Hindi spelling; hi.farooq writes इबराहीम, so the app’s Quran pages spell it differently.
- Words a reviewer may want plainer: आफ़ियत (सलामती), अज़मत (बड़ाई), हलाक (तबाह), मिल्लत (तरीक़ा), मख़लूक़ (पैदा की हुई चीज़ें), कलिमात (बातें), इख़लास. The idiom **हमने सुबह की / शाम की** is the Urdu form; the calque would be हम सुबह में दाख़िल हुए.
- Orthography: nukta letters are stored NFC (base letter + U+093C, none of U+0958–U+095F). Chandrabindu marks a nasal vowel (हूँ, माँगता, पहुँचा, सँभालने), and **वाले** is written apart after a verb (जानने वाले), joined only in the noun घरवाले. । ends a sentence, ! follows a vocative, and ﷺ follows मुहम्मद. A script checked every character: only Devanagari, the space, the comma, !, । and ﷺ occur.
- The app’s own wording: the Tasbeeh screen’s Hindi meanings (`dhikr_meaning_*` in `values-hi`) were not written when this was drafted. hisn-077, 091–094 and 096 use **अल्लाह पाक है और उसी की तारीफ़ है**, **सारी तारीफ़ अल्लाह ही के लिए है**, **अल्लाह के सिवा कोई इबादत के लायक़ नहीं** and **मैं अल्लाह से माफ़ी माँगता हूँ**. Those strings were written after this draft, and say the same words.
- The Quran pages (Ayat al-Kursi and the three Quls) have no entry here: the app shows hi.farooq for them. The rows they show carry slips for the Quran repair pass:
  - al-Falaq 4: गाँठो for गाँठों, and मारने-वालों;
  - an-Nas 5 and 6: हैं for है;
  - an-Nas opens a quotation mark and never closes it;
  - Ayat al-Kursi has no final ।.

### hi · hisn-077, morning wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذَا الْيَوْمِ وَخَيرَ مَا بَعْدَهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذَا الْيَوْمِ وَشَرِّ مَا بَعْدَهُ، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the morning, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this day and what follows it. I seek refuge in You from the evil of this day and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** हमने सुबह की और अल्लाह की बादशाही ने भी सुबह की। सारी तारीफ़ अल्लाह ही के लिए है। अल्लाह के सिवा कोई इबादत के लायक़ नहीं, वह अकेला है, उसका कोई शरीक नहीं। उसी की बादशाही है और उसी की तारीफ़ है, और वह हर चीज़ पर क़ुदरत रखता है। ऐ मेरे रब! मैं तुझसे इस दिन की भलाई और इसके बाद की भलाई माँगता हूँ। मैं इस दिन की बुराई और इसके बाद की बुराई से तेरी पनाह चाहता हूँ। ऐ मेरे रब! मैं सुस्ती और बुढ़ापे की बुरी हालत से तेरी पनाह चाहता हूँ। ऐ मेरे रब! मैं जहन्नम के अज़ाब और क़ब्र के अज़ाब से तेरी पनाह चाहता हूँ।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-077, evening wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذِهِ اللَّيْلَةِ وَخَيرَ مَا بَعْدَهَا، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذِهِ اللَّيْلَةِ وَشَرِّ مَا بَعْدَهَا، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the evening, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this night and what follows it. I seek refuge in You from the evil of this night and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** हमने शाम की और अल्लाह की बादशाही ने भी शाम की। सारी तारीफ़ अल्लाह ही के लिए है। अल्लाह के सिवा कोई इबादत के लायक़ नहीं, वह अकेला है, उसका कोई शरीक नहीं। उसी की बादशाही है और उसी की तारीफ़ है, और वह हर चीज़ पर क़ुदरत रखता है। ऐ मेरे रब! मैं तुझसे इस रात की भलाई और इसके बाद की भलाई माँगता हूँ। मैं इस रात की बुराई और इसके बाद की बुराई से तेरी पनाह चाहता हूँ। ऐ मेरे रब! मैं सुस्ती और बुढ़ापे की बुरी हालत से तेरी पनाह चाहता हूँ। ऐ मेरे रब! मैं जहन्नम के अज़ाब और क़ब्र के अज़ाब से तेरी पनाह चाहता हूँ।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-078, morning wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ
- **English (OpenDua):** O Allah, by You we enter the morning, and by You we enter the evening. By You we live and by You we die, and to You is the resurrection.
- **Draft:** ऐ अल्लाह! तुझी से हमने सुबह की और तुझी से हमने शाम की। तुझी से हम जीते हैं और तुझी से हम मरते हैं, और तेरी ही ओर दोबारा उठकर जाना है।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-078, evening wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ
- **English (OpenDua):** O Allah, by You we enter the evening, and by You we enter the morning. By You we live and by You we die, and to You is our return.
- **Draft:** ऐ अल्लाह! तुझी से हमने शाम की और तुझी से हमने सुबह की। तुझी से हम जीते हैं और तुझी से हम मरते हैं, और तेरी ही ओर लौटना है।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-079

Hisn al-Muslim 79, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلاَّ أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لاَ يَغْفِرُ الذُّنوبَ إِلاَّ أَنْتَ
- **English (OpenDua):** O Allah, You are my Lord, none has the right to be worshipped except You, You created me and I am Your servant and I abide to Your covenant and promise as best I can, I take refuge in You from the evil of which I have committed. I acknowledge Your favour upon me and I acknowledge my sin, so forgive me, for verily none can forgive sin except You.
- **Draft:** ऐ अल्लाह! तू मेरा रब है, तेरे सिवा कोई इबादत के लायक़ नहीं। तूने मुझे पैदा किया और मैं तेरा बंदा हूँ। मैं अपनी ताक़त भर तेरे अहद और तेरे वादे पर क़ायम हूँ। मैं अपने किए की बुराई से तेरी पनाह चाहता हूँ। मैं तेरे सामने अपने ऊपर तेरी नेमत का इक़रार करता हूँ और अपने गुनाह का इक़रार करता हूँ, इसलिए मुझे माफ़ कर दे, क्योंकि तेरे सिवा कोई गुनाहों को माफ़ नहीं करता।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-084

Hisn al-Muslim 84, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ: فِي دِينِي وَدُنْيَايَ وَأَهْلِي، وَمَالِي، اللَّهُمَّ اسْتُرْ عَوْرَاتِي، وَآمِنْ رَوْعَاتِي، اللَّهُمَّ احْفَظْنِي مِنْ بَينِ يَدَيَّ، وَمِنْ خَلْفِي، وَعَنْ يَمِينِي، وَعَنْ شِمَالِي، وَمِنْ فَوْقِي، وَأَعُوذُ بِعَظَمَتِكَ أَنْ أُغْتَالَ مِنْ تَحْتِي
- **English (OpenDua):** O Allah, I ask You for pardon and well-being in this life and the next. O Allah, I ask You for pardon and well-being in my religious and worldly affairs, and my family and my wealth. O Allah, veil my weaknesses and set at ease my dismay. O Allah, preserve me from the front and from behind and on my right and on my left and from above, and I take refuge with You lest I be swallowed up by the earth.
- **Draft:** ऐ अल्लाह! मैं तुझसे दुनिया और आख़िरत में माफ़ी और आफ़ियत माँगता हूँ। ऐ अल्लाह! मैं तुझसे अपने दीन, अपनी दुनिया, अपने घरवालों और अपने माल में माफ़ी और आफ़ियत माँगता हूँ। ऐ अल्लाह! मेरे ऐबों पर पर्दा डाल दे और मुझे मेरी घबराहटों से अमन दे। ऐ अल्लाह! मेरे आगे से, मेरे पीछे से, मेरी दाईं ओर से, मेरी बाईं ओर से और मेरे ऊपर से मेरी हिफ़ाज़त कर, और मैं तेरी अज़मत की पनाह चाहता हूँ इस बात से कि मैं अपने नीचे से अचानक हलाक कर दिया जाऊँ।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-085

Hisn al-Muslim 85, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ عَالِمَ الغَيْبِ وَالشَّهَادَةِ فَاطِرَ السَّمَوَاتِ وَالْأَرْضِ، رَبَّ كُلِّ شَيْءٍ وَمَلِيكَهُ، أَشْهَدُ أَنْ لاَ إِلَهَ إِلاَّ أَنْتَ، أَعُوذُ بِكَ مِنْ شَرِّ نَفْسِي، وَمِنْ شَرِّ الشَّيْطانِ وَشَرَكِهِ، وَأَنْ أَقْتَرِفَ عَلَى نَفْسِي سُوءاً، أَوْ أَجُرَّهُ إِلَى مُسْلِمٍ
- **English (OpenDua):** O Allah, Knower of the unseen and the seen, Creator of the heavens and the Earth, Lord and Sovereign of all things, I bear witness that none has the right to be worshipped except You. I take refuge in You from the evil of my soul and from the evil and snares of the devil, and from committing wrong against my soul or bringing such upon another Muslim.
- **Draft:** ऐ अल्लाह! छिपे और खुले को जानने वाले, आसमानों और ज़मीन को पैदा करने वाले, हर चीज़ के रब और उसके मालिक! मैं गवाही देता हूँ कि तेरे सिवा कोई इबादत के लायक़ नहीं। मैं अपने नफ़्स की बुराई से, शैतान की बुराई और उसके जाल से, और इस बात से कि मैं अपने आप पर कोई बुराई करूँ या उसे किसी मुसलमान की ओर खींच ले जाऊँ, तेरी पनाह चाहता हूँ।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-086

Hisn al-Muslim 86, read morning and evening, said 3 times.

- **Arabic:** بِسْمِ اللَّهِ الَّذِي لاَ يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلاَ فِي السّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ
- **English (OpenDua):** In the name of Allah with whose name nothing is harmed on earth nor in the heavens, and He is the All-Hearing, the All-Knowing.
- **Draft:** अल्लाह के नाम से, जिसके नाम के साथ न ज़मीन में कोई चीज़ नुक़सान पहुँचा सकती है और न आसमान में, और वह सब कुछ सुनने वाला, सब कुछ जानने वाला है।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-088

Hisn al-Muslim 88, read morning and evening, said once.

- **Arabic:** يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغيثُ أَصْلِحْ لِي شَأْنِيَ كُلَّهُ وَلاَ تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ
- **English (OpenDua):** O Ever Living, O Self-Subsisting and Supporter of all, by Your mercy I seek assistance, rectify for me all of my affairs and do not leave me to myself, even for the blink of an eye.
- **Draft:** ऐ हमेशा ज़िंदा रहने वाले! ऐ सबको सँभालने और क़ायम रखने वाले! मैं तेरी ही रहमत के सहारे फ़रियाद करता हूँ। मेरे सारे काम दुरुस्त कर दे और पलक झपकने भर के लिए भी मुझे मेरे नफ़्स के हवाले न कर।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-090, morning wording only

Hisn al-Muslim 90, read morning only, said once.

- **Arabic:** أَصْبَحْنَا عَلَى فِطْرَةِ الْإِسْلاَمِ، وَعَلَى كَلِمَةِ الْإِخْلاَصِ، وَعَلَى دِينِ نَبِيِّنَا مُحَمَّدٍ صلى الله عليه وسلم، وَعَلَى مِلَّةِ أَبِينَا إِبْرَاهِيمَ، حَنِيفاً مُسْلِماً وَمَا كَانَ مِنَ الْمُشْرِكِينَ
- **English (OpenDua):** We have entered the morning upon the natural way of Islam, the declaration of sincere faith, the religion of our Prophet Muhammad (may Allah’s peace and blessings be upon him), and the faith of our forefather Ibraheem, who was upright, a Muslim, and not among those who associate partners with Allah.
- **Draft:** हमने इस्लाम की फ़ितरत पर सुबह की, और इख़लास के कलिमे पर, और अपने नबी मुहम्मद ﷺ के दीन पर, और अपने पिता इब्राहीम की मिल्लत पर, जो सबसे कटकर एक अल्लाह के हो गए थे, मुसलमान थे और मुशरिकों में से न थे।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-091

Hisn al-Muslim 91, read morning and evening, said 100 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him.
- **Draft:** अल्लाह पाक है और उसी की तारीफ़ है।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-092

Hisn al-Muslim 92, read morning and evening, said 10 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** अल्लाह के सिवा कोई इबादत के लायक़ नहीं, वह अकेला है, उसका कोई शरीक नहीं, उसी की बादशाही है और उसी की तारीफ़ है, और वह हर चीज़ पर क़ुदरत रखता है।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-093

Hisn al-Muslim 93, read morning only, said 100 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ، وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** अल्लाह के सिवा कोई इबादत के लायक़ नहीं, वह अकेला है, उसका कोई शरीक नहीं, उसी की बादशाही है और उसी की तारीफ़ है, और वह हर चीज़ पर क़ुदरत रखता है।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-094

Hisn al-Muslim 94, read morning only, said 3 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ: عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him by the number of His creation and His pleasure, and by the weight of His throne, and the ink of His words.
- **Draft:** अल्लाह पाक है और उसी की तारीफ़ है, उसकी मख़लूक़ की गिनती के बराबर, उसकी अपनी रज़ा के बराबर, उसके अर्श के वज़न के बराबर और उसके कलिमात की स्याही के बराबर।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-095

Hisn al-Muslim 95, read morning only, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ عِلْماً نَافِعاً، وَرِزْقاً طَيِّباً، وَعَمَلاً مُتَقَبَّلاً
- **English (OpenDua):** O Allah, I ask You for knowledge which is beneficial and sustenance which is good, and deeds which are acceptable.
- **Draft:** ऐ अल्लाह! मैं तुझसे फ़ायदेमंद इल्म, पाकीज़ा रिज़्क़ और क़ुबूल होने वाला अमल माँगता हूँ।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-096

Hisn al-Muslim 96, read morning and evening, said 100 times a day.

- **Arabic:** أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ
- **English (OpenDua):** I seek Allah’s forgiveness and I turn to Him in repentance.
- **Draft:** मैं अल्लाह से माफ़ी माँगता हूँ और उसके आगे तौबा करता हूँ।
- **Review:** [ ] correct as drafted · correction:

### hi · hisn-097

Hisn al-Muslim 97, read evening only, said 3 times.

- **Arabic:** أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ
- **English (OpenDua):** I take refuge in Allah’s perfect words from the evil He has created.
- **Draft:** मैं अल्लाह के मुकम्मल कलिमात की पनाह चाहता हूँ, जो कुछ भी उसने पैदा किया उसकी बुराई से।
- **Review:** [ ] correct as drafted · correction:

---

## Indonesian (id)

Bahasa Indonesia · `shared/src/commonMain/composeResources/files/adhkar/text/id.json` · `"reviewed": true` (shown in the app)

Reviewer: ______________________ Date: ____________

Verdict: [ ] ships as drafted [ ] ships with the corrections below [ ] does not ship yet

**Choices to weigh**

- رب is **Tuhan** (“Ya Tuhanku”); Allah is addressed as **Engkau / -Mu**; the first person is **aku**, as in the app’s strings.
- KBBI spellings: **Mahakuasa, Mahahidup** (joined before a root word), **Maha Mendengar, Maha Mengetahui** (apart before an affixed one), gaib, setan, keridaan, Arasy, bertobat.
- hisn-084 عوراتي is **aib-aibku** (faults), not “auratku”, which in Indonesian means the body’s private parts. hisn-077 is “dan pada pagi ini kerajaan milik Allah”; many booklets write “dan kerajaan hanya milik Allah”.
- hisn-079 شر ما صنعت is **keburukan apa yang telah kuperbuat** (the evil *of what* I did); hisn-094 رضا نفسه is **keridaan diri-Nya**; hisn-088 القيوم is **Yang Maha Berdiri Sendiri** (Kemenag’s 2:255 has “terus menerus mengurus (makhluk-Nya)”).

### id · hisn-077, morning wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذَا الْيَوْمِ وَخَيرَ مَا بَعْدَهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذَا الْيَوْمِ وَشَرِّ مَا بَعْدَهُ، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the morning, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this day and what follows it. I seek refuge in You from the evil of this day and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** Kami telah memasuki waktu pagi, dan pada pagi ini kerajaan milik Allah. Segala puji bagi Allah. Tiada tuhan selain Allah semata, tiada sekutu bagi-Nya. Bagi-Nya kerajaan dan bagi-Nya segala puji, dan Dia Mahakuasa atas segala sesuatu. Ya Tuhanku, aku memohon kepada-Mu kebaikan yang ada pada hari ini dan kebaikan sesudahnya. Aku berlindung kepada-Mu dari keburukan yang ada pada hari ini dan keburukan sesudahnya. Ya Tuhanku, aku berlindung kepada-Mu dari kemalasan dan buruknya masa tua. Ya Tuhanku, aku berlindung kepada-Mu dari azab di neraka dan azab di kubur.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-077, evening wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذِهِ اللَّيْلَةِ وَخَيرَ مَا بَعْدَهَا، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذِهِ اللَّيْلَةِ وَشَرِّ مَا بَعْدَهَا، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the evening, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this night and what follows it. I seek refuge in You from the evil of this night and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** Kami telah memasuki waktu petang, dan pada petang ini kerajaan milik Allah. Segala puji bagi Allah. Tiada tuhan selain Allah semata, tiada sekutu bagi-Nya. Bagi-Nya kerajaan dan bagi-Nya segala puji, dan Dia Mahakuasa atas segala sesuatu. Ya Tuhanku, aku memohon kepada-Mu kebaikan yang ada pada malam ini dan kebaikan sesudahnya. Aku berlindung kepada-Mu dari keburukan yang ada pada malam ini dan keburukan sesudahnya. Ya Tuhanku, aku berlindung kepada-Mu dari kemalasan dan buruknya masa tua. Ya Tuhanku, aku berlindung kepada-Mu dari azab di neraka dan azab di kubur.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-078, morning wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ
- **English (OpenDua):** O Allah, by You we enter the morning, and by You we enter the evening. By You we live and by You we die, and to You is the resurrection.
- **Draft:** Ya Allah, dengan-Mu kami memasuki waktu pagi dan dengan-Mu kami memasuki waktu petang. Dengan-Mu kami hidup dan dengan-Mu kami mati, dan kepada-Mu kebangkitan.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-078, evening wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ
- **English (OpenDua):** O Allah, by You we enter the evening, and by You we enter the morning. By You we live and by You we die, and to You is our return.
- **Draft:** Ya Allah, dengan-Mu kami memasuki waktu petang dan dengan-Mu kami memasuki waktu pagi. Dengan-Mu kami hidup dan dengan-Mu kami mati, dan kepada-Mu tempat kembali.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-079

Hisn al-Muslim 79, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلاَّ أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لاَ يَغْفِرُ الذُّنوبَ إِلاَّ أَنْتَ
- **English (OpenDua):** O Allah, You are my Lord, none has the right to be worshipped except You, You created me and I am Your servant and I abide to Your covenant and promise as best I can, I take refuge in You from the evil of which I have committed. I acknowledge Your favour upon me and I acknowledge my sin, so forgive me, for verily none can forgive sin except You.
- **Draft:** Ya Allah, Engkau Tuhanku, tiada tuhan selain Engkau. Engkau telah menciptakanku dan aku adalah hamba-Mu. Aku menetapi perjanjian-Mu dan janji-Mu semampuku. Aku berlindung kepada-Mu dari keburukan apa yang telah kuperbuat. Aku mengakui di hadapan-Mu nikmat-Mu kepadaku, dan aku mengakui dosaku, maka ampunilah aku, karena tidak ada yang mengampuni dosa-dosa selain Engkau.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-084

Hisn al-Muslim 84, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ: فِي دِينِي وَدُنْيَايَ وَأَهْلِي، وَمَالِي، اللَّهُمَّ اسْتُرْ عَوْرَاتِي، وَآمِنْ رَوْعَاتِي، اللَّهُمَّ احْفَظْنِي مِنْ بَينِ يَدَيَّ، وَمِنْ خَلْفِي، وَعَنْ يَمِينِي، وَعَنْ شِمَالِي، وَمِنْ فَوْقِي، وَأَعُوذُ بِعَظَمَتِكَ أَنْ أُغْتَالَ مِنْ تَحْتِي
- **English (OpenDua):** O Allah, I ask You for pardon and well-being in this life and the next. O Allah, I ask You for pardon and well-being in my religious and worldly affairs, and my family and my wealth. O Allah, veil my weaknesses and set at ease my dismay. O Allah, preserve me from the front and from behind and on my right and on my left and from above, and I take refuge with You lest I be swallowed up by the earth.
- **Draft:** Ya Allah, aku memohon kepada-Mu ampunan dan keselamatan di dunia dan akhirat. Ya Allah, aku memohon kepada-Mu ampunan dan keselamatan dalam agamaku, duniaku, keluargaku, dan hartaku. Ya Allah, tutupilah aib-aibku dan tenteramkanlah rasa takutku. Ya Allah, jagalah aku dari depanku, dari belakangku, dari kananku, dari kiriku, dan dari atasku, dan aku berlindung dengan keagungan-Mu agar aku tidak disergap dari bawahku.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-085

Hisn al-Muslim 85, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ عَالِمَ الغَيْبِ وَالشَّهَادَةِ فَاطِرَ السَّمَوَاتِ وَالْأَرْضِ، رَبَّ كُلِّ شَيْءٍ وَمَلِيكَهُ، أَشْهَدُ أَنْ لاَ إِلَهَ إِلاَّ أَنْتَ، أَعُوذُ بِكَ مِنْ شَرِّ نَفْسِي، وَمِنْ شَرِّ الشَّيْطانِ وَشَرَكِهِ، وَأَنْ أَقْتَرِفَ عَلَى نَفْسِي سُوءاً، أَوْ أَجُرَّهُ إِلَى مُسْلِمٍ
- **English (OpenDua):** O Allah, Knower of the unseen and the seen, Creator of the heavens and the Earth, Lord and Sovereign of all things, I bear witness that none has the right to be worshipped except You. I take refuge in You from the evil of my soul and from the evil and shirk of the devil, and from committing wrong against my soul or bringing such upon another Muslim.
- **Draft:** Ya Allah, Yang Mengetahui yang gaib dan yang nyata, Pencipta langit dan bumi, Tuhan dan Penguasa segala sesuatu, aku bersaksi bahwa tiada tuhan selain Engkau. Aku berlindung kepada-Mu dari keburukan diriku, dari keburukan setan dan perangkapnya, serta dari berbuat keburukan terhadap diriku atau menimpakannya kepada seorang muslim.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-086

Hisn al-Muslim 86, read morning and evening, said 3 times.

- **Arabic:** بِسْمِ اللَّهِ الَّذِي لاَ يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلاَ فِي السّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ
- **English (OpenDua):** In the name of Allah with whose name nothing is harmed on earth nor in the heavens, and He is the All-Hearing, the All-Knowing.
- **Draft:** Dengan nama Allah, yang bersama nama-Nya tidak ada sesuatu pun di bumi maupun di langit yang dapat membahayakan, dan Dialah Yang Maha Mendengar lagi Maha Mengetahui.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-088

Hisn al-Muslim 88, read morning and evening, said once.

- **Arabic:** يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغيثُ أَصْلِحْ لِي شَأْنِيَ كُلَّهُ وَلاَ تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ
- **English (OpenDua):** O Ever Living, O Self-Subsisting and Supporter of all, by Your mercy I seek assistance, rectify for me all of my affairs and do not leave me to myself, even for the blink of an eye.
- **Draft:** Wahai Yang Mahahidup, wahai Yang Maha Berdiri Sendiri, dengan rahmat-Mu aku memohon pertolongan. Perbaikilah seluruh urusanku dan janganlah Engkau serahkan aku kepada diriku sendiri walau sekejap mata.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-090, morning wording only

Hisn al-Muslim 90, read morning only, said once.

- **Arabic:** أَصْبَحْنَا عَلَى فِطْرَةِ الْإِسْلاَمِ، وَعَلَى كَلِمَةِ الْإِخْلاَصِ، وَعَلَى دِينِ نَبِيِّنَا مُحَمَّدٍ صلى الله عليه وسلم، وَعَلَى مِلَّةِ أَبِينَا إِبْرَاهِيمَ، حَنِيفاً مُسْلِماً وَمَا كَانَ مِنَ الْمُشْرِكِينَ
- **English (OpenDua):** We have entered the morning upon the natural way of Islam, the declaration of sincere faith, the religion of our Prophet Muhammad (may Allah’s peace and blessings be upon him), and the faith of our forefather Ibraheem, who was upright, a Muslim, and not among those who associate partners with Allah.
- **Draft:** Kami telah memasuki waktu pagi di atas fitrah Islam, di atas kalimat ikhlas, di atas agama Nabi kami Muhammad ﷺ, dan di atas millah bapak kami Ibrahim, yang lurus lagi berserah diri, dan dia bukan termasuk orang-orang musyrik.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-091

Hisn al-Muslim 91, read morning and evening, said 100 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him.
- **Draft:** Mahasuci Allah dan segala puji bagi-Nya.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-092

Hisn al-Muslim 92, read morning and evening, said 10 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** Tiada tuhan selain Allah semata, tiada sekutu bagi-Nya, bagi-Nya kerajaan dan bagi-Nya segala puji, dan Dia Mahakuasa atas segala sesuatu.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-093

Hisn al-Muslim 93, read morning only, said 100 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ، وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** Tiada tuhan selain Allah semata, tiada sekutu bagi-Nya, bagi-Nya kerajaan dan bagi-Nya segala puji, dan Dia Mahakuasa atas segala sesuatu.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-094

Hisn al-Muslim 94, read morning only, said 3 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ: عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him by the number of His creation and His pleasure, and by the weight of His throne, and the ink of His words.
- **Draft:** Mahasuci Allah dan segala puji bagi-Nya, sebanyak bilangan makhluk-Nya, sesuai keridaan diri-Nya, seberat Arasy-Nya, dan sebanyak tinta kalimat-kalimat-Nya.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-095

Hisn al-Muslim 95, read morning only, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ عِلْماً نَافِعاً، وَرِزْقاً طَيِّباً، وَعَمَلاً مُتَقَبَّلاً
- **English (OpenDua):** O Allah, I ask You for knowledge which is beneficial and sustenance which is good, and deeds which are acceptable.
- **Draft:** Ya Allah, aku memohon kepada-Mu ilmu yang bermanfaat, rezeki yang baik, dan amal yang diterima.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-096

Hisn al-Muslim 96, read morning and evening, said 100 times a day.

- **Arabic:** أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ
- **English (OpenDua):** I seek Allah’s forgiveness and I turn to Him in repentance.
- **Draft:** Aku memohon ampun kepada Allah dan bertobat kepada-Nya.
- **Review:** [ ] correct as drafted · correction:

### id · hisn-097

Hisn al-Muslim 97, read evening only, said 3 times.

- **Arabic:** أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ
- **English (OpenDua):** I take refuge in Allah’s perfect words from the evil He has created.
- **Draft:** Aku berlindung dengan kalimat-kalimat Allah yang sempurna dari keburukan apa yang Dia ciptakan.
- **Review:** [ ] correct as drafted · correction:

## Malay (ms)

Bahasa Melayu · `shared/src/commonMain/composeResources/files/adhkar/text/ms.json` · `"reviewed": true` (shown in the app)

Drafted 3 December 2026 from the Arabic, with the shipped English (`en.json`) as a cross-check only, in Malaysian standard Malay (Dewan Bahasa dan Pustaka spelling), not Indonesian. Each draft below also carries a literal English back-translation, so that a reader without Malay can see what it says. A first reader’s corrections (the same day: hisn-079, hisn-086, hisn-097) are already in; that reading is not the review.

**Checked:** every du‘a in this section was checked twice, independently, against the Arabic and published translations, on 5 December 2026, and the app shows it from 1.9.0; no native speaker has read it yet.

Reviewer: ______________________ Date: ____________

Verdict: [ ] ships as drafted [ ] ships with the corrections below [ ] does not ship yet

**Choices to weigh**

- **Malaysian, not Indonesian.** bahawa, kerana, syaitan, ghaib, bertaubat, bapa, dakwat, sekelip mata, sedaya upaya, secara mengejut, keaiban, mudarat, kalimah; *daripada* after *berlindung* and for “from” in the abstract, *dari* only for place and direction (hisn-084 “dari hadapanku”). *Maha* is written apart and capitalised (Maha Suci, Maha Berkuasa, Maha Mendengar), as Malaysian print has it, never Indonesian’s joined Mahasuci, Mahakuasa.
- **DBP grammar, where Indonesian differs.** No *adalah* before a noun (hisn-079 “dan aku hamba-Mu”; DBP would allow only *ialah* there, which reads stiffly in a du‘a). A third-person passive takes *di-…-Nya* (hisn-097 “makhluk yang diciptakan-Nya”, not Indonesian’s “yang Dia ciptakan”); the first person keeps the bare form (hisn-079 “apa yang telah aku lakukan”). *Sama ada* pairs with *atau* (hisn-086); *baik … mahupun* is the other pair.
- رب is **Tuhan** (“Wahai Tuhanku”, Basmeih’s own form, as in 20:114); اللهم is **Ya Allah**; Allah is addressed as **Engkau / -Mu** and spoken of as **Dia / -Nya**, capitalised and hyphenated as DBP writes them (Basmeih writes “kepadaMu”); the speaker is **aku**, the group **kami**.
- لا إله إلا الله is **Tiada Tuhan melainkan Allah**, capital T, as Malaysian print and Basmeih write it (al-Hashr 22 “yang tidak ada Tuhan melainkan Dia”); the Indonesian file writes “tiada tuhan selain Allah”. وحده is **semata-mata** (many booklets write “Yang Maha Esa”). وهو على كل شيء قدير is the doa-book **dan Dia Maha Berkuasa atas segala sesuatu**; Basmeih’s Quran wording is “Maha Kuasa atas tiap-tiap sesuatu” (64:1). وله الحمد is **bagi-Nya segala pujian** (Basmeih 64:1), الحمد لله **Segala puji bagi Allah**. The Tasbeeh screen’s meaning (`dhikr_meaning_la_ilaha_illallah` in `values-ms`) has written it the same way since 5 December 2026; it read «Tiada tuhan melainkan Allah» before.
- شر is **kejahatan** throughout (Basmeih’s word in 113:4–5 and 114:4), kept apart from سوء, **keburukan** (hisn-077 سوء الكبر **keburukan usia tua**; hisn-085 سوءا). المساء is **petang**, as “zikir pagi dan petang” says it; الليلة is **malam**.
- إني before أسألك is **sesungguhnya aku** (hisn-084, hisn-095), as Malaysian doa books print it; the other languages leave it out.
- hisn-078 بك is the literal **dengan-Mu** (*dengan* is instrumental, “by You”); “dengan kuasa-Mu” would be a gloss. The fronted إليك is **kepada-Mu jualah**, Basmeih’s rendering of the same fronting in 2:285 (“kepadaMu jualah tempat kembali”); المصير is **tempat kembali** (2:285), النشور **kebangkitan** (“kami dibangkitkan” is the verbal alternative).
- hisn-079 وأنا على عهدك is **Aku berpegang pada perjanjian-Mu** (the literal “Aku tetap di atas perjanjian-Mu” is the alternative); ما استطعت **sedaya upayaku**; أبوء لك بنعمتك علي **Aku mengakui kepada-Mu nikmat-Mu ke atasku**; فاغفر لي **maka ampunkanlah aku**.
- hisn-084 العفو is **kemaafan**, as Basmeih keeps عفو (“maafkanlah”) apart from مغفرة (“ampunkanlah”) in 2:286; العافية **kesejahteraan**; many booklets write “keampunan dan kesejahteraan”. عوراتي is **keaibanku**, not “auratku”, which means the body’s private parts; روعاتي **ketakutanku**; أغتال **dibinasakan secara mengejut**.
- hisn-085 عالم الغيب والشهادة is Basmeih’s own **Yang Mengetahui perkara yang ghaib dan yang nyata** (al-Hashr 22); فاطر **Pencipta** (Basmeih has “yang menciptakan” in az-Zumar 46); مليكه **Penguasa**; شَرَكِهِ is **jeratnya** (his snare), following the Arabic on screen as every language does; أجره إلى مسلم **menimpakannya ke atas seorang Muslim**.
- hisn-086 مع اسمه is **yang dengan nama-Nya** (the Indonesian reviewer’s correction holds for Malay too); لا يضر **memberi mudarat**; في الأرض ولا في السماء **sama ada di bumi atau di langit**; the ending follows Basmeih’s 2:137 for the same Arabic (“dan Dia lah jua Yang Maha Mendengar, lagi Maha Mengetahui”) in today’s spelling and without his *jua*: **dan Dialah Yang Maha Mendengar lagi Maha Mengetahui**.
- hisn-088 الحي القيوم are the Asmaul Husna names **Yang Maha Hidup** and **Yang Maha Berdiri Sendiri**. The Ayat al-Kursi page shows Basmeih’s 2:255 for the same names (“Yang Tetap hidup, Yang Kekal selama-lamanya mentadbirkan (sekalian makhlukNya)”); that page is the Quran translation verbatim, and the du‘a’s shorter names read better without the parenthesis, so the two pages differ on purpose, as in Indonesian.
- hisn-090 على is **di atas**, as Basmeih writes it before a creed or a way (Al ʿImran 67 “di atas dasar Tauhid”, an-Nahl 123 “di atas jalan yang benar”), though DBP keeps *di atas* for place; كلمة الإخلاص is **kalimah ikhlas**; دين and ملة are both **agama** (Basmeih spells it “ugama”); حنيفا مسلما is **yang lurus lagi berserah diri**; the ending follows Basmeih’s Al ʿImran 67 (“dan ia pula bukanlah dari orang-orang musyrik”).
- hisn-094 رضا نفسه is **menurut keredaan diri-Nya** in DBP’s spelling; Malaysian religious print often writes “keredhaan”. مداد is **dakwat**, العرش **Arasy**.
- Punctuation: no comma before the last “dan” of a list, as DBP writes it; no apostrophe anywhere; ﷺ after the Prophet’s name.
- The four Quran items have no entry: the app shows its own Malay Quran translation for them, Basmeih (`ms.basmeih`), once the Quran database carries it and the Malay interface defaults to it.

### ms · hisn-077, morning wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذَا الْيَوْمِ وَخَيرَ مَا بَعْدَهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذَا الْيَوْمِ وَشَرِّ مَا بَعْدَهُ، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (en.json):** We have entered the morning, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this day and what follows it. I seek refuge in You from the evil of this day and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** Kami telah memasuki waktu pagi, dan pada pagi ini kerajaan milik Allah. Segala puji bagi Allah. Tiada Tuhan melainkan Allah semata-mata, tiada sekutu bagi-Nya. Bagi-Nya kerajaan dan bagi-Nya segala pujian, dan Dia Maha Berkuasa atas segala sesuatu. Wahai Tuhanku, aku memohon kepada-Mu kebaikan yang ada pada hari ini dan kebaikan selepasnya. Aku berlindung kepada-Mu daripada kejahatan yang ada pada hari ini dan kejahatan selepasnya. Wahai Tuhanku, aku berlindung kepada-Mu daripada kemalasan dan keburukan usia tua. Wahai Tuhanku, aku berlindung kepada-Mu daripada azab di dalam neraka dan azab di dalam kubur.
- **Back to English (literal):** We have entered the time of morning, and on this morning the dominion is Allah’s. All praise is for Allah. There is no god but Allah alone, He has no partner. His is the dominion and His is all praise, and He is All-Powerful over all things. O my Lord, I ask of You the good that is in this day and the good after it. I seek refuge in You from the evil that is in this day and the evil after it. O my Lord, I seek refuge in You from laziness and the badness of old age. O my Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-077, evening wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذِهِ اللَّيْلَةِ وَخَيرَ مَا بَعْدَهَا، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذِهِ اللَّيْلَةِ وَشَرِّ مَا بَعْدَهَا، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (en.json):** We have entered the evening, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this night and what follows it. I seek refuge in You from the evil of this night and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** Kami telah memasuki waktu petang, dan pada petang ini kerajaan milik Allah. Segala puji bagi Allah. Tiada Tuhan melainkan Allah semata-mata, tiada sekutu bagi-Nya. Bagi-Nya kerajaan dan bagi-Nya segala pujian, dan Dia Maha Berkuasa atas segala sesuatu. Wahai Tuhanku, aku memohon kepada-Mu kebaikan yang ada pada malam ini dan kebaikan selepasnya. Aku berlindung kepada-Mu daripada kejahatan yang ada pada malam ini dan kejahatan selepasnya. Wahai Tuhanku, aku berlindung kepada-Mu daripada kemalasan dan keburukan usia tua. Wahai Tuhanku, aku berlindung kepada-Mu daripada azab di dalam neraka dan azab di dalam kubur.
- **Back to English (literal):** The same, with “the time of evening”, “on this evening” and “this night” (هذه الليلة).
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-078, morning wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ
- **English (en.json):** O Allah, by You we enter the morning, and by You we enter the evening. By You we live and by You we die, and to You is the resurrection.
- **Draft:** Ya Allah, dengan-Mu kami memasuki waktu pagi dan dengan-Mu kami memasuki waktu petang. Dengan-Mu kami hidup dan dengan-Mu kami mati, dan kepada-Mu jualah kebangkitan.
- **Back to English (literal):** O Allah, by You we enter the time of morning and by You we enter the time of evening. By You we live and by You we die, and to You alone is the resurrection.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-078, evening wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ
- **English (en.json):** O Allah, by You we enter the evening, and by You we enter the morning. By You we live and by You we die, and to You is our return.
- **Draft:** Ya Allah, dengan-Mu kami memasuki waktu petang dan dengan-Mu kami memasuki waktu pagi. Dengan-Mu kami hidup dan dengan-Mu kami mati, dan kepada-Mu jualah tempat kembali.
- **Back to English (literal):** O Allah, by You we enter the time of evening and by You we enter the time of morning. By You we live and by You we die, and to You alone is the place of return.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-079

Hisn al-Muslim 79, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلاَّ أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لاَ يَغْفِرُ الذُّنوبَ إِلاَّ أَنْتَ
- **English (en.json):** O Allah, You are my Lord, none has the right to be worshipped except You, You created me and I am Your servant and I abide to Your covenant and promise as best I can, I take refuge in You from the evil of which I have committed. I acknowledge Your favour upon me and I acknowledge my sin, so forgive me, for verily none can forgive sin except You.
- **Draft:** Ya Allah, Engkaulah Tuhanku, tiada Tuhan melainkan Engkau. Engkau telah menciptakanku dan aku hamba-Mu. Aku berpegang pada perjanjian-Mu dan janji-Mu sedaya upayaku. Aku berlindung kepada-Mu daripada kejahatan apa yang telah aku lakukan. Aku mengakui kepada-Mu nikmat-Mu ke atasku, dan aku mengakui dosaku, maka ampunkanlah aku, kerana sesungguhnya tiada yang mengampunkan dosa-dosa melainkan Engkau.
- **Back to English (literal):** O Allah, You are my Lord, there is no god but You. You created me and I am Your servant. I hold to Your covenant and Your promise as far as I am able. I seek refuge in You from the evil of what I have done. I acknowledge to You Your favour upon me, and I acknowledge my sin, so forgive me, for truly none forgives sins but You.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-084

Hisn al-Muslim 84, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ: فِي دِينِي وَدُنْيَايَ وَأَهْلِي، وَمَالِي، اللَّهُمَّ اسْتُرْ عَوْرَاتِي، وَآمِنْ رَوْعَاتِي، اللَّهُمَّ احْفَظْنِي مِنْ بَينِ يَدَيَّ، وَمِنْ خَلْفِي، وَعَنْ يَمِينِي، وَعَنْ شِمَالِي، وَمِنْ فَوْقِي، وَأَعُوذُ بِعَظَمَتِكَ أَنْ أُغْتَالَ مِنْ تَحْتِي
- **English (en.json):** O Allah, I ask You for pardon and well-being in this life and the next. O Allah, I ask You for pardon and well-being in my religious and worldly affairs, and my family and my wealth. O Allah, veil my weaknesses and set at ease my dismay. O Allah, preserve me from the front and from behind and on my right and on my left and from above, and I take refuge with You lest I be swallowed up by the earth.
- **Draft:** Ya Allah, sesungguhnya aku memohon kepada-Mu kemaafan dan kesejahteraan di dunia dan di akhirat. Ya Allah, sesungguhnya aku memohon kepada-Mu kemaafan dan kesejahteraan dalam agamaku, duniaku, keluargaku dan hartaku. Ya Allah, tutupilah keaibanku dan tenteramkanlah ketakutanku. Ya Allah, peliharalah aku dari hadapanku, dari belakangku, dari kananku, dari kiriku dan dari atasku, dan aku berlindung dengan keagungan-Mu daripada dibinasakan secara mengejut dari bawahku.
- **Back to English (literal):** O Allah, truly I ask of You pardon and well-being in the world and in the Hereafter. O Allah, truly I ask of You pardon and well-being in my religion, my worldly life, my family and my wealth. O Allah, cover my faults and calm my fears. O Allah, guard me from before me, from behind me, from my right, from my left and from above me, and I seek refuge in Your greatness from being destroyed suddenly from beneath me.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-085

Hisn al-Muslim 85, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ عَالِمَ الغَيْبِ وَالشَّهَادَةِ فَاطِرَ السَّمَوَاتِ وَالْأَرْضِ، رَبَّ كُلِّ شَيْءٍ وَمَلِيكَهُ، أَشْهَدُ أَنْ لاَ إِلَهَ إِلاَّ أَنْتَ، أَعُوذُ بِكَ مِنْ شَرِّ نَفْسِي، وَمِنْ شَرِّ الشَّيْطانِ وَشَرَكِهِ، وَأَنْ أَقْتَرِفَ عَلَى نَفْسِي سُوءاً، أَوْ أَجُرَّهُ إِلَى مُسْلِمٍ
- **English (en.json):** O Allah, Knower of the unseen and the seen, Creator of the heavens and the Earth, Lord and Sovereign of all things, I bear witness that none has the right to be worshipped except You. I take refuge in You from the evil of my soul and from the evil and snares of the devil, and from committing wrong against my soul or bringing such upon another Muslim.
- **Draft:** Ya Allah, Yang Mengetahui perkara yang ghaib dan yang nyata, Pencipta langit dan bumi, Tuhan dan Penguasa segala sesuatu, aku bersaksi bahawa tiada Tuhan melainkan Engkau. Aku berlindung kepada-Mu daripada kejahatan diriku, daripada kejahatan syaitan dan jeratnya, dan daripada melakukan keburukan terhadap diriku atau menimpakannya ke atas seorang Muslim.
- **Back to English (literal):** O Allah, Knower of the unseen and the seen, Creator of the heavens and the earth, Lord and Sovereign of all things, I bear witness that there is no god but You. I seek refuge in You from the evil of myself, from the evil of Satan and his snare, and from doing evil against myself or bringing it upon a Muslim.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-086

Hisn al-Muslim 86, read morning and evening, said 3 times.

- **Arabic:** بِسْمِ اللَّهِ الَّذِي لاَ يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلاَ فِي السّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ
- **English (en.json):** In the name of Allah with whose name nothing is harmed on earth nor in the heavens, and He is the All-Hearing, the All-Knowing.
- **Draft:** Dengan nama Allah, yang dengan nama-Nya tiada sesuatu pun yang dapat memberi mudarat, sama ada di bumi atau di langit, dan Dialah Yang Maha Mendengar lagi Maha Mengetahui.
- **Back to English (literal):** In the name of Allah, with whose name nothing can cause harm, whether on earth or in the sky, and He is the All-Hearing, the All-Knowing.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-088

Hisn al-Muslim 88, read morning and evening, said once.

- **Arabic:** يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغيثُ أَصْلِحْ لِي شَأْنِيَ كُلَّهُ وَلاَ تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ
- **English (en.json):** O Ever Living, O Self-Subsisting and Supporter of all, by Your mercy I seek assistance, rectify for me all of my affairs and do not leave me to myself, even for the blink of an eye.
- **Draft:** Wahai Yang Maha Hidup, wahai Yang Maha Berdiri Sendiri, dengan rahmat-Mu aku memohon pertolongan. Perbaikilah segala urusanku dan janganlah Engkau serahkan aku kepada diriku sendiri walau sekelip mata.
- **Back to English (literal):** O Ever-Living, O Self-Subsisting (literally “Who stands by Himself”), by Your mercy I ask for help. Set right all my affairs and do not leave me to myself even for the blink of an eye.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-090, morning wording only

Hisn al-Muslim 90, read morning only, said once.

- **Arabic:** أَصْبَحْنَا عَلَى فِطْرَةِ الْإِسْلاَمِ، وَعَلَى كَلِمَةِ الْإِخْلاَصِ، وَعَلَى دِينِ نَبِيِّنَا مُحَمَّدٍ صلى الله عليه وسلم، وَعَلَى مِلَّةِ أَبِينَا إِبْرَاهِيمَ، حَنِيفاً مُسْلِماً وَمَا كَانَ مِنَ الْمُشْرِكِينَ
- **English (en.json):** We have entered the morning upon the natural way of Islam, the declaration of sincere faith, the religion of our Prophet Muhammad (may Allah’s peace and blessings be upon him), and the faith of our forefather Ibraheem, who was upright, a Muslim, and not among those who associate partners with Allah.
- **Draft:** Kami telah memasuki waktu pagi di atas fitrah Islam, di atas kalimah ikhlas, di atas agama Nabi kami Muhammad ﷺ dan di atas agama bapa kami Ibrahim, yang lurus lagi berserah diri, dan dia bukanlah daripada orang-orang musyrik.
- **Back to English (literal):** We have entered the time of morning upon the fitrah of Islam, upon the word of sincerity, upon the religion of our Prophet Muhammad ﷺ and upon the religion of our father Ibrahim, upright and submitting, and he was not among the polytheists.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-091

Hisn al-Muslim 91, read morning and evening, said 100 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ
- **English (en.json):** How perfect Allah is and I praise Him.
- **Draft:** Maha Suci Allah dan segala puji bagi-Nya.
- **Back to English (literal):** Allah is Most Pure, and all praise is His.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-092

Hisn al-Muslim 92, read morning and evening, said 10 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (en.json):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** Tiada Tuhan melainkan Allah semata-mata, tiada sekutu bagi-Nya, bagi-Nya kerajaan dan bagi-Nya segala pujian, dan Dia Maha Berkuasa atas segala sesuatu.
- **Back to English (literal):** There is no god but Allah alone, He has no partner, His is the dominion and His is all praise, and He is All-Powerful over all things.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-093

Hisn al-Muslim 93, read morning only, said 100 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ، وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (en.json):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** Tiada Tuhan melainkan Allah semata-mata, tiada sekutu bagi-Nya, bagi-Nya kerajaan dan bagi-Nya segala pujian, dan Dia Maha Berkuasa atas segala sesuatu.
- **Back to English (literal):** The same as hisn-092 (the Arabic differs by one comma).
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-094

Hisn al-Muslim 94, read morning only, said 3 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ: عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ
- **English (en.json):** How perfect Allah is and I praise Him by the number of His creation and His pleasure, and by the weight of His throne, and the ink of His words.
- **Draft:** Maha Suci Allah dan segala puji bagi-Nya, sebanyak bilangan makhluk-Nya, menurut keredaan diri-Nya, seberat Arasy-Nya dan sebanyak dakwat kalimah-kalimah-Nya.
- **Back to English (literal):** Allah is Most Pure, and all praise is His, as many as the number of His creatures, as befits the good pleasure of His Self, as heavy as His Throne and as much as the ink of His words.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-095

Hisn al-Muslim 95, read morning only, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ عِلْماً نَافِعاً، وَرِزْقاً طَيِّباً، وَعَمَلاً مُتَقَبَّلاً
- **English (en.json):** O Allah, I ask You for knowledge which is beneficial and sustenance which is good, and deeds which are acceptable.
- **Draft:** Ya Allah, sesungguhnya aku memohon kepada-Mu ilmu yang bermanfaat, rezeki yang baik dan amalan yang diterima.
- **Back to English (literal):** O Allah, truly I ask of You knowledge that is beneficial, provision that is good and deeds that are accepted.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-096

Hisn al-Muslim 96, read morning and evening, said 100 times a day.

- **Arabic:** أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ
- **English (en.json):** I seek Allah’s forgiveness and I turn to Him in repentance.
- **Draft:** Aku memohon ampun kepada Allah dan bertaubat kepada-Nya.
- **Back to English (literal):** I ask forgiveness of Allah and repent to Him.
- **Review:** [ ] correct as drafted · correction:

### ms · hisn-097

Hisn al-Muslim 97, read evening only, said 3 times.

- **Arabic:** أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ
- **English (en.json):** I take refuge in Allah’s perfect words from the evil He has created.
- **Draft:** Aku berlindung dengan kalimah-kalimah Allah yang sempurna daripada kejahatan makhluk yang diciptakan-Nya.
- **Back to English (literal):** I seek refuge by the perfect words of Allah from the evil of the creatures created by Him.
- **Review:** [ ] correct as drafted · correction:

---

## Persian (fa)

فارسی · `shared/src/commonMain/composeResources/files/adhkar/text/fa.json` · `"reviewed": true` (shown in the app)

Draft by Claude, 3 December 2026, from the Arabic, with the shipped English (`en.json`) as a cross-check only, by the rules above. One neutral Persian: the Iranian standard, in words an Afghan (Dari) reader also uses; a Dari reader should read it too. No licensed Persian text of these du‘a exists (OpenDua is English only; hisnmuslim.com has no Persian). HadeethEnc’s Persian (`fa`) pages cover Hisn 77, 78, 79, 86 and 94 and the Quls, its Dari (`prs`) pages the same without 77, and the Presidency of the Two Holy Mosques’ Risala site has a Persian Hisn al-Muslim: both are witnesses a reviewer may read beside the draft, not text to copy (no licence to ship). A second reader’s corrections (the same day) are already in (hisn-077 and hisn-088, under Choices to weigh); that reading is not the review.

The four Quran items (Ayat al-Kursi and the three Quls) have no entry: the app shows the reader’s Quran translation for them, under the Persian interface Khorramdel’s once `quran.db` carries it, verbatim (with its parenthetical additions, and its own spellings: ئ in خدائی, ه‌ی for the ezafe, آسمانها, and خدا/خداوند in al-Ikhlas and al-Falaq where these du‘a write الله). The isti‘adhah before Ayat al-Kursi is shown in Arabic only, as in every language.

**Checked:** every du‘a in this section was checked twice, independently, against the Arabic and published translations, on 5 December 2026, and the app shows it from 1.9.0; no native speaker has read it yet. hisn-077 (both wordings), hisn-091 and hisn-094 are shown in their corrected form; each entry says what changed and why.

Reviewer: ______________________ Date: ____________

Verdict: [ ] ships as drafted [ ] ships with the corrections below [ ] does not ship yet

**Choices to weigh**

- **اللهم is بارالها**, as HadeethEnc’s Persian and Dari pages write it; the name **الله** stays الله wherever the Arabic says it (به نام الله، جز الله، از آن الله، از الله آمرزش), never خدا. A decision for the owner and the reviewer: **ای الله** would keep the name in the vocative too, as every other language does (O Allah, Ya Allah, اے اللہ), but reads stiffly to many Iranian readers; **خدایا** is everyday Persian but translates the name.
- رب is **پروردگار**, vocative **پروردگارا!**, as Khorramdel writes رَبِّ (al-Muʾminun 97, al-Qasas 16); Allah is addressed as **تو**, as Persian du‘a always does. Persian verbs have no gender, so a woman reads the same words.
- **Where a du‘a shares words with the Quran, the draft follows the app’s Persian Quran (Khorramdel)**: «بازگشت به سوی توست» for وَإِلَيْكَ الْمَصِيرُ (al-Baqarah 285); «رستاخیز» for النُّشُورُ (al-Furqan 3); «آیین پدرمان ابراهیم» (al-Hajj 78); «حق‌گرا» and «از زمرهٔ مشرکان نبود» (Al ʿImran 67, al-Anʿam 161, an-Nahl 123); «آفریدگار آسمان‌ها و زمین» (Yusuf 101); «هیچ‌چیز نه در زمین و نه در آسمان» (Al ʿImran 5); «شنوای دانا» (al-Aʿraf 200); «پاک و منزه است» for سبحان (as-Saffat 180); «بر هر چیزی توانا» (Al ʿImran 26); «از شر هر آنچه … آفریده است» for مِنْ شَرِّ مَا خَلَقَ (al-Falaq 2, the same three words, so the evening set says them alike on the du‘a page and on the al-Falaq page); «چشم بر هم زدن» (an-Naml 40); «زنده … پایدار … نگهدار» for الحي القيوم (al-Baqarah 255), where Khorramdel’s predicate نگهدار becomes the noun **نگهدارنده** in the vocative, because «و نگهدار!» at the end of a call can be read as the imperative “and keep!”.
- **ملة is آیین, not ملت**: in today’s Persian ملت means “nation”. دين is دین, فطرة is فطرت, كلمة الإخلاص is کلمهٔ اخلاص.
- **hisn-077 and 090 say به صبح رسیدیم / به شامگاه رسیدیم; hisn-078 says صبح کردیم / شام کردیم**, because «به تو به صبح رسیدیم» doubles به. Evening in hisn-077 is **شامگاه** (Khorramdel’s word for the evening, ar-Rum 17): «به شام رسیدیم» can also read “we reached Syria”.
- **hisn-078 بِكَ is به تو**, “by You”. **با تو** reads first as “together with You”, the reading the Urdu review took out of its draft; **تنها به تو** would carry the Arabic’s fronting, as Urdu’s ہی does; **به یاری تو** or **به خواست تو** would be glosses, which the rules leave out.
- **hisn-077 سوء الكبر is بدی پیری**, “the evil of old age”: سوء is بدی, as Khorramdel has it (بدیها, Yusuf 53), and the words cover the frailty and dotage the commentators name. The first draft had **بدحالی پیری**, “the ill state of old age”; the second reader changed it, because in today’s Persian بدحال means “unwell, taken ill”, narrower than سوء. الكسل is **تنبلی**; النار is **دوزخ**; القبر is **قبر** (عذاب قبر is the established term).
- **hisn-084**: من تحتي is **از زیر پایم** and من فوقي **از بالای سرم**, the Persian idioms for beneath and above a person, as پشت سر is for behind (Khorramdel’s «از بالای سرتان و یا از زیر پاهایتان», al-Anʿam 65). أُغْتَالَ is **به ناگاه هلاک شوم**: اغتیال and ترور mean assassination in Persian today. The draft keeps the Arabic’s being destroyed unawares, not OpenDua’s “swallowed up by the earth”.
- **hisn-085**: شَرَكِهِ is **دام**, “snare”, by the 11 October decision that the Arabic stays وَشَرَكِهِ; نفسي is **نفس خویش**, which cannot be read نَفَس (breath).
- **hisn-090**: the relative clause sits beside ابراهیم and its verbs are singular (**بود، نبود**), so it cannot attach to “we”; the main verb comes last, as Persian puts it. No honorific is added after ابراهیم, as the Arabic has none.
- **hisn-091 and 094** open with **پاک و منزه است الله و او را می‌ستایم**. Whoever writes `dhikr_meaning_subhanallahi_wa_bihamdihi` in `values-fa` should use the same words, and الحمد لله «ستایش از آن الله است», لا إله إلا الله «هیچ معبودی جز الله نیست», أستغفر الله «از الله آمرزش می‌خواهم» for the other meanings (hisn-077, 092, 093, 096), so the same dhikr reads the same in both places. (Since 5 December 2026 they open with these words, in place of «پاک و منزه است الله، و ستایش از آن اوست». `dhikr_meaning_subhanallahi_wa_bihamdihi` in `values-fa` still reads «خداوند پاک و منزه است و ستایش از آن اوست», which matches neither wording and says خداوند where the du‘a keep الله: still open.)
- **Orthography**: Persian ی and ک throughout, no Arabic ي ك ى ة; ZWNJ in می‌، ‌ها، ‌ام، ‌ای and in حق‌گرا، هیچ‌چیز; the ezafe after a silent ه is **هٔ** (U+0647 U+0654), as CLDR’s Persian data writes it, where Khorramdel writes ه‌ی: `values-fa` should pick the same one. Modern spellings (آیین، آسمان‌ها، توست) where Khorramdel writes آئین، آسمانها، تو است. No short vowels except the shadda of **مرکّب** (ink), which would otherwise read مَرکَب (a mount). ﷺ after محمد, never the Shia-associated (ص). Persian comma ، and full stop.

### fa · hisn-077, morning wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذَا الْيَوْمِ وَخَيرَ مَا بَعْدَهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذَا الْيَوْمِ وَشَرِّ مَا بَعْدَهُ، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (`en.json`):** We have entered the morning, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this day and what follows it. I seek refuge in You from the evil of this day and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft (corrected 5 December 2026):** به صبح رسیدیم و فرمانروایی نیز به صبح رسید و از آن الله است. ستایش از آن الله است. هیچ معبودی جز الله نیست، یکتاست و شریکی ندارد. فرمانروایی از آن اوست و ستایش از آن اوست، و او بر هر چیزی تواناست. پروردگارا! از تو خیر آنچه را که در این روز است و خیر آنچه را که پس از آن است می‌خواهم. از شر آنچه در این روز است و شر آنچه پس از آن است به تو پناه می‌برم. پروردگارا! از تنبلی و بدی پیری به تو پناه می‌برم. پروردگارا! از عذاب دوزخ و عذاب قبر به تو پناه می‌برم.
- **Literal English of the draft:** We have reached the morning, and dominion too has reached the morning, and it belongs to Allah. Praise belongs to Allah. There is no one worshipped but Allah; He is One and has no partner. Dominion is His and praise is His, and He has power over every thing. O Lord! I ask You for the good of what is in this day and the good of what is after it. I take refuge in You from the evil of what is in this day and the evil of what is after it. O Lord! I take refuge in You from laziness and the evil of old age. O Lord! I take refuge in You from the punishment of Hell and the punishment of the grave.
- **Why it changed:** the first draft said «فرمانروایی الله نیز به صبح رسید» (“Allah’s dominion too has reached the morning”), which takes Allah’s ownership of the dominion as given where the Arabic, وَأَصْبَحَ الْمُلْكُ لِلَّهِ, says it; it now says «فرمانروایی نیز به صبح رسید و از آن الله است», as the commentators read it. Its «را» stood after the verb («پس از آن است را از تو می‌خواهم»); it now stands before each relative clause («از تو خیر آنچه را که در این روز است …»), as written Persian puts it. The evening wording changed the same way. Both corrected wordings passed both checks again.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-077, evening wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذِهِ اللَّيْلَةِ وَخَيرَ مَا بَعْدَهَا، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذِهِ اللَّيْلَةِ وَشَرِّ مَا بَعْدَهَا، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (`en.json`):** We have entered the evening, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this night and what follows it. I seek refuge in You from the evil of this night and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft (corrected 5 December 2026):** به شامگاه رسیدیم و فرمانروایی نیز به شامگاه رسید و از آن الله است. ستایش از آن الله است. هیچ معبودی جز الله نیست، یکتاست و شریکی ندارد. فرمانروایی از آن اوست و ستایش از آن اوست، و او بر هر چیزی تواناست. پروردگارا! از تو خیر آنچه را که در این شب است و خیر آنچه را که پس از آن است می‌خواهم. از شر آنچه در این شب است و شر آنچه پس از آن است به تو پناه می‌برم. پروردگارا! از تنبلی و بدی پیری به تو پناه می‌برم. پروردگارا! از عذاب دوزخ و عذاب قبر به تو پناه می‌برم.
- **Literal English of the draft:** We have reached the evening, and dominion too has reached the evening, and it belongs to Allah. Praise belongs to Allah. There is no one worshipped but Allah; He is One and has no partner. Dominion is His and praise is His, and He has power over every thing. O Lord! I ask You for the good of what is in this night and the good of what is after it. I take refuge in You from the evil of what is in this night and the evil of what is after it. O Lord! I take refuge in You from laziness and the evil of old age. O Lord! I take refuge in You from the punishment of Hell and the punishment of the grave.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-078, morning wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ
- **English (`en.json`):** O Allah, by You we enter the morning, and by You we enter the evening. By You we live and by You we die, and to You is the resurrection.
- **Draft:** بارالها! به تو صبح کردیم و به تو شام کردیم. به تو زنده‌ایم و به تو می‌میریم، و رستاخیز به سوی توست.
- **Literal English of the draft:** O God! By You we entered the morning and by You we entered the evening. By You we are alive and by You we die, and the resurrection is towards You.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-078, evening wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ
- **English (`en.json`):** O Allah, by You we enter the evening, and by You we enter the morning. By You we live and by You we die, and to You is our return.
- **Draft:** بارالها! به تو شام کردیم و به تو صبح کردیم. به تو زنده‌ایم و به تو می‌میریم، و بازگشت به سوی توست.
- **Literal English of the draft:** O God! By You we entered the evening and by You we entered the morning. By You we are alive and by You we die, and the return is towards You.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-079

Hisn al-Muslim 79, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلاَّ أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لاَ يَغْفِرُ الذُّنوبَ إِلاَّ أَنْتَ
- **English (`en.json`):** O Allah, You are my Lord, none has the right to be worshipped except You, You created me and I am Your servant and I abide to Your covenant and promise as best I can, I take refuge in You from the evil of which I have committed. I acknowledge Your favour upon me and I acknowledge my sin, so forgive me, for verily none can forgive sin except You.
- **Draft:** بارالها! تو پروردگار منی، هیچ معبودی جز تو نیست. مرا آفریدی و من بندهٔ توام. تا آنجا که در توان دارم، بر عهد و وعدهٔ تو استوارم. از شر آنچه کرده‌ام به تو پناه می‌برم. نزد تو به نعمتی که به من ارزانی داشته‌ای اعتراف می‌کنم و به گناهم اعتراف می‌کنم، پس مرا بیامرز، زیرا کسی جز تو گناهان را نمی‌آمرزد.
- **Literal English of the draft:** O God! You are my Lord; there is no one worshipped but You. You created me and I am Your servant. As far as is in my power, I stand firm on Your covenant and Your promise. I take refuge in You from the evil of what I have done. Before You I confess the blessing You have bestowed on me, and I confess my sin, so forgive me, for no one but You forgives sins.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-084

Hisn al-Muslim 84, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ: فِي دِينِي وَدُنْيَايَ وَأَهْلِي، وَمَالِي، اللَّهُمَّ اسْتُرْ عَوْرَاتِي، وَآمِنْ رَوْعَاتِي، اللَّهُمَّ احْفَظْنِي مِنْ بَينِ يَدَيَّ، وَمِنْ خَلْفِي، وَعَنْ يَمِينِي، وَعَنْ شِمَالِي، وَمِنْ فَوْقِي، وَأَعُوذُ بِعَظَمَتِكَ أَنْ أُغْتَالَ مِنْ تَحْتِي
- **English (`en.json`):** O Allah, I ask You for pardon and well-being in this life and the next. O Allah, I ask You for pardon and well-being in my religious and worldly affairs, and my family and my wealth. O Allah, veil my weaknesses and set at ease my dismay. O Allah, preserve me from the front and from behind and on my right and on my left and from above, and I take refuge with You lest I be swallowed up by the earth.
- **Draft:** بارالها! عفو و عافیت در دنیا و آخرت را از تو می‌خواهم. بارالها! عفو و عافیت در دینم، دنیایم، خانواده‌ام و مالم را از تو می‌خواهم. بارالها! عیب‌هایم را بپوشان و مرا از ترس‌هایم ایمن گردان. بارالها! مرا از پیش رویم، از پشت سرم، از طرف راستم، از طرف چپم و از بالای سرم حفظ کن، و به عظمت تو پناه می‌برم از اینکه از زیر پایم به ناگاه هلاک شوم.
- **Literal English of the draft:** O God! I ask You for pardon and well-being in this world and the Hereafter. O God! I ask You for pardon and well-being in my religion, my worldly life, my family and my wealth. O God! Cover my faults and make me safe from my fears. O God! Guard me from in front of me, from behind me, from my right side, from my left side and from above my head, and I take refuge in Your greatness from being suddenly destroyed from beneath my feet.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-085

Hisn al-Muslim 85, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ عَالِمَ الغَيْبِ وَالشَّهَادَةِ فَاطِرَ السَّمَوَاتِ وَالْأَرْضِ، رَبَّ كُلِّ شَيْءٍ وَمَلِيكَهُ، أَشْهَدُ أَنْ لاَ إِلَهَ إِلاَّ أَنْتَ، أَعُوذُ بِكَ مِنْ شَرِّ نَفْسِي، وَمِنْ شَرِّ الشَّيْطانِ وَشَرَكِهِ، وَأَنْ أَقْتَرِفَ عَلَى نَفْسِي سُوءاً، أَوْ أَجُرَّهُ إِلَى مُسْلِمٍ
- **English (`en.json`):** O Allah, Knower of the unseen and the seen, Creator of the heavens and the Earth, Lord and Sovereign of all things, I bear witness that none has the right to be worshipped except You. I take refuge in You from the evil of my soul and from the evil and snares of the devil, and from committing wrong against my soul or bringing such upon another Muslim.
- **Draft:** بارالها! ای دانای نهان و آشکار، ای آفریدگار آسمان‌ها و زمین، ای پروردگار هر چیز و فرمانروای آن! گواهی می‌دهم که هیچ معبودی جز تو نیست. از شر نفس خویش، و از شر شیطان و دامش، و از اینکه به زیان خود مرتکب بدی‌ای شوم یا آن را به سوی مسلمانی بکشانم، به تو پناه می‌برم.
- **Literal English of the draft:** O God! O Knower of the hidden and the manifest, O Creator of the heavens and the earth, O Lord of every thing and its Sovereign! I bear witness that there is no one worshipped but You. From the evil of my own self, and from the evil of Satan and his snare, and from committing an evil to my own harm or drawing it towards a Muslim, I take refuge in You.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-086

Hisn al-Muslim 86, read morning and evening, said 3 times.

- **Arabic:** بِسْمِ اللَّهِ الَّذِي لاَ يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلاَ فِي السّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ
- **English (`en.json`):** In the name of Allah with whose name nothing is harmed on earth nor in the heavens, and He is the All-Hearing, the All-Knowing.
- **Draft:** به نام الله که با نام او هیچ‌چیز نه در زمین و نه در آسمان زیان نمی‌رساند، و او شنوای داناست.
- **Literal English of the draft:** In the name of Allah, with whose name nothing, neither in the earth nor in the sky, does harm, and He is the All-Hearing, the All-Knowing.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-088

Hisn al-Muslim 88, read morning and evening, said once.

- **Arabic:** يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغيثُ أَصْلِحْ لِي شَأْنِيَ كُلَّهُ وَلاَ تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ
- **English (`en.json`):** O Ever Living, O Self-Subsisting and Supporter of all, by Your mercy I seek assistance, rectify for me all of my affairs and do not leave me to myself, even for the blink of an eye.
- **Draft:** ای زنده، ای پایدار و نگهدارنده! به رحمت تو یاری می‌طلبم. همهٔ کارهایم را برایم سامان بده و مرا به اندازهٔ چشم بر هم زدنی به خودم وامگذار.
- **Literal English of the draft:** O Living One, O Enduring and Sustaining One! By Your mercy I seek help. Set all my affairs right for me, and do not leave me to myself for the length of a blink of an eye.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-090, morning wording only

Hisn al-Muslim 90, read morning only, said once.

- **Arabic:** أَصْبَحْنَا عَلَى فِطْرَةِ الْإِسْلاَمِ، وَعَلَى كَلِمَةِ الْإِخْلاَصِ، وَعَلَى دِينِ نَبِيِّنَا مُحَمَّدٍ صلى الله عليه وسلم، وَعَلَى مِلَّةِ أَبِينَا إِبْرَاهِيمَ، حَنِيفاً مُسْلِماً وَمَا كَانَ مِنَ الْمُشْرِكِينَ
- **English (`en.json`):** We have entered the morning upon the natural way of Islam, the declaration of sincere faith, the religion of our Prophet Muhammad (may Allah’s peace and blessings be upon him), and the faith of our forefather Ibraheem, who was upright, a Muslim, and not among those who associate partners with Allah.
- **Draft:** بر فطرت اسلام و بر کلمهٔ اخلاص و بر دین پیامبرمان محمد ﷺ و بر آیین پدرمان ابراهیم، که حق‌گرا و مسلمان بود و از زمرهٔ مشرکان نبود، به صبح رسیدیم.
- **Literal English of the draft:** Upon the natural disposition of Islam, and upon the word of sincerity, and upon the religion of our Prophet Muhammad ﷺ, and upon the way of our father Ibrahim, who was inclined to the truth and a Muslim and was not of the ranks of the polytheists, we have reached the morning.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-091

Hisn al-Muslim 91, read morning and evening, said 100 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ
- **English (`en.json`):** How perfect Allah is and I praise Him.
- **Draft (corrected 5 December 2026):** پاک و منزه است الله و او را می‌ستایم.
- **Literal English of the draft:** Pure and transcendent is Allah, and I praise Him.
- **Why it changed:** it passed both checks as first drafted («پاک و منزه است الله، و ستایش از آن اوست.»), and takes hisn-094’s corrected opening so that the same dhikr reads the same in both items; the new text passed both checks again.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-092

Hisn al-Muslim 92, read morning and evening, said 10 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (`en.json`):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** هیچ معبودی جز الله نیست، یکتاست و شریکی ندارد، فرمانروایی از آن اوست و ستایش از آن اوست، و او بر هر چیزی تواناست.
- **Literal English of the draft:** There is no one worshipped but Allah; He is One and has no partner; dominion is His and praise is His, and He has power over every thing.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-093

Hisn al-Muslim 93, read morning only, said 100 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ، وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (`en.json`):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** هیچ معبودی جز الله نیست، یکتاست و شریکی ندارد، فرمانروایی از آن اوست و ستایش از آن اوست، و او بر هر چیزی تواناست.
- **Literal English of the draft:** There is no one worshipped but Allah; He is One and has no partner; dominion is His and praise is His, and He has power over every thing.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-094

Hisn al-Muslim 94, read morning only, said 3 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ: عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ
- **English (`en.json`):** How perfect Allah is and I praise Him by the number of His creation and His pleasure, and by the weight of His throne, and the ink of His words.
- **Draft (corrected 5 December 2026):** پاک و منزه است الله و او را می‌ستایم، به شمار آفریدگانش، به اندازهٔ خشنودی خودش، به وزن عرشش و به اندازهٔ مرکّب کلماتش.
- **Literal English of the draft:** Pure and transcendent is Allah, and I praise Him, to the number of His creatures, to the measure of His own pleasure, to the weight of His Throne and to the measure of the ink of His words.
- **Why it changed:** the first draft opened «پاک و منزه است الله، و ستایش از آن اوست» (“and praise is His”), which hangs the four measures on Allah’s purity and praise; in the Arabic they measure the speaker’s glorifying and praising (Muslim 2726). It now opens «پاک و منزه است الله و او را می‌ستایم» (“and I praise Him”), as the published Persian of that hadith has it, and passed both checks again.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-095

Hisn al-Muslim 95, read morning only, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ عِلْماً نَافِعاً، وَرِزْقاً طَيِّباً، وَعَمَلاً مُتَقَبَّلاً
- **English (`en.json`):** O Allah, I ask You for knowledge which is beneficial and sustenance which is good, and deeds which are acceptable.
- **Draft:** بارالها! از تو علم سودمند، روزی پاکیزه و عمل پذیرفته می‌خواهم.
- **Literal English of the draft:** O God! I ask You for beneficial knowledge, pure sustenance and accepted deeds.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-096

Hisn al-Muslim 96, read morning and evening, said 100 times a day.

- **Arabic:** أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ
- **English (`en.json`):** I seek Allah’s forgiveness and I turn to Him in repentance.
- **Draft:** از الله آمرزش می‌خواهم و به درگاه او توبه می‌کنم.
- **Literal English of the draft:** I ask Allah for forgiveness and I repent at His door.
- **Review:** [ ] correct as drafted · correction:

### fa · hisn-097

Hisn al-Muslim 97, read evening only, said 3 times.

- **Arabic:** أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ
- **English (`en.json`):** I take refuge in Allah’s perfect words from the evil He has created.
- **Draft:** به کلمات کامل الله پناه می‌برم از شر هر آنچه آفریده است.
- **Literal English of the draft:** I take refuge in Allah’s perfect words from the evil of whatever He has created.
- **Review:** [ ] correct as drafted · correction:

---

## Turkish (tr)

Türkçe · `shared/src/commonMain/composeResources/files/adhkar/text/tr.json` · `"reviewed": true` (shown in the app)

Reviewer: ______________________ Date: ____________

Verdict: [ ] ships as drafted [ ] ships with the corrections below [ ] does not ship yet

**Choices to weigh**

- رب is **Rab** (“Rabbim!”); Allah is addressed as **Sen** with capitals, **O’nun / O’na** with the apostrophe as Diyanet writes them; vocatives end in “!” as Turkish du‘a books print them.
- hisn-077 الحمد لله is **Hamd yalnızca Allah’a mahsustur**, the Tasbeeh screen’s wording; hisn-079 فاغفر لي is **öyleyse beni bağışla**; hisn-085 أجره is **sürüklemekten**.
- hisn-090: **Muhammed’in ﷺ dini** (the suffix on the name, the sign after it) and **babamız İbrahim’in milleti** (the classical term); “yolu” would be the modern word for millet. النار is **cehennem**.
- السميع العليم is “her şeyi işitendir, her şeyi bilendir” (Diyanet often has “hakkıyla işiten, hakkıyla bilen”). hisn-086 is two sentences: Turkish puts the relative clause before “Allah’ın ismiyle”.

### tr · hisn-077, morning wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذَا الْيَوْمِ وَخَيرَ مَا بَعْدَهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذَا الْيَوْمِ وَشَرِّ مَا بَعْدَهُ، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the morning, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this day and what follows it. I seek refuge in You from the evil of this day and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** Sabaha erdik, mülk de Allah’a ait olarak sabaha erdi. Hamd yalnızca Allah’a mahsustur. Allah’tan başka ilah yoktur, O tektir, ortağı yoktur. Mülk O’nundur, hamd O’na mahsustur ve O her şeye kadirdir. Rabbim! Bu günde olanın hayrını ve ondan sonra gelenin hayrını Senden isterim. Bu günde olanın şerrinden ve ondan sonra gelenin şerrinden Sana sığınırım. Rabbim! Tembellikten ve yaşlılığın kötülüğünden Sana sığınırım. Rabbim! Cehennemdeki azaptan ve kabirdeki azaptan Sana sığınırım.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-077, evening wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذِهِ اللَّيْلَةِ وَخَيرَ مَا بَعْدَهَا، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذِهِ اللَّيْلَةِ وَشَرِّ مَا بَعْدَهَا، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the evening, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this night and what follows it. I seek refuge in You from the evil of this night and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** Akşama erdik, mülk de Allah’a ait olarak akşama erdi. Hamd yalnızca Allah’a mahsustur. Allah’tan başka ilah yoktur, O tektir, ortağı yoktur. Mülk O’nundur, hamd O’na mahsustur ve O her şeye kadirdir. Rabbim! Bu gecede olanın hayrını ve ondan sonra gelenin hayrını Senden isterim. Bu gecede olanın şerrinden ve ondan sonra gelenin şerrinden Sana sığınırım. Rabbim! Tembellikten ve yaşlılığın kötülüğünden Sana sığınırım. Rabbim! Cehennemdeki azaptan ve kabirdeki azaptan Sana sığınırım.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-078, morning wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ
- **English (OpenDua):** O Allah, by You we enter the morning, and by You we enter the evening. By You we live and by You we die, and to You is the resurrection.
- **Draft:** Allah’ım! Seninle sabaha erdik ve Seninle akşama erdik. Seninle yaşar, Seninle ölürüz ve diriliş Sanadır.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-078, evening wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ
- **English (OpenDua):** O Allah, by You we enter the evening, and by You we enter the morning. By You we live and by You we die, and to You is our return.
- **Draft:** Allah’ım! Seninle akşama erdik ve Seninle sabaha erdik. Seninle yaşar, Seninle ölürüz ve dönüş Sanadır.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-079

Hisn al-Muslim 79, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلاَّ أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لاَ يَغْفِرُ الذُّنوبَ إِلاَّ أَنْتَ
- **English (OpenDua):** O Allah, You are my Lord, none has the right to be worshipped except You, You created me and I am Your servant and I abide to Your covenant and promise as best I can, I take refuge in You from the evil of which I have committed. I acknowledge Your favour upon me and I acknowledge my sin, so forgive me, for verily none can forgive sin except You.
- **Draft:** Allah’ım! Sen benim Rabbimsin, Senden başka ilah yoktur. Beni yarattın, ben de Senin kulunum. Gücüm yettiğince Senin ahdin ve vaadin üzereyim. Yaptıklarımın şerrinden Sana sığınırım. Bana verdiğin nimeti Sana itiraf ederim, günahımı da itiraf ederim, öyleyse beni bağışla, çünkü günahları ancak Sen bağışlarsın.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-084

Hisn al-Muslim 84, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ: فِي دِينِي وَدُنْيَايَ وَأَهْلِي، وَمَالِي، اللَّهُمَّ اسْتُرْ عَوْرَاتِي، وَآمِنْ رَوْعَاتِي، اللَّهُمَّ احْفَظْنِي مِنْ بَينِ يَدَيَّ، وَمِنْ خَلْفِي، وَعَنْ يَمِينِي، وَعَنْ شِمَالِي، وَمِنْ فَوْقِي، وَأَعُوذُ بِعَظَمَتِكَ أَنْ أُغْتَالَ مِنْ تَحْتِي
- **English (OpenDua):** O Allah, I ask You for pardon and well-being in this life and the next. O Allah, I ask You for pardon and well-being in my religious and worldly affairs, and my family and my wealth. O Allah, veil my weaknesses and set at ease my dismay. O Allah, preserve me from the front and from behind and on my right and on my left and from above, and I take refuge with You lest I be swallowed up by the earth.
- **Draft:** Allah’ım! Dünyada ve ahirette Senden af ve afiyet isterim. Allah’ım! Dinimde, dünyamda, ailemde ve malımda Senden af ve afiyet isterim. Allah’ım! Ayıplarımı ört, korkularımdan beni emin kıl. Allah’ım! Beni önümden, arkamdan, sağımdan, solumdan ve üstümden koru, altımdan ansızın helak edilmekten de azametine sığınırım.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-085

Hisn al-Muslim 85, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ عَالِمَ الغَيْبِ وَالشَّهَادَةِ فَاطِرَ السَّمَوَاتِ وَالْأَرْضِ، رَبَّ كُلِّ شَيْءٍ وَمَلِيكَهُ، أَشْهَدُ أَنْ لاَ إِلَهَ إِلاَّ أَنْتَ، أَعُوذُ بِكَ مِنْ شَرِّ نَفْسِي، وَمِنْ شَرِّ الشَّيْطانِ وَشَرَكِهِ، وَأَنْ أَقْتَرِفَ عَلَى نَفْسِي سُوءاً، أَوْ أَجُرَّهُ إِلَى مُسْلِمٍ
- **English (OpenDua):** O Allah, Knower of the unseen and the seen, Creator of the heavens and the Earth, Lord and Sovereign of all things, I bear witness that none has the right to be worshipped except You. I take refuge in You from the evil of my soul and from the evil and shirk of the devil, and from committing wrong against my soul or bringing such upon another Muslim.
- **Draft:** Ey görülmeyeni ve görüleni bilen, gökleri ve yeri yaratan, her şeyin Rabbi ve Maliki olan Allah’ım! Senden başka ilah olmadığına şahitlik ederim. Nefsimin şerrinden, şeytanın şerrinden ve tuzağından, kendime bir kötülük yapmaktan ya da onu bir Müslümana sürüklemekten Sana sığınırım.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-086

Hisn al-Muslim 86, read morning and evening, said 3 times.

- **Arabic:** بِسْمِ اللَّهِ الَّذِي لاَ يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلاَ فِي السّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ
- **English (OpenDua):** In the name of Allah with whose name nothing is harmed on earth nor in the heavens, and He is the All-Hearing, the All-Knowing.
- **Draft:** İsmiyle birlikte yerde ve gökte hiçbir şeyin zarar veremediği Allah’ın ismiyle. O, her şeyi işitendir, her şeyi bilendir.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-088

Hisn al-Muslim 88, read morning and evening, said once.

- **Arabic:** يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغيثُ أَصْلِحْ لِي شَأْنِيَ كُلَّهُ وَلاَ تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ
- **English (OpenDua):** O Ever Living, O Self-Subsisting and Supporter of all, by Your mercy I seek assistance, rectify for me all of my affairs and do not leave me to myself, even for the blink of an eye.
- **Draft:** Ey daima diri olan, ey her şeyi ayakta tutan! Rahmetinle yardım dilerim. Bütün işlerimi düzelt ve beni göz açıp kapayıncaya kadar bile nefsime bırakma.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-090, morning wording only

Hisn al-Muslim 90, read morning only, said once.

- **Arabic:** أَصْبَحْنَا عَلَى فِطْرَةِ الْإِسْلاَمِ، وَعَلَى كَلِمَةِ الْإِخْلاَصِ، وَعَلَى دِينِ نَبِيِّنَا مُحَمَّدٍ صلى الله عليه وسلم، وَعَلَى مِلَّةِ أَبِينَا إِبْرَاهِيمَ، حَنِيفاً مُسْلِماً وَمَا كَانَ مِنَ الْمُشْرِكِينَ
- **English (OpenDua):** We have entered the morning upon the natural way of Islam, the declaration of sincere faith, the religion of our Prophet Muhammad (may Allah’s peace and blessings be upon him), and the faith of our forefather Ibraheem, who was upright, a Muslim, and not among those who associate partners with Allah.
- **Draft:** İslam fıtratı, ihlas kelimesi, Peygamberimiz Muhammed’in ﷺ dini ve hanif bir Müslüman olan, müşriklerden olmayan babamız İbrahim’in milleti üzere sabaha erdik.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-091

Hisn al-Muslim 91, read morning and evening, said 100 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him.
- **Draft:** Allah’ı hamd ile tenzih ederim.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-092

Hisn al-Muslim 92, read morning and evening, said 10 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** Allah’tan başka ilah yoktur, O tektir, ortağı yoktur, mülk O’nundur, hamd O’na mahsustur ve O her şeye kadirdir.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-093

Hisn al-Muslim 93, read morning only, said 100 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ، وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** Allah’tan başka ilah yoktur, O tektir, ortağı yoktur, mülk O’nundur, hamd O’na mahsustur ve O her şeye kadirdir.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-094

Hisn al-Muslim 94, read morning only, said 3 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ: عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him by the number of His creation and His pleasure, and by the weight of His throne, and the ink of His words.
- **Draft:** Allah’ı, yarattıklarının sayısınca, kendi rızası kadar, Arş’ının ağırlığınca ve kelimelerinin mürekkebi miktarınca hamd ile tenzih ederim.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-095

Hisn al-Muslim 95, read morning only, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ عِلْماً نَافِعاً، وَرِزْقاً طَيِّباً، وَعَمَلاً مُتَقَبَّلاً
- **English (OpenDua):** O Allah, I ask You for knowledge which is beneficial and sustenance which is good, and deeds which are acceptable.
- **Draft:** Allah’ım! Senden faydalı ilim, temiz rızık ve kabul edilmiş amel isterim.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-096

Hisn al-Muslim 96, read morning and evening, said 100 times a day.

- **Arabic:** أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ
- **English (OpenDua):** I seek Allah’s forgiveness and I turn to Him in repentance.
- **Draft:** Allah’tan bağışlanma dilerim ve O’na tövbe ederim.
- **Review:** [ ] correct as drafted · correction:

### tr · hisn-097

Hisn al-Muslim 97, read evening only, said 3 times.

- **Arabic:** أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ
- **English (OpenDua):** I take refuge in Allah’s perfect words from the evil He has created.
- **Draft:** Yarattığı şeylerin şerrinden Allah’ın eksiksiz kelimelerine sığınırım.
- **Review:** [ ] correct as drafted · correction:

### tr · the Adhkar screen’s make-up captions (wording changed, reviewer to confirm)

Two interface strings in `shared/src/commonMain/composeResources/values-tr/strings.xml`, not du‘a: the line under the set’s name while its make-up time runs, ending at Dhuhr for the morning and at Isha for the evening. They are not behind the release switch above; they ship with the interface. The first wording put a fixed dative “’e” after the time (“%1$s’e kadar”), but Turkish dative harmony follows the last number as it is spoken (“12:40’a”, “19:56’ya”), so the fixed suffix was wrong for most minutes, and for a 12-hour time such as “ÖS 7:30”. The new wording has no suffix to agree: “en geç” (“at the latest”), keeping both halves of the English.

- **`adhkar_after_sunrise`.** English: After sunrise · until 12:53. Was: Güneş doğduktan sonra · 12:53’e kadar. Now: **Güneş doğduktan sonra · en geç 12:53**
- **`adhkar_after_maghrib`.** English: After Maghrib · until 19:40. Was: Akşamdan sonra · 19:40’e kadar (where “kırk” takes ’a). Now: **Akşamdan sonra · en geç 19:40**
- **Review:** [ ] correct as changed · correction:

---

## Urdu (ur)

اردو · `shared/src/commonMain/composeResources/files/adhkar/text/ur.json` · `"reviewed": true` (shown in the app)

Reviewer: ______________________ Date: ____________

Verdict: [ ] ships as drafted [ ] ships with the corrections below [ ] does not ship yet

**Choices to weigh**

- رب is **رب** (“اے میرے رب!”); Allah is addressed as **تو / تیرا** as classical Urdu du‘a does, imperatives in the plain تو-form (**حفاظت کر**, **بخش دے**); verbs are masculine, as booklets print them.
- hisn-078 **تیرے ساتھ** is literal but can read as “together with You”; **تجھ ہی سے** is the literal alternative (a decision for the owner, above).
- hisn-079 شر ما صنعت is **میں اپنے کیے کے شر سے**; hisn-085 أقترف is **کروں**. hisn-091 and 094 open with the app’s own “اللہ پاک ہے اور اسی کی تعریف ہے”.
- Orthography: ی ے ک ہ ھ throughout (no Arabic ي ك ه), ۔ and ، for punctuation, کلمۂ with ۂ; a script checked every letter.

### ur · hisn-077, morning wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَصْبَحْنَا وَأَصْبَحَ الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذَا الْيَوْمِ وَخَيرَ مَا بَعْدَهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذَا الْيَوْمِ وَشَرِّ مَا بَعْدَهُ، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the morning, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this day and what follows it. I seek refuge in You from the evil of this day and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** ہم نے صبح کی اور اللہ کی بادشاہی نے صبح کی۔ سب تعریف اللہ ہی کے لیے ہے۔ اللہ کے سوا کوئی معبود نہیں، وہ اکیلا ہے، اس کا کوئی شریک نہیں۔ اسی کی بادشاہی ہے اور اسی کی تعریف ہے، اور وہ ہر چیز پر قادر ہے۔ اے میرے رب! میں تجھ سے اس دن کی بھلائی اور اس کے بعد کی بھلائی کا سوال کرتا ہوں۔ میں اس دن کے شر اور اس کے بعد کے شر سے تیری پناہ چاہتا ہوں۔ اے میرے رب! میں سستی اور بڑھاپے کی برائی سے تیری پناہ چاہتا ہوں۔ اے میرے رب! میں جہنم کے عذاب اور قبر کے عذاب سے تیری پناہ چاہتا ہوں۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-077, evening wording

Hisn al-Muslim 77, read morning and evening, said once.

- **Arabic:** أَمْسَيْنَا وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ، رَبِّ أَسْأَلُكَ خَيْرَ مَا فِي هَذِهِ اللَّيْلَةِ وَخَيرَ مَا بَعْدَهَا، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِي هَذِهِ اللَّيْلَةِ وَشَرِّ مَا بَعْدَهَا، رَبِّ أَعُوذُ بِكَ مِنَ الْكَسَلِ وَسُوءِ الْكِبَرِ، رَبِّ أَعُوذُ بِكَ مِنْ عَذَابٍ فِي النَّارِ وَعَذَابٍ فِي الْقَبْرِ
- **English (OpenDua):** We have entered the evening, and all sovereignty belongs to Allah. All praise is for Allah. None has the right to be worshipped except Allah alone, without partner. To Him belong all sovereignty and praise, and He has power over all things. My Lord, I ask You for the good of this night and what follows it. I seek refuge in You from the evil of this night and what follows it. My Lord, I seek refuge in You from laziness and the evils of old age. My Lord, I seek refuge in You from punishment in the Fire and punishment in the grave.
- **Draft:** ہم نے شام کی اور اللہ کی بادشاہی نے شام کی۔ سب تعریف اللہ ہی کے لیے ہے۔ اللہ کے سوا کوئی معبود نہیں، وہ اکیلا ہے، اس کا کوئی شریک نہیں۔ اسی کی بادشاہی ہے اور اسی کی تعریف ہے، اور وہ ہر چیز پر قادر ہے۔ اے میرے رب! میں تجھ سے اس رات کی بھلائی اور اس کے بعد کی بھلائی کا سوال کرتا ہوں۔ میں اس رات کے شر اور اس کے بعد کے شر سے تیری پناہ چاہتا ہوں۔ اے میرے رب! میں سستی اور بڑھاپے کی برائی سے تیری پناہ چاہتا ہوں۔ اے میرے رب! میں جہنم کے عذاب اور قبر کے عذاب سے تیری پناہ چاہتا ہوں۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-078, morning wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَصْبَحْنَا، وَبِكَ أَمْسَيْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ
- **English (OpenDua):** O Allah, by You we enter the morning, and by You we enter the evening. By You we live and by You we die, and to You is the resurrection.
- **Draft:** اے اللہ! تیرے ساتھ ہم نے صبح کی اور تیرے ساتھ ہم نے شام کی۔ تیرے ساتھ ہم جیتے ہیں اور تیرے ساتھ ہم مرتے ہیں، اور تیری ہی طرف اٹھ کر جانا ہے۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-078, evening wording

Hisn al-Muslim 78, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ بِكَ أَمْسَيْنَا، وَبِكَ أَصْبَحْنَا، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ الْمَصِيرُ
- **English (OpenDua):** O Allah, by You we enter the evening, and by You we enter the morning. By You we live and by You we die, and to You is our return.
- **Draft:** اے اللہ! تیرے ساتھ ہم نے شام کی اور تیرے ساتھ ہم نے صبح کی۔ تیرے ساتھ ہم جیتے ہیں اور تیرے ساتھ ہم مرتے ہیں، اور تیری ہی طرف لوٹنا ہے۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-079

Hisn al-Muslim 79, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَهَ إِلاَّ أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَى عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ بِذَنْبِي فَاغْفِرْ لِي فَإِنَّهُ لاَ يَغْفِرُ الذُّنوبَ إِلاَّ أَنْتَ
- **English (OpenDua):** O Allah, You are my Lord, none has the right to be worshipped except You, You created me and I am Your servant and I abide to Your covenant and promise as best I can, I take refuge in You from the evil of which I have committed. I acknowledge Your favour upon me and I acknowledge my sin, so forgive me, for verily none can forgive sin except You.
- **Draft:** اے اللہ! تو میرا رب ہے، تیرے سوا کوئی معبود نہیں۔ تو نے مجھے پیدا کیا اور میں تیرا بندہ ہوں۔ میں اپنی استطاعت بھر تیرے عہد اور تیرے وعدے پر قائم ہوں۔ میں اپنے کیے کے شر سے تیری پناہ چاہتا ہوں۔ میں تیرے سامنے اپنے اوپر تیری نعمت کا اعتراف کرتا ہوں اور اپنے گناہ کا اعتراف کرتا ہوں، پس مجھے بخش دے، کیونکہ تیرے سوا گناہوں کو کوئی نہیں بخشتا۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-084

Hisn al-Muslim 84, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ: فِي دِينِي وَدُنْيَايَ وَأَهْلِي، وَمَالِي، اللَّهُمَّ اسْتُرْ عَوْرَاتِي، وَآمِنْ رَوْعَاتِي، اللَّهُمَّ احْفَظْنِي مِنْ بَينِ يَدَيَّ، وَمِنْ خَلْفِي، وَعَنْ يَمِينِي، وَعَنْ شِمَالِي، وَمِنْ فَوْقِي، وَأَعُوذُ بِعَظَمَتِكَ أَنْ أُغْتَالَ مِنْ تَحْتِي
- **English (OpenDua):** O Allah, I ask You for pardon and well-being in this life and the next. O Allah, I ask You for pardon and well-being in my religious and worldly affairs, and my family and my wealth. O Allah, veil my weaknesses and set at ease my dismay. O Allah, preserve me from the front and from behind and on my right and on my left and from above, and I take refuge with You lest I be swallowed up by the earth.
- **Draft:** اے اللہ! میں تجھ سے دنیا اور آخرت میں معافی اور عافیت کا سوال کرتا ہوں۔ اے اللہ! میں تجھ سے اپنے دین، اپنی دنیا، اپنے گھر والوں اور اپنے مال میں معافی اور عافیت کا سوال کرتا ہوں۔ اے اللہ! میرے عیبوں پر پردہ ڈال دے اور میری گھبراہٹوں کو امن دے۔ اے اللہ! میرے آگے سے، میرے پیچھے سے، میری دائیں جانب سے، میری بائیں جانب سے اور میرے اوپر سے میری حفاظت کر، اور میں تیری عظمت کی پناہ چاہتا ہوں اس سے کہ اپنے نیچے سے اچانک ہلاک کیا جاؤں۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-085

Hisn al-Muslim 85, read morning and evening, said once.

- **Arabic:** اللَّهُمَّ عَالِمَ الغَيْبِ وَالشَّهَادَةِ فَاطِرَ السَّمَوَاتِ وَالْأَرْضِ، رَبَّ كُلِّ شَيْءٍ وَمَلِيكَهُ، أَشْهَدُ أَنْ لاَ إِلَهَ إِلاَّ أَنْتَ، أَعُوذُ بِكَ مِنْ شَرِّ نَفْسِي، وَمِنْ شَرِّ الشَّيْطانِ وَشَرَكِهِ، وَأَنْ أَقْتَرِفَ عَلَى نَفْسِي سُوءاً، أَوْ أَجُرَّهُ إِلَى مُسْلِمٍ
- **English (OpenDua):** O Allah, Knower of the unseen and the seen, Creator of the heavens and the Earth, Lord and Sovereign of all things, I bear witness that none has the right to be worshipped except You. I take refuge in You from the evil of my soul and from the evil and shirk of the devil, and from committing wrong against my soul or bringing such upon another Muslim.
- **Draft:** اے اللہ! پوشیدہ اور ظاہر کو جاننے والے، آسمانوں اور زمین کو پیدا کرنے والے، ہر چیز کے رب اور اس کے مالک! میں گواہی دیتا ہوں کہ تیرے سوا کوئی معبود نہیں۔ میں اپنے نفس کے شر سے، شیطان کے شر اور اس کے جال سے، اور اس سے کہ اپنی جان پر کوئی برائی کروں یا اسے کسی مسلمان کی طرف کھینچ لاؤں، تیری پناہ چاہتا ہوں۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-086

Hisn al-Muslim 86, read morning and evening, said 3 times.

- **Arabic:** بِسْمِ اللَّهِ الَّذِي لاَ يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلاَ فِي السّمَاءِ وَهُوَ السَّمِيعُ الْعَلِيمُ
- **English (OpenDua):** In the name of Allah with whose name nothing is harmed on earth nor in the heavens, and He is the All-Hearing, the All-Knowing.
- **Draft:** اللہ کے نام سے جس کے نام کے ساتھ زمین میں اور آسمان میں کوئی چیز نقصان نہیں پہنچا سکتی، اور وہ خوب سننے والا، خوب جاننے والا ہے۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-088

Hisn al-Muslim 88, read morning and evening, said once.

- **Arabic:** يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغيثُ أَصْلِحْ لِي شَأْنِيَ كُلَّهُ وَلاَ تَكِلْنِي إِلَى نَفْسِي طَرْفَةَ عَيْنٍ
- **English (OpenDua):** O Ever Living, O Self-Subsisting and Supporter of all, by Your mercy I seek assistance, rectify for me all of my affairs and do not leave me to myself, even for the blink of an eye.
- **Draft:** اے ہمیشہ زندہ رہنے والے! اے سب کو تھامنے والے! میں تیری ہی رحمت کے وسیلے سے فریاد کرتا ہوں۔ میرے سب کام درست کر دے اور پلک جھپکنے کے برابر بھی مجھے میرے نفس کے سپرد نہ کر۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-090, morning wording only

Hisn al-Muslim 90, read morning only, said once.

- **Arabic:** أَصْبَحْنَا عَلَى فِطْرَةِ الْإِسْلاَمِ، وَعَلَى كَلِمَةِ الْإِخْلاَصِ، وَعَلَى دِينِ نَبِيِّنَا مُحَمَّدٍ صلى الله عليه وسلم، وَعَلَى مِلَّةِ أَبِينَا إِبْرَاهِيمَ، حَنِيفاً مُسْلِماً وَمَا كَانَ مِنَ الْمُشْرِكِينَ
- **English (OpenDua):** We have entered the morning upon the natural way of Islam, the declaration of sincere faith, the religion of our Prophet Muhammad (may Allah’s peace and blessings be upon him), and the faith of our forefather Ibraheem, who was upright, a Muslim, and not among those who associate partners with Allah.
- **Draft:** ہم نے اسلام کی فطرت پر، کلمۂ اخلاص پر، اپنے نبی محمد ﷺ کے دین پر، اور اپنے باپ ابراہیم کی ملت پر صبح کی، جو یکسو مسلمان تھے اور مشرکوں میں سے نہ تھے۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-091

Hisn al-Muslim 91, read morning and evening, said 100 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him.
- **Draft:** اللہ پاک ہے اور اسی کی تعریف ہے۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-092

Hisn al-Muslim 92, read morning and evening, said 10 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** اللہ کے سوا کوئی معبود نہیں، وہ اکیلا ہے، اس کا کوئی شریک نہیں، اسی کی بادشاہی ہے اور اسی کی تعریف ہے، اور وہ ہر چیز پر قادر ہے۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-093

Hisn al-Muslim 93, read morning only, said 100 times.

- **Arabic:** لاَ إِلَهَ إِلاَّ اللَّهُ، وَحْدَهُ لاَ شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ وَهُوَ عَلَى كُلِّ شَيْءٍ قَدِيرٌ
- **English (OpenDua):** None has the right to be worshipped except Allah, alone, without partner, to Him belongs all sovereignty and praise, and He is over all things omnipotent.
- **Draft:** اللہ کے سوا کوئی معبود نہیں، وہ اکیلا ہے، اس کا کوئی شریک نہیں، اسی کی بادشاہی ہے اور اسی کی تعریف ہے، اور وہ ہر چیز پر قادر ہے۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-094

Hisn al-Muslim 94, read morning only, said 3 times.

- **Arabic:** سُبْحَانَ اللَّهِ وَبِحَمْدِهِ: عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ
- **English (OpenDua):** How perfect Allah is and I praise Him by the number of His creation and His pleasure, and by the weight of His throne, and the ink of His words.
- **Draft:** اللہ پاک ہے اور اسی کی تعریف ہے، اس کی مخلوق کی تعداد کے برابر، اس کی اپنی رضا کے برابر، اس کے عرش کے وزن کے برابر اور اس کے کلمات کی سیاہی کے برابر۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-095

Hisn al-Muslim 95, read morning only, said once.

- **Arabic:** اللَّهُمَّ إِنِّي أَسْأَلُكَ عِلْماً نَافِعاً، وَرِزْقاً طَيِّباً، وَعَمَلاً مُتَقَبَّلاً
- **English (OpenDua):** O Allah, I ask You for knowledge which is beneficial and sustenance which is good, and deeds which are acceptable.
- **Draft:** اے اللہ! میں تجھ سے نفع دینے والے علم، پاکیزہ رزق اور مقبول عمل کا سوال کرتا ہوں۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-096

Hisn al-Muslim 96, read morning and evening, said 100 times a day.

- **Arabic:** أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ
- **English (OpenDua):** I seek Allah’s forgiveness and I turn to Him in repentance.
- **Draft:** میں اللہ سے مغفرت مانگتا ہوں اور اس کی طرف توبہ کرتا ہوں۔
- **Review:** [ ] correct as drafted · correction:

### ur · hisn-097

Hisn al-Muslim 97, read evening only, said 3 times.

- **Arabic:** أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ
- **English (OpenDua):** I take refuge in Allah’s perfect words from the evil He has created.
- **Draft:** میں اللہ کے کامل کلمات کی پناہ چاہتا ہوں اس کے شر سے جو اس نے پیدا کیا۔
- **Review:** [ ] correct as drafted · correction:
