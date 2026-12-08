@echo off
setlocal
cd /d "%~dp0.."
call scripts\build.bat
if errorlevel 1 exit /b 1
if not exist build\tests mkdir build\tests
javac --release 17 -encoding UTF-8 -cp build\classes -d build\tests tests\InventoryTest.java
if errorlevel 1 exit /b 1
java -cp "build\classes;build\tests" tests.InventoryTest
exit /b %errorlevel%
