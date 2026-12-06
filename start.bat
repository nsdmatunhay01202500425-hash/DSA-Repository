@echo off
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (
  echo Java 17 or newer is required. Install a JDK first.
  pause
  exit /b 1
)
echo Open http://localhost:8080 in your browser.
java -jar FreshTrack.jar
pause
