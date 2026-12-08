#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
sh scripts/build.sh
mkdir -p build/tests
javac --release 17 -encoding UTF-8 -cp build/classes -d build/tests tests/InventoryTest.java
java -cp build/classes:build/tests tests.InventoryTest
