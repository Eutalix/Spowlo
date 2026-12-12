Unicode true
ManifestSupportedOS win10
RequestExecutionLevel user
SilentInstall silent
SetCompressor /SOLID lzma
SetCompressorDictSize 32

Name "Spowlo Setup"
OutFile "${OUT_FILE}"
Icon "${APP_ICON}"
UninstallIcon "${APP_ICON}"

UninstallText "This removes Spowlo from this PC. Your settings in $APPDATA\Spowlo, the Python runtime in $LOCALAPPDATA\Spowlo and your downloads are kept."
UninstPage uninstConfirm
UninstPage instfiles

VIProductVersion "${APP_VERSION4}"
VIAddVersionKey "ProductName" "Spowlo"
VIAddVersionKey "ProductVersion" "${APP_VERSION}"
VIAddVersionKey "FileDescription" "Spowlo Setup"
VIAddVersionKey "FileVersion" "${APP_VERSION}"
VIAddVersionKey "LegalCopyright" "Spowlo"
VIAddVersionKey "CompanyName" "Spowlo"

!include "LogicLib.nsh"
!include "FileFunc.nsh"

Var JavaPath
Var JavaDir
Var ScanRoot
Var ScanPattern
Var OptDesktop
Var OptStartMenu
Var OptLine

Function .onInit
  SetShellVarContext current
  InitPluginsDir
FunctionEnd

Function ScanJavaRoot
  FindFirst $2 $3 "$ScanRoot\$ScanPattern"
  scan_loop:
    StrCmp $3 "" scan_done
    ${If} ${FileExists} "$ScanRoot\$3\bin\javaw.exe"
      StrCpy $JavaPath "$ScanRoot\$3\bin\javaw.exe"
      Goto scan_done
    ${EndIf}
    FindNext $2 $3
    Goto scan_loop
  scan_done:
  FindClose $2
FunctionEnd

Function FindJava
  StrCpy $JavaPath ""
  SearchPath $JavaPath "javaw.exe"
  ${If} $JavaPath == ""
    ReadEnvStr $3 "JAVA_HOME"
    ${If} $3 != ""
      ${If} ${FileExists} "$3\bin\javaw.exe"
        StrCpy $JavaPath "$3\bin\javaw.exe"
      ${EndIf}
    ${EndIf}
  ${EndIf}

  ${If} $JavaPath == ""
    StrCpy $ScanRoot "$PROGRAMFILES64\Eclipse Adoptium"
    StrCpy $ScanPattern "jre-*"
    Call ScanJavaRoot
  ${EndIf}
  ${If} $JavaPath == ""
    StrCpy $ScanRoot "$PROGRAMFILES64\Eclipse Adoptium"
    StrCpy $ScanPattern "jdk-*"
    Call ScanJavaRoot
  ${EndIf}
  ${If} $JavaPath == ""
    StrCpy $ScanRoot "$PROGRAMFILES64\Java"
    StrCpy $ScanPattern "jre*"
    Call ScanJavaRoot
  ${EndIf}
  ${If} $JavaPath == ""
    StrCpy $ScanRoot "$PROGRAMFILES\Eclipse Adoptium"
    StrCpy $ScanPattern "jre-*"
    Call ScanJavaRoot
  ${EndIf}
  ${If} $JavaPath == ""
    StrCpy $ScanRoot "$PROGRAMFILES\Java"
    StrCpy $ScanPattern "jre*"
    Call ScanJavaRoot
  ${EndIf}
  ${If} $JavaPath == ""
    StrCpy $ScanRoot "$LOCALAPPDATA\Programs\Eclipse Adoptium"
    StrCpy $ScanPattern "jre-*"
    Call ScanJavaRoot
  ${EndIf}
FunctionEnd

