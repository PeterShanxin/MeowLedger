# Contributing · 参与开发

Read the [coding](docs/CODING_STANDARDS.md) and [writing](docs/WRITING_GUIDE.md) guides. Use an empty private checkout with synthetic data. Keep unrelated changes out of the patch. Never attach a live database, receipt, credential or APK to a pull request.

## Linux verification

Use Linux x86-64, a full JDK 21 on PATH, CPython 3.12 with venv, Bash, coreutils, curl, zip, unzip and a CJK system font such as Noto Sans CJK. Review the [Android SDK terms](https://developer.android.com/studio/terms) before fetching the platform and Build Tools. Use a disposable build environment for browser dependencies.

```sh
python3 -m venv .venv
source .venv/bin/activate
python3 -m pip install --only-binary=:all: --require-hashes -r tests/requirements.txt
python3 -m playwright install chromium --only-shell
bash scripts/ci.sh
git diff --check
```

On a fresh Ubuntu runner, Playwright's `--with-deps` option installs system libraries and may require administrator access. The [workflow](.github/workflows/ci.yml) also installs fonts-noto-cjk. The script verifies supplied dependencies, runs the shared ledger tests and checks the five-query monthly view with 25 accounts and 32 rules, verifies both exports, checks local art and fonts, runs Web and MCP tests, builds the app and probe with one disposable identity, then runs Robolectric on APIs 34 and 35. Downloaded dependencies go under `.tools/`. Outputs go under `build/`. Run in a fresh checkout because the art consistency check regenerates tracked source.

## Focused checks

After `bash setup.sh` and `bash run.sh build`, use the following commands from the repository root.

```sh
java -Xms12m -XX:+UseSerialGC -cp 'build/classes:.tools/*' paw.Test
python3 tests/bridge.py
python3 tests/ui.py
python3 tests/receipt_web.py
python3 tests/type_metrics.py
python3 tests/access.py
python3 tests/accept.py
```

Use the optional `bench` argument to `paw.Test` to time a 50,000-row synthetic book. For Android use `bash setup.sh android`, `bash android.sh --with-probe`, `python3 tests/robo_deps.py` and `bash tests/android-test.sh`. Each Android build creates a new test identity. Build the app and probe in the same invocation.

## Device checks

The `Android device checks` workflow runs the real app on empty emulators, from API 26 to the newest version, with gesture and button navigation. It updates the previous release over a synthetic book, then walks through first use, every page, rotation, large text, reduced motion, dark mode and the capture rules. Pictures are kept as a workflow artifact.

To run the same script yourself, start an empty, disposable AVD and put the Android platform tools on PATH. Set `ANDROID_SERIAL` to that emulator's serial from `adb devices`. Build with `bash android.sh --with-probe`, then run `bash tests/system/device.sh`. Pass the aligned APK of an earlier build to include the update check. The script refuses an emulator that already has the app. Discard the AVD afterwards.

## Pull requests

Describe the affected user flow. List reproducible commands, results and unverified cases. Use matching synthetic data for before-and-after screenshots or performance claims. Document format compatibility and recovery for data changes. Check licenses when adding assets or dependencies.

请使用独立测试目录和模拟账本。修改账务时核对小数精度、失败回滚、重复导入和逐币余额。界面改动请补窄屏、长中文和深浅色对照。写明无法验证的情况。

## Private relay integration

After the standard Linux setup, use Node.js 24 and run `npm ci --prefix relay --ignore-scripts --no-audit --no-fund` followed by `bash scripts/sync-test.sh`. The tests start their own loopback Miniflare instances on port 8787. Stop any other test instance first. Only synthetic device secrets and disposable stores are used. See [SYNC](docs/SYNC.md) for offline setup, conflict and recovery instructions.
