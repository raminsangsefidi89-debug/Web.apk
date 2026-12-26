; Per-user Windows installer for ADB Clipboard Sync.
; One package handles both a fresh installation and an upgrade.
Unicode true
!include "MUI2.nsh"

!ifndef APP_NAME
  !define APP_NAME "ADB Clipboard Sync"
!endif
!ifndef APP_VERSION
  !define APP_VERSION "1.5.0"
!endif
!ifndef APP_EXE
  !define APP_EXE "dist\ADB-Clipboard-Sync.exe"
!endif
!ifndef APP_ROOT
  !define APP_ROOT "."
!endif
!ifndef SETUP_OUTPUT
  !define SETUP_OUTPUT "releases\ADB Clipboard Sync Installer.exe"
!endif

; WM_APP + 5 in the Win32 application. Unlike WM_CLOSE, this deliberately
; exits a hidden tray instance so an upgrade cannot time out waiting for it.
!define WM_APP_EXIT 32773

Name "${APP_NAME}"
OutFile "${SETUP_OUTPUT}"
RequestExecutionLevel user
InstallDir "$LOCALAPPDATA\ADBClipSync"
InstallDirRegKey HKCU "Software\ADBClipSync" "InstallDir"
SetCompressor /SOLID lzma
SetOverwrite on
ShowInstDetails show
ShowUninstDetails show
BrandingText "Ramin sangsefidi  |  Emerald Neon"
VIProductVersion "${APP_VERSION}.0"
VIAddVersionKey "ProductName" "${APP_NAME}"
VIAddVersionKey "FileDescription" "${APP_NAME} Windows installer and upgrade"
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
  ; Exit an existing per-user instance before replacing its executable.
  ; WM_CLOSE now means hide-to-tray, so upgrades must use the explicit exit
  ; message instead of waiting for a window that intentionally stays hidden.
  FindWindow $0 "ADBClipSyncWindow" "${APP_NAME}"
  StrCmp $0 0 install_no_window
  SendMessage $0 ${WM_APP_EXIT} 0 0
  StrCpy $1 0
install_wait_for_close:
  IntOp $1 $1 + 1
  FindWindow $0 "ADBClipSyncWindow" "${APP_NAME}"
  StrCmp $0 0 install_closed
  IntCmp $1 100 install_close_timeout install_wait_for_close install_wait_for_close
  Sleep 100
  Goto install_wait_for_close
install_close_timeout:
  MessageBox MB_OK|MB_ICONEXCLAMATION "Please close ADB Clipboard Sync and run the installer again."
  Abort
install_closed:
install_no_window:

  ; Do not delete settings.ini: upgrades retain ADB path and preferences.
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
  WriteRegStr HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync" "Publisher" "Ramin sangsefidi"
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
