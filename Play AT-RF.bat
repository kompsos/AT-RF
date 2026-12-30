@echo off
title AT/RF test world
cd /d "%~dp0"
echo Starting the newest AT/RF in the test world. This takes about a minute.
call "%~dp0gradlew.bat" runTestWorld --console=plain %*
if errorlevel 1 pause
