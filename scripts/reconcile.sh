#!/bin/bash
# Run from the project root after setup, with two local input files. No network or ledger paths.
set -eu
umask 077
unset PAW_DB
test "$#" -eq 2
test -e .tools/json-20240303.jar
bash run.sh build
java com.sun.tools.javac.Main -encoding UTF-8 -cp 'build/classes:.tools/json-20240303.jar' -d build/classes tests/Reconcile.java
exec java -Xmx384m -cp 'build/classes:.tools/*' paw.Reconcile "$1" "$2"
