#!/bin/sh
# After build.sh: out/release, what a release publishes. gethooked.jar for launchers, and for mod authors the API with its
# sources and docs. The .pom files make a Maven folder out of them (the website serves one).
set -e
cd "$(dirname "$0")"
V=$(cat ../VERSION); DATE=1980-01-01T00:00:02Z; R=out/release; API=com/sirdank/gethooked/api
rm -rf $R out/docs; mkdir -p $R
cp out/gethooked.jar $R/gethooked.jar
sorted() { (cd "$1" && find $2 -type f | sed 's|^\./||' | LC_ALL=C sort); }
sorted out/classes $API > out/files; (cd out/classes && jar --create --no-manifest --date=$DATE --file ../release/gethooked-api-$V.jar @../files)
sorted src $API > out/files; (cd src && jar --create --no-manifest --date=$DATE --file ../out/release/gethooked-api-$V-sources.jar @../out/files)
javadoc --release 24 -quiet --no-fonts -notimestamp -Xdoclint:all,-missing -Werror -d out/docs -sourcepath src -windowtitle "gethooked API" -doctitle "gethooked API" \
  -bottom "Unofficial fan project. Not affiliated with Grey Havens. Spiral Knights &copy; Grey Havens, LLC." com.sirdank.gethooked.api
sorted out/docs . > out/files; (cd out/docs && jar --create --no-manifest --date=$DATE --file ../release/gethooked-api-$V-javadoc.jar @../files)
pom() { cat > "$R/$1-$V.pom" <<P
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>io.github.skonstruct</groupId>
  <artifactId>$1</artifactId>
  <version>$V</version>
  <name>$1</name>
  <description>$2</description>
  <url>https://github.com/SKonstruct/gethooked</url>
  <licenses><license><name>MPL-2.0</name><url>https://www.mozilla.org/MPL/2.0/</url></license></licenses>
</project>
P
}
pom gethooked-api "What a code mod for Spiral Knights compiles against"
pom gethooked "Runs code mods for Spiral Knights, and checks them"
(cd $R && if command -v sha256sum > /dev/null; then sha256sum *; else shasum -a 256 *; fi > ../SHA256SUMS.txt && mv ../SHA256SUMS.txt .)
