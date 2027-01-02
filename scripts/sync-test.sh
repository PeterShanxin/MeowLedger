#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
bash run.sh build
java com.sun.tools.javac.Main -encoding UTF-8 -cp 'build/classes:.tools/json-20240303.jar' \
  -d build/classes tests/SyncTest.java
python3 tests/sync_local.py
python3 -u tests/auto_local.py
python3 -u tests/recover_local.py
