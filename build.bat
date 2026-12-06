@echo off
cd /d "%~dp0"
if not exist build mkdir build
javac --release 17 -encoding UTF-8 -d build src\Inventory.java src\FreshTrack.java src\InventoryTest.java
if errorlevel 1 exit /b 1
jar --create --file FreshTrack.jar --main-class FreshTrack -C build . -C src assets
