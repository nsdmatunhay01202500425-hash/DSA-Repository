#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
if [ ! -f FreshTrack.jar ]; then
    sh scripts/build.sh
fi
exec java -jar FreshTrack.jar "$@"
