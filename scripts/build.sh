#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
rm -rf build/classes
mkdir -p build/classes
find src -name '*.java' -print | sort > build/sources.txt
javac --release 17 -encoding UTF-8 -d build/classes @build/sources.txt
jar --create --file FreshTrack.jar --main-class app.FreshTrack -C build/classes . -C src assets
echo "FreshTrack.jar built successfully."
