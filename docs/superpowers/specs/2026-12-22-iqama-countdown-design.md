# Iqama countdown on the watches: design

22 December 2026. Branch `extras/1.10.0`, from 2dca7325. Ships with 1.10.0, the Ramadan update.

Sources:
- a user's support email of 3 December, asking for a countdown to the iqama on the watch face;
- the design page of 21 December with three options, "Iqama on the Wrist" (https://claude.ai/artifact/E13aZT2fDuxkxX5mf1wCb2);
- Mohamed's answer of 22 December: "I like B the most so I think let's go with that with all the defaults/recommendations you have for the questions."

## Intent

After the adhan a person has a few minutes to make wudu, stop work and get to the mosque before the congregation stands. The phone already knows those minutes: its Iqama reminder rings a number of minutes after each adhan, set per prayer. The wrist is where a person looks while they are getting ready, so the watch should say how many of those minutes are left, at a glance, without the phone.

**In one line:** from a prayer's adhan to its iqama, the watch counts down to the iqama. The arc or ring that filled up to the adhan drains back like an hourglass, and the words give the minutes: MAGHRIB IQAMA, in 7 min. At the iqama the face is the everyday face again.

## Goals

1. Every Taqwa surface that shows the next prayer on a watch face counts to the iqama while it is the next thing to happen: the Taqwa face in its four styles, Taqwa's next-prayer source on other Galaxy faces, and Taqwa's complications and Smart Stack card on the Apple Watch.
2. It works wrist-down (always-on) and with the phone away, for as long as the feed lasts.
3. At default settings nothing changes anywhere: no pixel, no spoken word, no byte of the feed.

## Not goals

- The Wear Tile, both watch apps' Today screens and the phone's Prayer screen. They keep counting to the next prayer.
- A setting of its own. No new permission, no new notification, no buzz.
- Seconds, a running timer, or a clock time for the iqama ("IQAMA 18:52"). The phone's reminder quotes none, because it is minutes after the adhan and not the mosque's own time.
- Any change to the reminder's own rules, defaults or screens.

What would make it a failure although it works: an iqama shown early or on a Friday's Dhuhr; a face that says IQAMA to someone who never turned the reminder on; words cut off in a language; a watch that is lit more, always-on, than it is today, with two exceptions: the Apple Watch's rectangular place, and the phrase of a window on the Taqwa face (both below).

## Constraints

- **The watch never works a time out.** The phone sends the iqama's instants; the watch compares them with the clock.
- **Never early.** Whole minutes, floored, and never "0 min". With the wrist down the words and the drawn arc may say up to two minutes more than is left (one more where the system misses an update). They never say less, and never more than the minutes the wearer set.
- **The feed stays version 1.** A watch not yet updated ignores the new keys and goes on as today; a phone not yet updated sends none and the watch shows no window.
- **Ramadan ground is read, not edited**: `NotificationPlanner`, the settings screens and their strings, the Prayer screen, the phone's widgets, the Hijri lines.
- No version numbers, store copy or privacy policy here. The privacy policy needs a line before release; see "Before release".
- Accessibility must not change the look at default settings. Nothing visible is added for it here.
- The face file is only ever written by its generators, and the face gate (`scripts/face-gate.sh`) must pass, because a release runs it.

## Approaches

| | A. Quiet swap | **B. Draining arc (chosen)** | C. Big timer moment |
|---|---|---|---|
| What changes | The two lines under the clock | The lines, and the face's own arc or ring drains | The centre becomes a timer with an hourglass |
| Cost | Medium; the face file is untouched | Large; new face drawing for the lines, the Moon and the Sun | Largest; a second face inside the face |
| Trade-off | The arc keeps filling towards the prayer after, so the picture and the words disagree | The picture and the words say the same thing, and it reads without reading | The clock gives way to the count, and always-on loses the seconds that make it a timer |

The Lead recommended A for its cost. Mohamed chose B: it uses the face's own light to count, so it can be read by length at arm's reach. A's data is part of B, so nothing in B is thrown away if a part of the face has to wait.

## What a person sees

Example: Maghrib adhan 18:42, a gap of 10 minutes, iqama 18:52, Isha 19:59. English, 24 hours.

| Moment | Arc or ring | Under the clock |
|---|---|---|
| 18:41 | all but full, as today | MAGHRIB 18:42 / in 1 min |
| 18:42, the adhan | full, and starts to drain | **MAGHRIB IQAMA** / **in 10 min** |
| 18:45 | 7 tenths | MAGHRIB IQAMA / in 7 min |
| 18:51 | almost gone | MAGHRIB IQAMA / in under a minute, once less than one is left |
| 18:52, the iqama | re-lights at the period's true share, measured from the adhan (13%) | ISHA 19:59 / in 1 h 7 min |

### When there is a window

From the adhan's second to the iqama's second, for a prayer whose iqama the phone would remind of. So there is none:

- while the Iqama reminder is off (its default), or Prayer notifications are off altogether;
- for a prayer whose own gap is Off;
- for Dhuhr on a Friday, where the khutbah comes first;
- where the gap reaches the end of the prayer's time: sunrise for Fajr, otherwise the next obligatory prayer or the next day's Fajr, whichever comes first (a far-north night);
- for a prayer the phone skips, a Maghrib or Isha at or after the next day's Fajr.

A person who wants it on the wrist without a sound sets the reminder's sound to Silent. There is no watch-only switch.

### The Taqwa face (Galaxy)

The window's words are the same in every style: the prayer line becomes one phrase in the accent, and the countdown under it goes from mist to ink and one size up. In the last minute its words are longer ("in under a minute"), so they are ink at today's size: one size up they would touch Sun's and Ring's rings in Indonesian, Urdu and Bengali. The clock, the dates and the wearer's own slots do not move.

- **Arch**: both ends of the light climb back up the crown into the lamp. **Ring**: the arc unwinds to twelve with its point of light on the end; right to left it unwinds the other way. Both need no new drawing: they draw the share the source sends.
- **Moon**: during the window its chapter arc uses the minute hand's scale, 6° a minute, from the minute hand to the iqama's minute, where the pointer sits. The hand walks into the pointer, like a diver's bezel. On the hour scale ten minutes would be 5°, too little to read. The faint arc behind the hour hand rests meanwhile, since it belongs to the hour scale. The countdown sits slightly further in, because in Urdu, Hindi and Arabic it would run into the phrase.
- **Sun**: a day is too long a dial for ten minutes, so the sun (or the crescent) at now gets a thin ring round it, and that ring drains. The marker's place on the dial does not jump at the adhan or at the iqama. No prayer's mark on the dial is lit in the accent meanwhile: the next thing is the iqama, and the ring round the sun says so.
- **Always-on**: the thin arc at 60%, the phrase at 70%, the minutes at mist's level, as today's lines dim. No point of light and no glow, as today. From the second frame after the wrist goes down, the system draws the words and the arc with the minute before's values, and a frame stays up for its whole minute. So just before the next frame both may say almost two minutes more than is left, never less. Where the system misses an update they are one more minute behind, as in 3 of 40 frames on an emulator whose computer was busy; a real watch has not been looked at. They never say more than the minutes the wearer set: at the adhan the minute before's value would be 11 for an iqama set to 10 minutes, and the window's words are held to 10, as its arc is held full. Today's countdown runs behind in the same way and is not held, so it begins a minute high. The face file cannot change any of this. The window itself ends on time.
- **Lit share**: an always-on frame in the window lights no more than the same style's worst frame today. If the bigger minutes line would raise a style's worst, always-on keeps today's size for it, as it does in all four styles. Measured and accepted: a window's phrase still lights a little more than a prayer and its time do. With a 10-minute gap English is under each style's brightest minute today, while Saudi Arabic is 0.11 of a point over on Ring and Arch and Urdu 0.03 on Ring; with a 30-minute gap it is up to 0.37 over (Ring in Urdu). Shrinking the phrase as the wrist drops would add a movement people can see, so it stays.

### Taqwa on other Galaxy faces

The next-prayer source takes the same form in its three types: a ring that drains titled IQAMA with `7 min`; a short text, the same two words; a long text, MAGHRIB IQAMA over `in 7 min`. Below Wear OS 4, where the system cannot move a value by itself, there is no window at all: a countdown frozen for ten minutes would be wrong, and today's clock form stays.

### Apple Watch

The one complication Taqwa has takes the window's form wherever it is placed:

| Place | Window |
|---|---|
| Circular | the gauge drains; IQAMA over `7 min` |
| Corner | the ring round the mark drains; `IQAMA in 7 min` along the edge, and `IQAMA 7 min` in French, Turkish, Indonesian and Malay, where the longer line may not fit |
| Rectangular, and the Smart Stack card | MAGHRIB IQAMA, then `in 7 min` in ink; the period bar drains |
| Inline | `MAGHRIB IQAMA in 7 min` |

With the wrist down the rectangular place keeps its minutes in ink, as the page Mohamed chose from draws them. Before watchOS dims it, that lights 2.23% of a 40 mm screen in English at the start of a window, against 1.93% in today's worst minute (2.62% against 1.91% in French). It is allowed to be lit more than today, as the face's phrase is (above); turning those minutes grey would undo it.

It steps on the minute, from the minute entries the timeline already makes for the coming hour. The Smart Stack lifts Taqwa from half an hour before the adhan, as today, and now holds it until the iqama. A reload that comes late (past the hour) shows the next prayer without a countdown, as today, and says nothing about an iqama.

### What a screen reader says

"Maghrib iqama in 7 minutes", then "Maghrib iqama in under a minute", in the phone's language, its counted forms and its digits. Never the capitals, and never a clock time. The arc is never the only carrier.

## Words

One phrase for each prayer, because the order and the case endings differ between languages. The label alone is for the small slots. Capitals are the surface's own, as for the prayers' names today.

| | Label | Fajr | Dhuhr | Asr | Maghrib | Isha |
|---|---|---|---|---|---|---|
| en | Iqama | Fajr iqama | Dhuhr iqama | Asr iqama | Maghrib iqama | Isha iqama |
| ar | الإقامة | إقامة الفجر | إقامة الظهر | إقامة العصر | إقامة المغرب | إقامة العشاء |
| fr | Iqama | Iqama du Fajr | Iqama du Dhuhr | Iqama de l’Asr | Iqama du Maghrib | Iqama de l’Isha |
| tr | Kamet | Sabah kameti | Öğle kameti | İkindi kameti | Akşam kameti | Yatsı kameti |
| id | Iqamah | Iqamah Subuh | Iqamah Dzuhur | Iqamah Ashar | Iqamah Maghrib | Iqamah Isya |
| ms | Iqamah | Iqamah Subuh | Iqamah Zohor | Iqamah Asar | Iqamah Maghrib | Iqamah Isyak |
| ur | اقامت | فجر کی اقامت | ظہر کی اقامت | عصر کی اقامت | مغرب کی اقامت | عشاء کی اقامت |
| bn | ইকামত | ফজরের ইকামত | যোহরের ইকামত | আসরের ইকামত | মাগরিবের ইকামত | এশার ইকামত |
| fa | اقامه | اقامهٔ صبح | اقامهٔ ظهر | اقامهٔ عصر | اقامهٔ مغرب | اقامهٔ عشا |
| hi | इक़ामत | फ़ज्र की इक़ामत | ज़ुहर की इक़ामत | अस्र की इक़ामत | मग़रिब की इक़ामत | इशा की इक़ामत |

Everything else is words the app already has, so only this table is new wording. Native readers see it before release; English and Arabic have been read.

- The long countdown is the feed's own ("in 7 min", "in under a minute").
- The bare minutes of the small slots ("7 min", "٧ د", "7 dk") are the unit inside each language's own countdown phrase.
- The spoken pattern is each language's `prayer_a11y_countdown`, and under a minute its `prayer_a11y_countdown_soon`, up to the comma before the clock time.

## How it works

### The feed

Two optional keys, written only while there is something to say, so a phone with the reminder off sends what it sends today, byte for byte.

- `days[].iqama`: `{fajr, dhuhr, asr, maghrib, isha}`, each an epoch second or null for none. Absent when the reminder is off or the day has none.
- `ui.iqama`: the label, the five phrases, the bare minutes pattern and the two spoken patterns. Absent when no day has an iqama.

The phone works the instants out in a new pure function, `IqamaTimes`, which restates the planner's rules, and a parity test holds the two together in Tripoli, London, Oslo, Tromsø, Reykjavik and a polar night. It cannot reuse the planner itself: the planner plans a few days of notifications from now, and the feed needs every day it carries, from yesterday.

About 3.8 KB on a feed whose largest is 34.6 KB. The limits (40,000 bytes without phrases, 60,000 in all) do not move.

Every change to the reminder already re-sends the feed. There is no new reason to send.

### The rule on the watch

One function in the shared rules, in Kotlin and in Swift, held together by the vectors. At an instant: take the prayer that began last, as today's rules have it, or the next day's Fajr where that has already come (it can fall before its own date's midnight, as in Tatarstan in early May and August); if its day gives it an iqama after its adhan, still ahead of now and before the next start, the watch is in that prayer's window, with the seconds left and the share left. Otherwise there is no window. Nothing else in the rules changes: which prayer is next, the lit row and the period's progress are as they were.

### The Galaxy sources

The next-prayer timeline splits each of its ten periods at the iqama. The window's step is an entry of its own with its own dynamic values; the step after it is the ordinary one, whose progress still counts from the adhan. A window is not a period, so the timeline still reaches ten periods. It holds about 26 entries at most in place of 16, and a test holds the size of what is sent.

The ring's range in the window is the adhan to the iqama, and its value is where the light has drained to: the end at the adhan, the start at the iqama. So any face that draws the share draws it draining. All three numbers are 10,000 higher than the minutes they stand for. The share is the same, and the raised numbers are how the Taqwa face knows a window (below).

### The face

The face knows it is in a window when slot 0's range starts at 5,000 or more: an ordinary range is minutes from the day's Dhuhr and stays within a day or so of nought. That is one slot and one comparison of numbers, which the face already makes everywhere. Comparing slot 0's title (IQAMA) with slot 6's (MAGHRIB IQAMA) was the first idea; it is new to the runtime, and it is also true when one of the slots is empty or has been refreshed before the other, which would show a window to someone who never asked for one. The phrase is drawn from slot 6's own title, in slot 6's own group.

As everywhere in the face, the flag moves an alpha or a value, and never a Condition.

### The Apple Watch

The glance the widgets draw gains the window's form, worked out by the same rule. The minute entries inside the hour carry it, with an entry exactly at the iqama. The timeline keeps its ceiling of 72 entries, or states a new one if the iqama's own entries can fall between minutes; every instant is on a whole minute today, so they do not.

## Checked by

- Unit tests on every rule above, both languages of code, and the vectors that hold them together.
- New golden feeds with the reminder on, and the old goldens unchanged.
- The face gate: every phrase in every language in every style, cut nowhere.
- An emulator pass of the face: four styles, left to right and right to left, three digit sets, awake and always-on, before, at the start of, inside and at the end of a window; and Taqwa's three source types in the system's own preview or another face.
- The lit share of the always-on frames against today's.
- On real watches, by Mohamed: the drain wrist-down, TalkBack's sentence, and the Apple Watch's always-on and Smart Stack.

## Before release (not done on this branch)

1. **Privacy policy.** Its "Your watch" section lists what the phone gives the watch, and iqama times are not in the list. Proposed: "… the coming month's prayer times as the app writes them, **your iqama times if you use the Iqama reminder**, and your own tasbeeh phrases …", in ten languages, with `tools/privacy-check.py`'s rows and the App Store review note that quote the sentence.
2. **The face's version** goes from 48 to 49 with the release's own bump, or watches keep the old face.
3. **Native readers** see the words' table.

## Left to the builder

Names and shapes inside the code beyond the plan's interfaces, the Sun ring's radius and thickness, the Moon pointer's drawing within its present one, how the emulator is fed a window, and the number of entries, within the limits above.
