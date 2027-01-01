#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p build/smoke
cp=build/apk/classes:build/smoke:.tools/android-35/android.jar
for f in .tools/robo/*.jar;do case "$f" in *android-all*) ;; *) cp="$cp:$f";; esac;done
java com.sun.tools.javac.Main -encoding UTF-8 -cp "$cp" -d build/smoke tests/AndroidSmoke.java tests/ReceiptSmoke.java tests/NarrowSmoke.java tests/LargeText.java
java -Drobolectric.offline=true -Drobolectric.dependency.dir="$PWD/.tools/robo" -cp "$cp" org.junit.runner.JUnitCore paw.ReceiptSmoke paw.NarrowSmoke paw.LargeText
