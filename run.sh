#!/bin/bash
set -eu
cd "$(dirname "$0")"
umask 077
mkdir -p build/classes private
if [ "${1:-}" = build ]; then
 java com.sun.tools.javac.Main -encoding UTF-8 -cp .tools/json-20240303.jar -d build/classes core/*.java web/*.java tests/Test.java
 exit
fi
exec java -Xms12m -XX:+UseSerialGC -cp 'build/classes:.tools/*' paw.Local "$@"
