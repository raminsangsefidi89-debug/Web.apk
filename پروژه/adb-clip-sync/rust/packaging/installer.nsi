; Per-user installer for the pure-Rust + Slint ADB Clipboard Sync application.
Unicode true
!include "MUI2.nsh"

!ifndef APP_NAME
  !define APP_NAME "ADB Clipboard Sync"
!endif
!ifndef APP_VERSION
  !define APP_VERSION "3.0.0"
!endif
!ifndef APP_PUBLISH
  !define APP_PUBLISH "..\target\package"
!endif
!ifndef SETUP_OUTPUT
  !define SETUP_OUTPUT "..\dist\release\ADB-Clipboard-Sync-3.0.0-Windows-x64-Setup.exe"
!endif
!define REG_PATH "Software\RaminSangsefidi\ADBClipboardSync"
!define UNINSTALL_REG_PATH "${REG_PATH}\Uninstall"

Name "${APP_NAME} ${APP_VERSION}"
OutFile "${SETUP_OUTPUT}"
RequestExecutionLevel user
InstallDir "$LOCALAPPDATA\Programs\ADB Clipboard Sync"
InstallDirRegKey HKCU "${REG_PATH}" "InstallDir"
SetCompressor /SOLID lzma
SetOverwrite on
ShowInstDetails show
ShowUninstDetails show
BrandingText "Ramin sangsefidi  |  Rust + Slint"
VIProductVersion "${APP_VERSION}.0"
VIAddVersionKey "ProductName" "${APP_NAME}"
VIAddVersionKey "FileDescription" "${APP_NAME} Rust + Slint Windows installer"
VIAddVersionKey "CompanyName" "Ramin sangsefidi"
VIAddVersionKey "ProductVersion" "${APP_VERSION}"
VIAddVersionKey "FileVersion" "${APP_VERSION}"
VIAddVersionKey "LegalCopyright" "Ramin sangsefidi - https://github.com/raminsangsefidi89-debug/Web.apk"

!define MUI_ABORTWARNING
!insertmacro MUI_PAGE_WELCOME
!insertmacro MUI_PAGE_DIRECTORY
!insertmacro MUI_PAGE_INSTFILES
!insertmacro MUI_PAGE_FINISH
!insertmacro MUI_UNPAGE_CONFIRM
!insertmacro MUI_UNPAGE_INSTFILES
!insertmacro MUI_LANGUAGE "English"

Section "Install" SEC_MAIN
  SetShellVarContext current
  ; Do not overwrite a running executable. The Rust window hides to tray on
  ; close, so this check also catches a hidden Slint window by its title.
  FindWindow $0 "" "ADB Clipboard Sync 3.0.0 — Rust + Slint"
  StrCmp $0 0 check_legacy_running
  MessageBox MB_OK|MB_ICONEXCLAMATION "Please close ADB Clipboard Sync before installing or upgrading."
  Abort
check_legacy_running:
  FindWindow $0 "" "ADB Clipboard Sync"
  StrCmp $0 0 install_files
  MessageBox MB_OK|MB_ICONEXCLAMATION "Please close the existing ADB Clipboard Sync window before installing or upgrading."
  Abort
