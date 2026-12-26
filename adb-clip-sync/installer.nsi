; Per-user Windows installer for ADB Clipboard Sync.
; Build with build-installer.sh or makensis; see README.md.
Unicode true
!include "MUI2.nsh"

!ifndef APP_NAME
  !define APP_NAME "ADB Clipboard Sync"
!endif
!ifndef APP_VERSION
  !define APP_VERSION "1.0.0"
!endif
!ifndef APP_EXE
  !define APP_EXE "dist\ADB-Clipboard-Sync.exe"
!endif
!ifndef APP_ROOT
  !define APP_ROOT "."
!endif
!ifndef SETUP_OUTPUT
  !define SETUP_OUTPUT "releases\Setup ADB Clipboard Sync.exe"
!endif

!ifdef UPGRADE_MODE
  Name "${APP_NAME} Upgrade"
!else
  Name "${APP_NAME}"
!endif
OutFile "${SETUP_OUTPUT}"
RequestExecutionLevel user
InstallDir "$LOCALAPPDATA\ADBClipSync"
InstallDirRegKey HKCU "Software\ADBClipSync" "InstallDir"
SetCompressor /SOLID lzma
SetOverwrite on
ShowInstDetails show
ShowUninstDetails show
VIProductVersion "${APP_VERSION}.0"
VIAddVersionKey "ProductName" "${APP_NAME}"
!ifdef UPGRADE_MODE
  VIAddVersionKey "FileDescription" "${APP_NAME} Windows upgrade installer"
!else
  VIAddVersionKey "FileDescription" "${APP_NAME} Windows installer"
!endif
VIAddVersionKey "ProductVersion" "${APP_VERSION}"
VIAddVersionKey "FileVersion" "${APP_VERSION}"
VIAddVersionKey "LegalCopyright" "See the included license notices."

!define MUI_ABORTWARNING
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"

Section "Install" SEC_MAIN
!ifdef UPGRADE_MODE
  ; Close an existing per-user instance before replacing its executable.
  ; WM_CLOSE is 16. The application stops its worker and exits cleanly.
  FindWindow $0 "ADBClipSyncWindow" "${APP_NAME}"
  StrCmp $0 0 upgrade_no_window
  SendMessage $0 16 0 0
  StrCpy $1 0
upgrade_wait_for_close:
  IntOp $1 $1 + 1
  FindWindow $0 "ADBClipSyncWindow" "${APP_NAME}"
  StrCmp $0 0 upgrade_closed
  IntCmp $1 100 upgrade_close_timeout upgrade_wait_for_close upgrade_wait_for_close
  Sleep 100
  Goto upgrade_wait_for_close
upgrade_close_timeout:
  MessageBox MB_OK|MB_ICONEXCLAMATION "Please close ADB Clipboard Sync and run the upgrade again."
  Abort
upgrade_closed:
upgrade_no_window:
!endif
  ; This is a full per-user setup package, not a delta. Do not delete
  ; settings.ini here: upgrades retain the user's ADB path and preferences.
  SetOutPath "$INSTDIR"
  File /oname=ADB-Clipboard-Sync.exe "${APP_EXE}"
  File /oname=README.md "${APP_ROOT}/README.md"
  File /oname=NOTICE.txt "${APP_ROOT}/tools/windows-x64/NOTICE.txt"
  File /oname=CLIP-LICENSE.txt "${APP_ROOT}/tools/windows-x64/CLIP-LICENSE.txt"
  File /oname=NSIS-LICENSE.txt "${APP_ROOT}/tools/windows-x64/NSIS-LICENSE.txt"

  WriteUninstaller "$INSTDIR\Uninstall.exe"
  WriteRegStr HKCU "Software\ADBClipSync" "InstallDir" "$INSTDIR"

  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync" "DisplayName" "${APP_NAME}"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync" "DisplayVersion" "${APP_VERSION}"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync" "DisplayIcon" "$INSTDIR\ADB-Clipboard-Sync.exe"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
  WriteRegDWORD HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync" "NoModify" 1
  WriteRegDWORD HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync" "NoRepair" 1

  CreateDirectory "$SMPROGRAMS\ADB Clipboard Sync"
  CreateShortCut "$SMPROGRAMS\ADB Clipboard Sync\ADB Clipboard Sync.lnk" "$INSTDIR\ADB-Clipboard-Sync.exe"
  CreateShortCut "$SMPROGRAMS\ADB Clipboard Sync\Uninstall.lnk" "$INSTDIR\Uninstall.exe"
  CreateShortCut "$DESKTOP\ADB Clipboard Sync.lnk" "$INSTDIR\ADB-Clipboard-Sync.exe"
SectionEnd

Section "Uninstall"
  Delete "$INSTDIR\ADB-Clipboard-Sync.exe"
  Delete "$INSTDIR\README.md"
  Delete "$INSTDIR\NOTICE.txt"
  Delete "$INSTDIR\CLIP-LICENSE.txt"
  Delete "$INSTDIR\NSIS-LICENSE.txt"
  Delete "$INSTDIR\settings.ini"
  Delete "$INSTDIR\Uninstall.exe"
  RMDir /r "$INSTDIR\tools"
  RMDir "$INSTDIR"

  Delete "$SMPROGRAMS\ADB Clipboard Sync\ADB Clipboard Sync.lnk"
  Delete "$SMPROGRAMS\ADB Clipboard Sync\Uninstall.lnk"
  RMDir "$SMPROGRAMS\ADB Clipboard Sync"
  Delete "$DESKTOP\ADB Clipboard Sync.lnk"

  DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync"
  DeleteRegKey HKCU "Software\ADBClipSync"
SectionEnd
