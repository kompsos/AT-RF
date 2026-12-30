@echo off
title AT/RF last stable version
cd /d "%~dp0"
echo Starting the last stable AT/RF in the test world. This takes about a minute.
call "%~dp0gradlew.bat" runTestWorld --console=plain %*
if errorlevel 1 pause
