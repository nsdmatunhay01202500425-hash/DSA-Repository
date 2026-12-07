#!/bin/sh
set -eu
cd "$(dirname "$0")"
mkdir -p build
javac --release 17 -encoding UTF-8 -d build src/*.java
jar --create --file FreshTrack.jar --main-class FreshTrack -C build . -C src assets
