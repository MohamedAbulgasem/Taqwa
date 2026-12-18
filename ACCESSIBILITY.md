# Accessibility

Taqwa is meant to be used with the phone's own accessibility settings: a screen reader, a larger
text size or more contrast. This page says what works with them, what does not yet, and how to tell
us when something is in the way.

It describes Taqwa 1.9.0 (48), and was written on 18 December 2026. The checks behind it are
recorded in the project's [build log](docs/BUILD-LOG.md), under its two accessibility rounds, and
summed up at the end of this page.

## What it covers

- **Android:** TalkBack, the font size, the colour contrast setting (Android 14 and later) and
  high-contrast text (Android 16 and later).
- **iPhone:** VoiceOver, Larger Text and Increase Contrast.
- **The home-screen widgets** on both.
- **Not yet the watch apps** (Wear OS and Apple Watch): their checks are not written up here.

## Two rules

Every accessibility change in Taqwa keeps these.

1. **Nothing changes at the default settings.** A change shows only through the phone's own
   settings: to a screen reader, at a larger text size or with more contrast. Someone who uses none
   of them sees the app as it was.
2. **The Quran is voiced only by its reciters.** A screen reader is never given the Quran's Arabic,
   and the phone's text-to-speech voice never reads it. An ayah is named by its number, and its
   translation is read. Surah names and the words of a dhikr stay readable. Where the adhkar quote
   the Quran, a screen reader is given its reference, and its translation where one is shown.

## What works

### Screen readers

Taqwa works with TalkBack on Android and VoiceOver on iPhone.

- **Controls say what they are.** The back chevron is a button named Back, and on iPhone
  VoiceOver's two-finger scrub goes back. A settings row with a switch is one switch, with its name
  and whether it is on. In a list of options, a segment or a tab, the chosen one says it is
  selected. In Settings, the titles and section labels are headings.
- **Prayer times.** Each prayer is read as one line with its time and its state: next prayer,
  current prayer or passed. The countdown is one sentence, such as "Fajr in 1 hour 12 minutes, at
  5:52", and it changes once a minute.
- **The Quran.** In the reader an ayah is read as its number and its translation, with Play,
  Bookmark, Copy and Share among its actions. Each ayah on a Mushaf page is one stop, named by its
  number. The search field says what it is for, and the number of results is a stop of its own
  right after it, which TalkBack reads when you start typing. The reader's Mushaf button is a
  switch.
- **Recitation.** The player bar says the surah and the ayah when paused, and the surah alone while
  it plays, so it does not talk over the reciter. The seek line says the position in whole minutes,
  and with TalkBack a swipe moves it a minute at a time.
- **Tasbeeh.** The counting area is one stop that says the dhikr and the count, such as "1 of 100".
  With TalkBack each new count is read, up to "100 of 100. Round complete".
- **Settings.** A row such as City is one stop with its value. A downloaded surah says its number,
  name and size, and its Delete says which surah it deletes. A prayer's manual adjustment is one
  control with the prayer's name, its offset and the time it gives, and with TalkBack a swipe moves
  it a minute.
- **Widgets.** On Android a prayer widget is one stop: the next prayer and how long until it, and
  on the larger widgets the day's prayers too. The ayah widget reads its reference and translation.

### Larger text

- **The Mushaf page keeps every word whole** at any text size.
- **A setting's value moves under its name** at large sizes, instead of being cut.
- **The tasbeeh ring grows** to hold its count, and the player bar grows so that its clock and
  ayah are whole.
- **The Qibla compass's letters stay inside the dial.**
- **Sideways, the Prayer screen scrolls** to show the whole countdown ring.
- **Onboarding's text scrolls** where it is taller than the screen, and its buttons stay whole at
  the foot.
- **The Android prayer widgets fit their text,** and where a widget's full layout would be cut it
  gives way to a simpler one.

### More contrast

Android's colour contrast at High (Android 14 and later) or its high-contrast text (Android 16 and
later), and the iPhone's Increase Contrast, switch Taqwa at once to stronger greys and edges, and in
the light theme to a deeper amber. The prayer widgets follow the same settings.

## Not yet

- **Differentiate Without Colour** on iPhone is not supported yet, so a few states are told apart
  by colour alone.
- **High-contrast text on Android 15 and earlier** does not change Taqwa's colours: Taqwa follows
  that setting from Android 16. The colour contrast setting at High changes them from Android 14.
- **The Android widgets after a settings change.** A prayer widget can take a few minutes to follow
  a new contrast setting, or a new text size made while the app is closed.
- **The ayah widgets** keep their usual colours under the contrast settings.
- **The narrowest screens.** On a phone only 320 dp wide, such as a small phone set to a large
  display size, a few long surah names are cut in the reader's title, and under Bengali and
  Indonesian the Mushaf page's caption can lose its page number.
- **A short, one-row Android widget** at a large text size can be cut at its foot.
- **The downloaded surahs list** shortens a long surah name with "…" at the largest text size.
- **iPhone text sizes.** The text grows with Larger Text, but not by Apple's own Dynamic Type
  sizes.
- **Braille.** A screen reader is never given the Quran's Arabic, so a braille display does not show
  it either. The ayah's number and its translation are there.
- **Voice Access, Voice Control and Switch Access** have not been tested.

## Tell us

If something in Taqwa is hard to use with your settings, email support@taqwa.world. Please say
which phone, which setting (TalkBack, VoiceOver, a text size or a contrast setting), what you did,
and what you heard or saw. Taqwa is made by one person, and every report is read.

## How this was checked

TalkBack was run on an Android 16 emulator, and what it said was read from its log. The Mushaf at
large text was also checked on an Android phone. The iPhone was checked in the simulator, where
VoiceOver itself cannot run: its accessibility tree, which is what VoiceOver reads, and its Larger
Text and Increase Contrast settings. So what VoiceOver says when something changes, such as a new
count, is not covered by these checks. Of the larger-text points, the Mushaf, the compass letters,
the sideways Prayer screen and onboarding's scrolling were seen on Android only; on the iPhone the
last three are covered by tests run in the simulator. Each round compared the app before and after
its changes, and at the default settings the screens were the same, pixel for pixel, but for what
moves by itself, such as the countdown.
