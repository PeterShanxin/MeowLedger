#!/usr/bin/env bash
# Run from a fresh checkout after installing the Python test tools and Chromium.
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
unset PAW_DB
bash setup.sh
bash run.sh build
java -Xms12m -XX:+UseSerialGC -cp 'build/classes:.tools/*' paw.Test
python3 tests/import_fixtures.py
java com.sun.tools.javac.Main -encoding UTF-8 -cp 'build/classes:.tools/json-20240303.jar' \
  -d build/classes tests/MigrationTest.java tests/Reconcile.java tests/ImportCost.java tests/ImportReview.java
java -Xmx256m -cp 'build/classes:.tools/*' paw.MigrationTest
java -Xmx192m -cp 'build/classes:.tools/*' paw.ImportCost
java -Xmx192m -cp 'build/classes:.tools/*' paw.ImportReview
mkdir -p build/perf
java com.sun.tools.javac.Main -encoding UTF-8 -cp 'build/classes:.tools/json-20240303.jar' \
  -d build/perf tests/ViewBench.java tests/BenchWeb.java
java -Xms12m -XX:+UseSerialGC -cp 'build/perf:build/classes:.tools/*' paw.BenchWeb 5
python3 tests/verify.py build/test.csv build/test.json
python3 tests/check_titles.py
python3 tests/android_contrast.py
mkdir -p build/art-check
cp web/app.js android/PocketArt.java build/art-check/
python3 tests/illustrate.py
cmp web/app.js build/art-check/app.js
cmp android/PocketArt.java build/art-check/PocketArt.java
for test in bridge ui import_ui import_delay receipt_web type_metrics access accept; do
  echo "Testing $test"
  python3 "tests/$test.py"
done
bash setup.sh android
bash android.sh --with-probe
python3 tests/test_robo_deps.py
python3 tests/robo_deps.py
bash tests/android-test.sh
