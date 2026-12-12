@echo off
rem Resolves java.exe or javaw.exe to JAVA_EXE, used by Spowlo.bat.
setlocal enableextensions
set "APP_DIR=%~dp0"
set "JNAME=%~1"
if "%JNAME%"=="" set "JNAME=javaw.exe"
set "JAVA_EXE="

if exist "%APP_DIR%jre\bin\%JNAME%" set "JAVA_EXE=%APP_DIR%jre\bin\%JNAME%"
if not defined JAVA_EXE call :scan "%ProgramFiles%\Eclipse Adoptium" "%JNAME%"
if not defined JAVA_EXE call :scan "%ProgramFiles(x86)%\Eclipse Adoptium" "%JNAME%"
if not defined JAVA_EXE call :scan "%ProgramFiles%\Java" "%JNAME%"
if not defined JAVA_EXE call :scan "%LOCALAPPDATA%\Programs\Eclipse Adoptium" "%JNAME%"
if not defined JAVA_EXE call :scan "%ProgramFiles%\Microsoft" "%JNAME%"
if not defined JAVA_EXE call :scan "%ProgramFiles%\Zulu" "%JNAME%"
if not defined JAVA_EXE call :scan "%ProgramFiles%\BellSoft" "%JNAME%"
if not defined JAVA_EXE call :scan "%ProgramFiles%\Amazon Corretto" "%JNAME%"
if not defined JAVA_EXE for /f "delims=" %%J in ('where %JNAME% 2^>nul') do set "JAVA_EXE=%%J"
if not defined JAVA_EXE if defined JAVA_HOME if exist "%JAVA_HOME%\bin\%JNAME%" set "JAVA_EXE=%JAVA_HOME%\bin\%JNAME%"

endlocal & set "JAVA_EXE=%JAVA_EXE%"
exit /b 0

:scan
for /d %%D in ("%~1\jre-*" "%~1\jdk-*" "%~1\jre*" "%~1\jdk*" "%~1\zulu*") do (
    if not defined JAVA_EXE if exist "%%~D\bin\%~2" set "JAVA_EXE=%%~D\bin\%~2"
)
exit /b 0