Function FinishInstall
  StrCpy $INSTDIR ""
  IfFileExists "$PLUGINSDIR\result.txt" 0 finish_done
  FileOpen $0 "$PLUGINSDIR\result.txt" r
  FileReadUTF16LE $0 $INSTDIR
  FileClose $0
  ${If} $INSTDIR == ""
    Goto finish_done
  ${EndIf}

  StrCpy $OptDesktop "1"
  StrCpy $OptStartMenu "1"
  IfFileExists "$PLUGINSDIR\options.txt" 0 options_done
  FileOpen $0 "$PLUGINSDIR\options.txt" r
  FileReadUTF16LE $0 $OptLine
  ${If} $OptLine == "desktop=0"
    StrCpy $OptDesktop "0"
  ${EndIf}
  FileReadUTF16LE $0 $OptLine
  ${If} $OptLine == "startmenu=0"
    StrCpy $OptStartMenu "0"
  ${EndIf}
  FileClose $0
  options_done:

  SetOutPath "$INSTDIR"
  WriteUninstaller "$INSTDIR\uninstall.exe"

  ${If} $OptStartMenu == "1"
    CreateDirectory "$SMPROGRAMS\Spowlo"
    ${If} $JavaPath != ""
      CreateShortcut "$SMPROGRAMS\Spowlo\Spowlo.lnk" "$JavaPath" '-Dspowlo.home="$INSTDIR" -cp "$INSTDIR\lib\*" com.bobbyesp.desktop.MainKt' "$INSTDIR\Spowlo.ico" 0
    ${Else}
      CreateShortcut "$SMPROGRAMS\Spowlo\Spowlo.lnk" "$INSTDIR\Spowlo.bat" "" "$INSTDIR\Spowlo.ico" 0
    ${EndIf}
    CreateShortcut "$SMPROGRAMS\Spowlo\Uninstall Spowlo.lnk" "$INSTDIR\uninstall.exe" "" "$INSTDIR\Spowlo.ico" 0
  ${Else}
    Delete "$SMPROGRAMS\Spowlo\Spowlo.lnk"
    Delete "$SMPROGRAMS\Spowlo\Uninstall Spowlo.lnk"
    RMDir "$SMPROGRAMS\Spowlo"
  ${EndIf}

  ${If} $OptDesktop == "1"
    ${If} $JavaPath != ""
      CreateShortcut "$DESKTOP\Spowlo.lnk" "$JavaPath" '-Dspowlo.home="$INSTDIR" -cp "$INSTDIR\lib\*" com.bobbyesp.desktop.MainKt' "$INSTDIR\Spowlo.ico" 0
    ${Else}
      CreateShortcut "$DESKTOP\Spowlo.lnk" "$INSTDIR\Spowlo.bat" "" "$INSTDIR\Spowlo.ico" 0
    ${EndIf}
  ${Else}
    Delete "$DESKTOP\Spowlo.lnk"
  ${EndIf}

  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo" "DisplayName" "Spowlo"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo" "DisplayVersion" "${APP_VERSION}"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo" "Publisher" "Spowlo"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo" "DisplayIcon" "$INSTDIR\Spowlo.ico"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo" "UninstallString" "$\"$INSTDIR\uninstall.exe$\""
  WriteRegDWORD HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo" "NoModify" 1
  WriteRegDWORD HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo" "NoRepair" 1
  WriteRegDWORD HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo" "EstimatedSize" ${APP_SIZE_KB}
  WriteRegStr HKCU "Software\Spowlo" "InstallDir" "$INSTDIR"
  WriteRegStr HKCU "Software\Spowlo" "Version" "${APP_VERSION}"
  WriteRegStr HKCU "Software\Spowlo" "Commit" "${APP_COMMIT}"
  finish_done:
FunctionEnd

Section
  SetOutPath "$PLUGINSDIR\app"
  File /r "${APP_PAYLOAD}\*.*"
  File /oname=Spowlo.ico "${APP_ICON}"

  Call FindJava
  ${If} $JavaPath == ""
    MessageBox MB_YESNO|MB_ICONQUESTION "Spowlo Setup needs Java 21.$\r$\n$\r$\nOpen a command window and install it with winget now?" IDYES install_java
    Quit
    install_java:
    ExecWait 'cmd.exe /d /c winget install -e --id EclipseAdoptium.Temurin.21.JRE --accept-source-agreements --accept-package-agreements & echo. & echo Close this window when the installation finishes. & pause'
    Call FindJava
    ${If} $JavaPath == ""
      MessageBox MB_ICONSTOP "Java was not found. Install Eclipse Temurin 21 and run Setup again."
      Quit
    ${EndIf}
  ${EndIf}

  ${GetParent} "$JavaPath" $JavaDir
  nsExec::ExecToStack '"$JavaDir\java.exe" -cp "$PLUGINSDIR\app\lib\*" com.bobbyesp.desktop.setup.SetupMainKt "$PLUGINSDIR\app" "$PLUGINSDIR\result.txt"'
  Pop $0
  Pop $R9
  ${If} $0 != 0
    MessageBox MB_ICONSTOP "Setup could not start (exit code $0). Java 17 or newer is required.$\r$\n$\r$\n$R9"
  ${Else}
    Call FinishInstall
  ${EndIf}
SectionEnd

Function un.onInit
  SetShellVarContext current
FunctionEnd

Section "Uninstall"
  Delete "$SMPROGRAMS\Spowlo\Spowlo.lnk"
  Delete "$SMPROGRAMS\Spowlo\Uninstall Spowlo.lnk"
  RMDir "$SMPROGRAMS\Spowlo"
  Delete "$DESKTOP\Spowlo.lnk"
  DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\Spowlo"
  DeleteRegKey HKCU "Software\Spowlo"
  RMDir /r "$INSTDIR"
SectionEnd
