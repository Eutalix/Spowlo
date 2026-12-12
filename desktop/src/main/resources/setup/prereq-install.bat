@echo off
title Spowlo prerequisites
echo Installing Java 21, Python 3 and FFmpeg with winget.
echo.
where winget >nul 2>&1 || (echo winget was not found. Install "App Installer" from the Microsoft Store, or follow the readme commands. & pause & exit /b)
winget install -e --id EclipseAdoptium.Temurin.21.JRE --accept-source-agreements --accept-package-agreements
winget install -e --id Python.Python.3.12 --accept-source-agreements --accept-package-agreements
winget install -e --id Gyan.FFmpeg.Essentials --accept-source-agreements --accept-package-agreements
echo.
echo Done. You can close this window, Setup will check again.
pause
