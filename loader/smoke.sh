#!/bin/sh
# Starts a program that is not the game with gethooked and the sample mods, both ways: every mod must be off with a
# reason and the program must run as if nothing was there. Also checks that the API lost nothing. Needs no game files,
# so CI runs it.
set -e
cd "$(dirname "$0")"; T=$(mktemp -d)
S=:; case "$(uname -s)" in MINGW*|MSYS*|CYGWIN*) S=';'; T=$(cygpath -m "$T");; esac
cp -R out/mods "$T/agent"; cp -R out/mods "$T/loader"
java "-javaagent:out/gethooked.jar=$T/agent" -cp out/test Smoke
java -Djava.system.class.loader=com.sirdank.gethooked.boot.GameLoader "-Dgethooked.dir=$T/loader" -cp "out/gethooked.jar${S}out/test" Smoke
java -cp "out/classes${S}out/test" ApiCheck api/1.txt
