@echo off
title AT/RF latest untested build
if not exist "%~dp0untested\gradlew.bat" (
    echo There is no untested build in this folder yet.
    pause
    exit /b 1
)
cd /d "%~dp0untested"
echo Starting the latest untested AT/RF. It may crash. Its worlds are separate from the stable ones.
echo.
echo Last change:
git log -1 --format="  %%s (%%cr)" 2>nul
echo.
call "%~dp0untested\gradlew.bat" runTestWorld --console=plain %*
if errorlevel 1 pause