install_files:

  ; Keep application binaries separate from settings and cached helper data in
  ; %LOCALAPPDATA%\ADBClipSync. Upgrades do not delete that data directory.
  SetOutPath "$INSTDIR"
  File "${APP_PUBLISH}\ADB-Clipboard-Sync.exe"
  File "${APP_PUBLISH}\README.txt"
  File "${APP_PUBLISH}\THIRD-PARTY-NOTICES.txt"

  SetOutPath "$INSTDIR\tools\windows-x64"
  File "${APP_PUBLISH}\tools\windows-x64\adb.exe"
  File "${APP_PUBLISH}\tools\windows-x64\AdbWinApi.dll"
  File "${APP_PUBLISH}\tools\windows-x64\AdbWinUsbApi.dll"
  File "${APP_PUBLISH}\tools\windows-x64\libwinpthread-1.dll"
  File "${APP_PUBLISH}\tools\windows-x64\clip.jar"
  File "${APP_PUBLISH}\tools\windows-x64\clip"
  File "${APP_PUBLISH}\tools\windows-x64\NOTICE.txt"
  File "${APP_PUBLISH}\tools\windows-x64\CLIP-LICENSE.txt"

  SetOutPath "$INSTDIR\licenses"
  File "${APP_PUBLISH}\licenses\NSIS-LICENSE.txt"

  WriteUninstaller "$INSTDIR\Uninstall.exe"
  WriteRegStr HKCU "${REG_PATH}" "InstallDir" "$INSTDIR"
  WriteRegStr HKCU "${UNINSTALL_REG_PATH}" "DisplayName" "${APP_NAME} ${APP_VERSION} (Rust + Slint)"
  WriteRegStr HKCU "${UNINSTALL_REG_PATH}" "DisplayVersion" "${APP_VERSION}"
  WriteRegStr HKCU "${UNINSTALL_REG_PATH}" "DisplayIcon" "$INSTDIR\ADB-Clipboard-Sync.exe"
  WriteRegStr HKCU "${UNINSTALL_REG_PATH}" "InstallLocation" "$INSTDIR"
  WriteRegStr HKCU "${UNINSTALL_REG_PATH}" "Publisher" "Ramin sangsefidi"
  WriteRegStr HKCU "${UNINSTALL_REG_PATH}" "UninstallString" '"$INSTDIR\Uninstall.exe"'
  WriteRegStr HKCU "${UNINSTALL_REG_PATH}" "QuietUninstallString" '"$INSTDIR\Uninstall.exe" /S'
  WriteRegDWORD HKCU "${UNINSTALL_REG_PATH}" "NoModify" 1
  WriteRegDWORD HKCU "${UNINSTALL_REG_PATH}" "NoRepair" 1

  CreateDirectory "$SMPROGRAMS\ADB Clipboard Sync"
  CreateShortCut "$SMPROGRAMS\ADB Clipboard Sync\ADB Clipboard Sync.lnk" "$INSTDIR\ADB-Clipboard-Sync.exe"
  CreateShortCut "$SMPROGRAMS\ADB Clipboard Sync\Uninstall.lnk" "$INSTDIR\Uninstall.exe"
  CreateShortCut "$DESKTOP\ADB Clipboard Sync.lnk" "$INSTDIR\ADB-Clipboard-Sync.exe"
SectionEnd

Section "Uninstall"
  SetShellVarContext current
  ; Remove only files owned by this installer. Do not recursively delete a
  ; user-selected directory or the separate settings/data directory.
  Delete "$INSTDIR\ADB-Clipboard-Sync.exe"
  Delete "$INSTDIR\README.txt"
  Delete "$INSTDIR\THIRD-PARTY-NOTICES.txt"
  Delete "$INSTDIR\Uninstall.exe"
  Delete "$INSTDIR\tools\windows-x64\adb.exe"
  Delete "$INSTDIR\tools\windows-x64\AdbWinApi.dll"
  Delete "$INSTDIR\tools\windows-x64\AdbWinUsbApi.dll"
  Delete "$INSTDIR\tools\windows-x64\libwinpthread-1.dll"
  Delete "$INSTDIR\tools\windows-x64\clip.jar"
  Delete "$INSTDIR\tools\windows-x64\clip"
  Delete "$INSTDIR\tools\windows-x64\NOTICE.txt"
  Delete "$INSTDIR\tools\windows-x64\CLIP-LICENSE.txt"
  Delete "$INSTDIR\licenses\NSIS-LICENSE.txt"
  RMDir "$INSTDIR\tools\windows-x64"
  RMDir "$INSTDIR\tools"
  RMDir "$INSTDIR\licenses"
  RMDir "$INSTDIR"
  Delete "$SMPROGRAMS\ADB Clipboard Sync\ADB Clipboard Sync.lnk"
  Delete "$SMPROGRAMS\ADB Clipboard Sync\Uninstall.lnk"
  RMDir "$SMPROGRAMS\ADB Clipboard Sync"
  Delete "$DESKTOP\ADB Clipboard Sync.lnk"
  DeleteRegKey HKCU "${UNINSTALL_REG_PATH}"
  DeleteRegKey HKCU "${REG_PATH}"
SectionEnd
