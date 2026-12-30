#!/bin/sh
# GAME_CODE=<the game's code folder> ./prove.sh loader|agent|embedded [game jar] [java] [extra jvm args]
# Runs test/Proof on a class path like the game's. Only reads the game's folder, never starts the client.
# AGAIN=1 starts a second time in the same folder, so the answers come from the cache.
# PACK=<symbol pack> tries another pack, MAIN=<class> another check (loader and agent only).
set -e
cd "$(dirname "$0")"; W=$PWD; D=${GAME_CODE:?set GAME_CODE to the code folder of a game install, only read}; T=$(mktemp -d)
MODE=$1; JAR=${2:-$D/projectx-pcode.jar}; JAVA=${3:-java}; [ $# -gt 3 ] && shift 3 || shift $#
cp "$D/config.jar" "$D/projectx-config.jar" "$T/"; CP="$T/config.jar:$T/projectx-config.jar:$JAR"
for j in lwjgl lwjgl-opengl lwjgl-openal lwjgl-glfw lwjgl-jawt lwjgl3-awt commons-beanutils commons-digester commons-logging; do CP="$CP:$D/$j.jar"; done
cp -R out/mods "$T/mods"; [ -z "$PACK" ] || cp "$PACK" "$T/mods/gethooked-core.json"; cd "$T"
O="-Xverify:remote -Djava.awt.headless=true -Duser.home=$T -Dappdir=$T -Dresource_dir=$T/rsrc --enable-native-access=ALL-UNNAMED --sun-misc-unsafe-memory-access=allow $*"
run() { case $MODE in
  loader) "$JAVA" $O -Djava.system.class.loader=com.sirdank.gethooked.boot.GameLoader "-Dgethooked.dir=$T/mods" -cp "$W/out/gethooked.jar:$CP:$W/out/test" ${MAIN:-Proof} ;;
  agent) "$JAVA" $O "-javaagent:$W/out/gethooked.jar=$T/mods" -cp "$CP:$W/out/test" ${MAIN:-Proof} ;;
  embedded) "$JAVA" $O -cp "$W/out/gethooked.jar:$W/out/test" 'Proof$Embedded' "$CP" "$T/mods" ;;
esac; }
run; [ -z "$AGAIN" ] || { echo "--- second start"; ls mods/cache; run; }
