#!/bin/bash
# The alert engine off the device: its rules on a made-up map, then many drives on the real one.
# usage: run.sh hail.bin
set -e
here=$(cd "$(dirname "$0")" && pwd)
root=$here/../..
src=$root/cams/src/main/java/com/carunit/cams
out=$(mktemp -d)
python3 "$root/tools/roads/build_roads.py" "$here/roads.geojsonseq" "$out/small.bin" 40.9,26.9,41.3,27.3 > /dev/null
printf 'package com.carunit.cams;\nfinal class Prefs { static final int MAYBE_NORMAL = 0, MAYBE_QUIET = 1, MAYBE_OFF = 2; }\n' > "$out/Prefs.java"
javac -encoding UTF-8 -nowarn -d "$out/classes" "$src"/{Engine,Matcher,Path,Placement,Roads,Geo,Site,Text,Nmea,LogFilter,Track,Silence}.java "$out/Prefs.java" "$here"/com/carunit/cams/*.java
java -Dfile.encoding=UTF-8 -cp "$out/classes" com.carunit.cams.Small
java -Dfile.encoding=UTF-8 -cp "$out/classes" com.carunit.cams.Checks "$out/small.bin"
java -Dfile.encoding=UTF-8 -cp "$out/classes" com.carunit.cams.Drives "$1"
