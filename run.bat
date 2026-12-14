@echo off
REM Builds and starts Nav Health on Windows. Needs Java 17 or newer (JDK).
cd /d "%~dp0"
if exist out rmdir /s /q out
mkdir out
dir /s /b src\main\java\*.java > sources.txt
javac -encoding UTF-8 -d out @sources.txt
if errorlevel 1 (del sources.txt & pause & exit /b 1)
del sources.txt
xcopy /e /i /q src\main\resources out >nul
echo Open http://localhost:8080 in your browser.
java -cp out com.nav.health.App
pause
