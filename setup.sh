#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p .tools
cd .tools
fetch(){
 local url=$1 file=${1##*/}
 if [ ! -f "$file" ]; then curl -fsSL --retry 6 "$url" -o "$file.part" && mv "$file.part" "$file"; fi
 grep "  $file$" ../dependencies.sha256 | sha256sum -c -
}
if [ "${1:-web}" = android ]; then
 for name in build-tools_r35_linux platform-35_r02;do
 fetch "https://dl.google.com/android/repository/$name.zip"
 unzip -qo "$name.zip"
 done
else
 for path in org/json/json/20240303/json-20240303.jar org/xerial/sqlite-jdbc/3.46.1.0/sqlite-jdbc-3.46.1.0.jar org/slf4j/slf4j-api/2.0.13/slf4j-api-2.0.13.jar org/slf4j/slf4j-nop/2.0.13/slf4j-nop-2.0.13.jar;do
 fetch "https://repo.maven.apache.org/maven2/$path"
 done
fi
