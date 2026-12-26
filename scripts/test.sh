#!/bin/bash
# Runs the shared, widget and watch suites (the iOS simulator tests and the Android host tests) and
# the Wear OS app's JVM tests, and on a Mac, before them, the Apple Watch's Swift core against the
# watch vectors (swift test). On a Mac the Xcode comes from scripts/xcode.sh: DEVELOPER_DIR when
# set, else the one xcode-select chose, and never one older than Xcode 26.
set -e
cd "$(dirname "$0")/.."
# First, and without Gradle: the version is the same in every file that carries it (the phone, the
# Galaxy watch app, the face, the iOS plists, the version strings), and bump-version.sh, tried on a
# scratch copy, still writes every one of them; watch-ships.sh, tried on scratch git repositories,
# still tells a watch that changed from one whose versions alone moved (the lines of either test are
# shown only when it fails); then the privacy lines and the store copy (below).
bash scripts/check-versions.sh
if ! bump_test=$(bash scripts/test-bump-version.sh 2>&1); then echo "$bump_test"; exit 1; fi
echo "test-bump-version.sh: PASS"
if ! ships_test=$(bash scripts/test-watch-ships.sh 2>&1); then echo "$ships_test"; exit 1; fi
echo "test-watch-ships.sh: PASS"
# The type (the 1.8.0 Manrope design): the check's own tests, then the check, which holds every
# Manrope weight to one file wherever it is shipped, the app's font folder to the five weights and
# the Quran's face, and every text that builds its own style to a `// face:` line saying which face
# it draws. A failure shows the whole output; a pass, the check's last line.
if ! fonts_test=$(bash scripts/test-check-fonts.sh 2>&1); then echo "$fonts_test"; exit 1; fi
echo "test-check-fonts.sh: PASS"
if ! fonts=$(bash scripts/check-fonts.sh 2>&1); then echo "$fonts"; exit 1; fi
echo "${fonts##*$'\n'}"
# The privacy lines (plan 5 Task 9): the gate's own tests, then every line of plan 2's privacy
# report, as ruled or as Mohamed approved it (M3, 31 October 2026), in each of its languages, with
# the policies' dates and plan 2's sweep. Since M3 this is the cut gate's own strict run: a row
# still awaiting his approval fails it. A failure shows the whole output; a pass, its last line.
if ! privacy_test=$(python3 tools/test_privacy_check.py 2>&1); then echo "$privacy_test"; exit 1; fi
echo "test_privacy_check.py: PASS"
if ! privacy=$(python3 tools/privacy-check.py 2>&1); then echo "$privacy"; exit 1; fi
echo "${privacy##*$'\n'}"
# The city names' build (tools/build-city-db.py): its Persian and Hindi rules, hand fixes and drops, and the second
# match, tested on the script imported, never run, so nothing is downloaded or written.
if ! cities_test=$(python3 tools/test_build_city_db.py 2>&1); then echo "$cities_test"; exit 1; fi
echo "test_build_city_db.py: PASS"
# The store copy (plan 5 Task 10): the check's own tests, then every listing against the stores'
# limits and each store's own watch, the App Store Connect notes en.md points to, and the release
# notes, with the newest code's phone file no older than androidApp's code and its Wear OS file read
# when it is there (scripts/release.sh asks for that one when the watch ships; this check makes no
# git call, so it says the same in every clone). A failure shows the whole output; a pass, its last
# line.
if ! listing_test=$(python3 tools/test_store_listing_check.py 2>&1); then echo "$listing_test"; exit 1; fi
echo "test_store_listing_check.py: PASS"
if ! listing=$(python3 tools/store-listing-check.py 2>&1); then echo "$listing"; exit 1; fi
echo "${listing##*$'\n'}"
if [ "$#" -eq 0 ] && [ "$(uname)" = Darwin ]; then
  # The website's Ramadan pages, the whole of their tests, about a minute and a half. Two kinds of them run nowhere else
  # (the Pages workflow's Linux skips them, and the iOS workflow names its tasks): the printed sheet, laid out and measured
  # in this Mac's Chrome, and the site's words and version held to the app's strings. On GitHub's runner a new Chrome or a
  # sentence changed in the app would stop every site build, corrected prayer times among them, so a difference has to be
  # found here: where the app's sheet (pdf_*) changes its words, site/pages/<language>/meta.json follows in the same push.
  # Without Chrome the tests that need it are skipped, and the line says how many.
  if ! ramadan_test=$(python3 site/test_ramadan.py 2>&1); then echo "$ramadan_test"; exit 1; fi
  echo "test_ramadan.py: $(echo "$ramadan_test" | grep -E '^OK')"
fi
if [ "$(uname)" = Darwin ]; then . scripts/xcode.sh; fi
if [ "$#" -eq 0 ] && [ "$(uname)" = Darwin ]; then
  # The Apple Watch's core, the Swift port of :watchcore, against the vectors Kotlin writes in
  # watchcore/vectors/: seconds, on the Mac, with no simulator and no Gradle. It runs first, and a
  # failure stops the script (set -e), so a rule changed in Kotlin without the port fails here.
  swift test --package-path iosApp/WatchCore
fi
if [ "$#" -eq 0 ]; then
  # The website's timetable generator, tools/timetables, is a build of its own. It compiles the
  # app's prayer, Qibla and Hijri files by path from :shared, :widgetcore and :watchcore, so a file
  # moved between modules can break it with the app still green, and the Pages workflow fails only
  # once the move reaches main (P3.2's move of QiblaAngles to :watchcore did, Ruling 63). The whole
  # run compiles it here, its tests too, without running them: they and the generate step stay the
  # Pages workflow's, and each integration's with site/build.py --check.
  ./gradlew -p tools/timetables compileKotlinJvm compileTestKotlinJvm
fi
if [ "$#" -eq 0 ]; then
  # `:widgetcore` holds the widget model the iOS extension links on its own, and `:watchcore` the
  # watch feed and its rules; their tests have to run here or nothing covers them. The Android
  # host tests are named as well as allTests, so they run whether or not allTests counts them
  # under the com.android.kotlin.multiplatform.library plugin. `:wearApp`, the Wear OS app, has
  # JVM unit tests only, and its debug variant's are the ones named: SampleFeedTest tests the
  # sample feed that only the debug build carries (src/debug), so no other variant compiles it, and
  # the debug variant is the one that runs every test. `:androidApp`'s unit tests draw the phone
  # widget's Glance cards into RemoteViews under Robolectric (BlockLineLauncherTest).
  set -- :shared:allTests :widgetcore:allTests :watchcore:allTests \
    :shared:testAndroidHostTest :widgetcore:testAndroidHostTest :watchcore:testAndroidHostTest \
    :wearApp:testDebugUnitTest :androidApp:testDebugUnitTest
fi
exec ./gradlew "$@"
