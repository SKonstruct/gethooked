#!/bin/sh
# Builds out/gethooked.jar, the sample mods (out/mods) and the tests (out/test). Needs a JDK 24 or newer, nothing else.
# The same sources and the same JDK give the same bytes: fixed dates, sorted entries.
set -e
cd "$(dirname "$0")"
DATE=1980-01-01T00:00:02Z
rm -rf out; mkdir -p out/classes out/test out/mods
javac --release 24 -Xlint:all -d out/classes $(find src -name '*.java')
cp src/com/sirdank/gethooked/gethooked-core.json out/classes/com/sirdank/gethooked/
cp ../VERSION out/classes/com/sirdank/gethooked/version
printf 'Main-Class: com.sirdank.gethooked.runtime.Check\nPremain-Class: com.sirdank.gethooked.boot.Agent\nCan-Retransform-Classes: false\nImplementation-Title: gethooked\nImplementation-Version: %s\n' "$(cat ../VERSION)" > out/manifest
(cd out/classes && find . -type f | sed 's|^\./||' | LC_ALL=C sort > ../files && jar --create --date=$DATE --file ../gethooked.jar --manifest ../manifest @../files)
javac -Xlint:-removal -cp out/classes -d out/test test/*.java
for m in samples/*/; do
  n=$(basename "$m"); mkdir -p "out/s/$n"
  javac --release 24 -cp out/classes -d "out/s/$n" $(find "$m" -name '*.java'); cp "$m/mod.json" "out/s/$n/"
  (cd "out/s/$n" && find . -type f | sed 's|^\./||' | LC_ALL=C sort > ../files && jar --create --no-manifest --date=$DATE --file "../../mods/$n.zip" @../files)
done
