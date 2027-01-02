#!/usr/bin/env bash
# Local demo. Do not inherit a ledger path.
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
unset PAW_DB
bash setup.sh
bash run.sh build
python3 tests/import_fixtures.py
work=$(mktemp -d)
export PAW_DB="$work/demo.db"
echo "Synthetic files: build/import/full.zip and build/import/full.csv"
echo "Temporary ledger directory: $work"
exec bash run.sh
