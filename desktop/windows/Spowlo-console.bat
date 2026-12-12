@echo off
setlocal enableextensions
set "APP_DIR=%~dp0"
set "APP_HOME=%APP_DIR:~0,-1%"

call "%APP_DIR%java-path.bat" java.exe
if not defined JAVA_EXE (
    echo Java 17 or newer was not found.
    echo Install it with: winget install -e --id EclipseAdoptium.Temurin.21.JRE
    echo.
    pause
    exit /b 1
)

if not exist "%APP_DIR%lib\desktop.jar" (
    echo The application files are incomplete: %APP_DIR%lib\desktop.jar is missing.
    echo Extract the whole zip, keeping the lib folder next to this file.
    echo.
    pause
    exit /b 1
)

echo Using %JAVA_EXE%
"%JAVA_EXE%" -Dspowlo.home="%APP_HOME%" -cp "%APP_DIR%lib\*" com.bobbyesp.desktop.MainKt %*
echo Exit code: %ERRORLEVEL%
pause
