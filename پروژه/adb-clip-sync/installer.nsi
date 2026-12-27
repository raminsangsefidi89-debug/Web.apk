; Per-user Windows installer for the C# + WPF ADB Clipboard Sync application.
Unicode true
!include "MUI2.nsh"

!ifndef APP_NAME
  !define APP_NAME "ADB Clipboard Sync"
!endif
!ifndef APP_VERSION
  !define APP_VERSION "2.0.0"
!endif
!ifndef APP_PUBLISH
  !define APP_PUBLISH "dist\wpf-publish"
!endif
!ifndef APP_ROOT
  !define APP_ROOT "."
!endif
!ifndef SETUP_OUTPUT
  !define SETUP_OUTPUT "releases\ADB Clipboard Sync Installer.exe"
!endif
!ifndef NOTICE_FILE
  !define NOTICE_FILE "tools/windows-x64/NOTICE.txt"
!endif
!ifndef CLIP_LICENSE_FILE
  !define CLIP_LICENSE_FILE "tools/windows-x64/CLIP-LICENSE.txt"
!endif
!ifndef NSIS_LICENSE_FILE
  !define NSIS_LICENSE_FILE "tools/windows-x64/NSIS-LICENSE.txt"
!endif

; WM_APP + 5 is handled by the WPF window hook. WM_CLOSE means hide-to-tray.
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
BrandingText "Ramin sangsefidi  |  C# + WPF"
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
  ; Find the WPF top-level window by its title, including a hidden tray window.
  FindWindow $0 "" "${APP_NAME}"
  StrCmp $0 0 install_no_window
  SendMessage $0 ${WM_APP_EXIT} 0 0
  StrCpy $1 0
install_wait_for_close:
  IntOp $1 $1 + 1
  FindWindow $0 "" "${APP_NAME}"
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
  File /r "${APP_PUBLISH}\*"
  File "README.md"
  File "${NOTICE_FILE}"
  File "${CLIP_LICENSE_FILE}"
  File "${NSIS_LICENSE_FILE}"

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
  Delete "$INSTDIR\Uninstall.exe"
  RMDir /r "$INSTDIR"
  Delete "$SMPROGRAMS\ADB Clipboard Sync\ADB Clipboard Sync.lnk"
  Delete "$SMPROGRAMS\ADB Clipboard Sync\Uninstall.lnk"
  RMDir "$SMPROGRAMS\ADB Clipboard Sync"
  Delete "$DESKTOP\ADB Clipboard Sync.lnk"
  DeleteRegKey HKCU "Software\Microsoft\Windows\CurrentVersion\Uninstall\ADBClipSync"
  DeleteRegKey HKCU "Software\ADBClipSync"
SectionEnd
