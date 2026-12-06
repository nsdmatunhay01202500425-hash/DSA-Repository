#!/bin/sh
set -eu
cd "$(dirname "$0")"
sh build.sh
java -cp build InventoryTest
