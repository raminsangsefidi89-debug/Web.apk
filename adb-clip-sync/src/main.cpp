#ifndef UNICODE
#define UNICODE
#endif
#ifndef _UNICODE
#define _UNICODE
#endif
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <commctrl.h>
#include <commdlg.h>
#include <dbt.h>
#include <shlobj.h>
#include <shellapi.h>

#include "parcel_reader.h"
#include "clipboard_service.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cctype>
#include <condition_variable>
#include <cstdint>
#include <cstdio>
#include <ctime>
#include <cwchar>
#include <map>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

// Resource IDs from resources.rc.
#define ID_ADB_EXE 1
#define ID_ADB_WIN_API 2
#define ID_ADB_WIN_USB_API 3
#define ID_LIBWINPTHREAD 4
#define ID_ADB_NOTICE 5
#define ID_CLIP_JAR 6
#define ID_CLIP_LAUNCHER 7
#define ID_CLIP_LICENSE 8
#define ID_APP_ICON 100

namespace {

const wchar_t* const kAppName = L"ADB Clipboard Sync";
const wchar_t* const kWindowClass = L"ADBClipSyncWindow";
const UINT WM_REFRESH = WM_APP + 1;
const UINT WM_SCAN_NOW = WM_APP + 2;
const UINT WM_MONITORING_CHANGED = WM_APP + 3;
const UINT WM_TRAYICON = WM_APP + 4;

std::wstring Utf8ToWide(const std::string& input) {
  if (input.empty()) return L"";
  int size = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, input.data(),
                                 static_cast<int>(input.size()), nullptr, 0);
  UINT codePage = CP_UTF8;
  DWORD flags = MB_ERR_INVALID_CHARS;
  if (size == 0) {
    codePage = CP_ACP;
    flags = 0;
    size = MultiByteToWideChar(codePage, flags, input.data(),
                               static_cast<int>(input.size()), nullptr, 0);
  }
  if (size <= 0) return L"";
  std::wstring result(static_cast<size_t>(size), L'\0');
  MultiByteToWideChar(codePage, flags, input.data(), static_cast<int>(input.size()),
                      result.data(), size);
  return result;
}

std::string WideToUtf8(const std::wstring& input) {
  if (input.empty()) return "";
  int size = WideCharToMultiByte(CP_UTF8, 0, input.data(), static_cast<int>(input.size()),
                                 nullptr, 0, nullptr, nullptr);
  if (size <= 0) return "";
  std::string result(static_cast<size_t>(size), '\0');
  WideCharToMultiByte(CP_UTF8, 0, input.data(), static_cast<int>(input.size()),
                      result.data(), size, nullptr, nullptr);
  return result;
}

std::string Trim(const std::string& value) {
  const size_t first = value.find_first_not_of(" \t\r\n");
  if (first == std::string::npos) return "";
  const size_t last = value.find_last_not_of(" \t\r\n");
  return value.substr(first, last - first + 1);
}

std::wstring JoinPath(const std::wstring& left, const std::wstring& right) {
  if (left.empty()) return right;
  if (left.back() == L'\\' || left.back() == L'/') return left + right;
  return left + L"\\" + right;
}

std::wstring GetLocalAppData() {
  wchar_t path[MAX_PATH] = {};
  if (SUCCEEDED(SHGetFolderPathW(nullptr, CSIDL_LOCAL_APPDATA, nullptr, 0, path))) {
    return path;
  }
  DWORD size = GetEnvironmentVariableW(L"LOCALAPPDATA", path, MAX_PATH);
  return size ? std::wstring(path, size) : L".";
}

bool CreateDirectoryRecursive(const std::wstring& path) {
  if (path.empty()) return false;
  if (CreateDirectoryW(path.c_str(), nullptr) || GetLastError() == ERROR_ALREADY_EXISTS) {
    return true;
  }
  const size_t slash = path.find_last_of(L"\\/");
  if (slash == std::wstring::npos || slash == 0) return false;
  if (!CreateDirectoryRecursive(path.substr(0, slash))) return false;
  return CreateDirectoryW(path.c_str(), nullptr) || GetLastError() == ERROR_ALREADY_EXISTS;
}

bool FileExists(const std::wstring& path) {
  DWORD attributes = GetFileAttributesW(path.c_str());
  return attributes != INVALID_FILE_ATTRIBUTES && !(attributes & FILE_ATTRIBUTE_DIRECTORY);
}

bool WriteFileBytes(const std::wstring& path, const void* data, DWORD size) {
  HANDLE file = CreateFileW(path.c_str(), GENERIC_WRITE, 0, nullptr, CREATE_ALWAYS,
                            FILE_ATTRIBUTE_NORMAL, nullptr);
  if (file == INVALID_HANDLE_VALUE) return false;
  DWORD written = 0;
  const bool ok = WriteFile(file, data, size, &written, nullptr) && written == size;
  CloseHandle(file);
  return ok;
}

struct ResourceFile {
  int id;
  const wchar_t* name;
};

const ResourceFile kResources[] = {
    {ID_ADB_EXE, L"adb.exe"},
    {ID_ADB_WIN_API, L"AdbWinApi.dll"},
    {ID_ADB_WIN_USB_API, L"AdbWinUsbApi.dll"},
    {ID_LIBWINPTHREAD, L"libwinpthread-1.dll"},
    {ID_ADB_NOTICE, L"NOTICE.txt"},
    {ID_CLIP_JAR, L"clip.jar"},
    {ID_CLIP_LAUNCHER, L"clip"},
    {ID_CLIP_LICENSE, L"CLIP-LICENSE.txt"},
};

bool ExtractResource(int id, const std::wstring& destination) {
  const HMODULE module = GetModuleHandleW(nullptr);
  HRSRC resource = FindResourceW(module, MAKEINTRESOURCEW(id), RT_RCDATA);
  if (!resource) return false;
  HGLOBAL loaded = LoadResource(module, resource);
  if (!loaded) return false;
  const void* data = LockResource(loaded);
  const DWORD size = SizeofResource(module, resource);
  if (!data || !size) return false;
  // Avoid rewriting a valid file on every launch.
  if (FileExists(destination)) {
    WIN32_FILE_ATTRIBUTE_DATA attributes = {};
    if (GetFileAttributesExW(destination.c_str(), GetFileExInfoStandard, &attributes) &&
        attributes.nFileSizeLow == size) {
      return true;
    }
  }
  return WriteFileBytes(destination, data, size);
}

std::wstring GetToolsDirectory() {
  return JoinPath(GetLocalAppData(), L"ADBClipSync\\tools");
}

bool EnsureEmbeddedFiles(std::wstring* error) {
  const std::wstring tools = GetToolsDirectory();
  if (!CreateDirectoryRecursive(tools)) {
    *error = L"Could not create the ADB tools folder.";
    return false;
  }
  for (const ResourceFile& resource : kResources) {
    if (!ExtractResource(resource.id, JoinPath(tools, resource.name))) {
      *error = L"Could not extract " + std::wstring(resource.name) +
               L". Windows error " + std::to_wstring(GetLastError()) + L".";
      return false;
    }
  }
  return true;
}

std::wstring QuoteWindowsArgument(const std::wstring& argument) {
  // CommandLineToArgvW-compatible quoting for the arguments used here.
  std::wstring result = L"\"";
  size_t backslashes = 0;
  for (wchar_t ch : argument) {
    if (ch == L'\\') {
      ++backslashes;
      continue;
    }
    if (ch == L'\"') {
      result.append(backslashes * 2 + 1, L'\\');
      result += L'\"';
    } else {
      result.append(backslashes, L'\\');
      result += ch;
    }
    backslashes = 0;
  }
  result.append(backslashes * 2, L'\\');
  result += L'\"';
  return result;
}

struct ProcessResult {
  bool started = false;
  bool timedOut = false;
  DWORD exitCode = 1;
  std::string output;
  std::string error;
};

std::wstring MakeTempFile(const wchar_t* prefix, DWORD* error) {
  // Do not depend on the user's TEMP environment variable. The per-user
  // ADBClipSync directory has already been proven writable by resource
  // extraction, so use a dedicated directory there instead.
  const std::wstring directory = JoinPath(GetToolsDirectory(), L"temp");
  if (!CreateDirectoryRecursive(directory)) {
    if (error) *error = GetLastError();
    return L"";
  }
  wchar_t path[MAX_PATH] = {};
  if (!GetTempFileNameW(directory.c_str(), prefix, 0, path)) {
    if (error) *error = GetLastError();
    return L"";
  }
  return path;
}

ProcessResult RunProcess(const std::wstring& application,
                         const std::vector<std::wstring>& arguments,
                         DWORD timeoutMs) {
  ProcessResult result;
  DWORD tempError = ERROR_SUCCESS;
  const std::wstring outPath = MakeTempFile(L"out", &tempError);
  const std::wstring errPath = outPath.empty() ? L"" : MakeTempFile(L"err", &tempError);
  if (outPath.empty() || errPath.empty()) {
    if (!outPath.empty()) DeleteFileW(outPath.c_str());
    if (!errPath.empty()) DeleteFileW(errPath.c_str());
    result.error = "Could not create temporary output files in " +
                   WideToUtf8(JoinPath(GetToolsDirectory(), L"temp")) +
                   " (Windows error " + std::to_string(tempError) + ").";
    return result;
  }

  SECURITY_ATTRIBUTES security = {};
  security.nLength = sizeof(security);
  security.bInheritHandle = TRUE;
  HANDLE outHandle = CreateFileW(outPath.c_str(), GENERIC_WRITE,
                                 FILE_SHARE_READ | FILE_SHARE_WRITE, &security,
                                 CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
  HANDLE errHandle = CreateFileW(errPath.c_str(), GENERIC_WRITE,
                                 FILE_SHARE_READ | FILE_SHARE_WRITE, &security,
                                 CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, nullptr);
  HANDLE inHandle = CreateFileW(L"NUL", GENERIC_READ,
                                FILE_SHARE_READ | FILE_SHARE_WRITE, &security,
                                OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
  if (outHandle == INVALID_HANDLE_VALUE || errHandle == INVALID_HANDLE_VALUE ||
      inHandle == INVALID_HANDLE_VALUE) {
    if (outHandle != INVALID_HANDLE_VALUE) CloseHandle(outHandle);
    if (errHandle != INVALID_HANDLE_VALUE) CloseHandle(errHandle);
    if (inHandle != INVALID_HANDLE_VALUE) CloseHandle(inHandle);
    DeleteFileW(outPath.c_str());
    DeleteFileW(errPath.c_str());
    result.error = "Could not open process output handles.";
    return result;
  }
  SetHandleInformation(outHandle, HANDLE_FLAG_INHERIT, HANDLE_FLAG_INHERIT);
  SetHandleInformation(errHandle, HANDLE_FLAG_INHERIT, HANDLE_FLAG_INHERIT);
  SetHandleInformation(inHandle, HANDLE_FLAG_INHERIT, HANDLE_FLAG_INHERIT);

  std::wstring commandLine = QuoteWindowsArgument(application);
  for (const std::wstring& argument : arguments) {
    commandLine += L" ";
    commandLine += QuoteWindowsArgument(argument);
  }
  STARTUPINFOW startup = {};
  startup.cb = sizeof(startup);
  startup.dwFlags = STARTF_USESTDHANDLES;
  startup.hStdInput = inHandle;
  startup.hStdOutput = outHandle;
  startup.hStdError = errHandle;
  PROCESS_INFORMATION process = {};
  const BOOL created = CreateProcessW(application.c_str(), commandLine.data(), nullptr,
                                      nullptr, TRUE, CREATE_NO_WINDOW, nullptr, nullptr,
                                      &startup, &process);
  CloseHandle(outHandle);
  CloseHandle(errHandle);
  CloseHandle(inHandle);
  if (!created) {
    DeleteFileW(outPath.c_str());
    DeleteFileW(errPath.c_str());
    result.error = "Could not start " + WideToUtf8(application) +
                   " (Windows error " + std::to_string(GetLastError()) + ").";
    return result;
  }
  result.started = true;
  const DWORD wait = WaitForSingleObject(process.hProcess, timeoutMs);
  if (wait == WAIT_TIMEOUT) {
    result.timedOut = true;
    TerminateProcess(process.hProcess, 1);
    WaitForSingleObject(process.hProcess, 1000);
  } else if (wait == WAIT_OBJECT_0) {
    GetExitCodeProcess(process.hProcess, &result.exitCode);
  } else {
    result.error = "Could not wait for the ADB process.";
    TerminateProcess(process.hProcess, 1);
  }
  CloseHandle(process.hThread);
  CloseHandle(process.hProcess);

  auto readFile = [](const std::wstring& path) -> std::string {
    HANDLE file = CreateFileW(path.c_str(), GENERIC_READ,
                              FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr,
                              OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
    if (file == INVALID_HANDLE_VALUE) return "";
    std::string data;
    char buffer[4096];
    for (;;) {
      DWORD count = 0;
      if (!ReadFile(file, buffer, sizeof(buffer), &count, nullptr) || count == 0) break;
      data.append(buffer, count);
      if (data.size() > 4 * 1024 * 1024) break;  // Bound memory use.
    }
    CloseHandle(file);
    return data;
  };
  result.output = readFile(outPath);
  result.error = readFile(errPath);
  DeleteFileW(outPath.c_str());
  DeleteFileW(errPath.c_str());
  return result;
}

std::wstring FindAdb(const std::wstring& configuredPath, std::wstring* error) {
  if (!configuredPath.empty() && FileExists(configuredPath)) return configuredPath;
  const std::wstring bundled = JoinPath(GetToolsDirectory(), L"adb.exe");
  if (FileExists(bundled)) return bundled;
  // A user may have Android SDK platform-tools installed already.
  const wchar_t* variables[] = {L"ANDROID_HOME", L"ANDROID_SDK_ROOT"};
  for (const wchar_t* variable : variables) {
    wchar_t root[MAX_PATH] = {};
    DWORD length = GetEnvironmentVariableW(variable, root, MAX_PATH);
    if (!length) continue;
    const std::wstring candidate = JoinPath(JoinPath(root, L"platform-tools"), L"adb.exe");
    if (FileExists(candidate)) return candidate;
  }
  *error = L"ADB was not found. Use Settings to select adb.exe.";
  return L"";
}

struct Device {
  std::wstring serial;
  std::wstring state;
  std::wstring model;
};

std::vector<Device> ParseDevices(const std::string& output) {
  std::vector<Device> devices;
  size_t start = 0;
  bool header = true;
  while (start <= output.size()) {
    const size_t end = output.find('\n', start);
    std::string line = output.substr(start, end == std::string::npos ? std::string::npos
                                                                     : end - start);
    start = end == std::string::npos ? output.size() + 1 : end + 1;
    line = Trim(line);
    if (line.empty()) continue;
    if (header) {
      header = false;
      continue;
    }
    const size_t tab = line.find('\t');
    const size_t space = line.find(' ');
    const size_t split = tab == std::string::npos ? space : tab;
    if (split == std::string::npos) continue;
    Device device;
    device.serial = Utf8ToWide(line.substr(0, split));
    size_t stateStart = split + 1;
    while (stateStart < line.size() && line[stateStart] == ' ') ++stateStart;
    size_t stateEnd = line.find_first_of(" \t", stateStart);
    device.state = Utf8ToWide(line.substr(stateStart, stateEnd - stateStart));
    if (device.state == L"device") devices.push_back(device);
  }
  return devices;
}

struct ClipboardReadResult {
  bool success = false;
  bool empty = false;
  bool helperFailed = false;
  std::wstring text;
  std::wstring error;
  std::wstring method;
};

// Decode the hex dump printed by Android's `service` command. The actual
// ClipData fields are parsed by the bounded reader in parcel_reader.h.
bool DecodeParcelBytes(const std::string& output, std::vector<uint8_t>* bytes,
                       std::wstring* error) {
  return adb_clip_parcel::DecodeServiceOutput(output, bytes, error);
}

std::string LowerAscii(std::string value) {
  std::transform(value.begin(), value.end(), value.begin(), [](unsigned char ch) {
    return static_cast<char>(std::tolower(ch));
  });
  return value;
}

bool IsAdbStartupDiagnostic(const std::string& error) {
  const std::string message = LowerAscii(Trim(error));
  if (message.empty()) return true;
  size_t start = 0;
  bool foundDiagnostic = false;
  while (start <= message.size()) {
    const size_t end = message.find('\n', start);
    const std::string line = Trim(message.substr(
        start, end == std::string::npos ? std::string::npos : end - start));
    start = end == std::string::npos ? message.size() + 1 : end + 1;
    if (line.empty()) continue;
    if (line.find("daemon started successfully") == std::string::npos &&
        line.find("daemon already running") == std::string::npos &&
        line.find("adb server version") == std::string::npos) return false;
    foundDiagnostic = true;
  }
  return foundDiagnostic;
}

bool LooksLikeHelperError(const std::string& output) {
  const std::string message = LowerAscii(Trim(output));
  const char* const exactMessages[] = {
      "unknown package", "permission denied", "securityexception", "not found",
      "no such file or directory", "failed to connect", "error"};
  for (const char* marker : exactMessages) {
    if (message == marker) return true;
  }
  // A helper exception is printed with a stack trace. Do not copy that trace,
  // or a one-line Java/Android error, as though it were clipboard text.
  return message.find("exception") != std::string::npos ||
         message.find("java.lang.") != std::string::npos ||
         message.find("android.os.") != std::string::npos ||
         output.find("\n\tat ") != std::string::npos ||
         output.find("\nat ") != std::string::npos;
}

ClipboardReadResult ReadWithHelper(const std::wstring& adb, const std::wstring& serial) {
  ClipboardReadResult result;
  const ProcessResult process = RunProcess(
      adb, {L"-s", serial, L"shell", L"/data/local/tmp/adb_clip_sync"}, 12000);
  if (!process.started || process.timedOut || process.exitCode != 0) {
    result.error = L"The on-device clipboard helper is unavailable or failed.";
    return result;
  }
  if (!IsAdbStartupDiagnostic(process.error) || LooksLikeHelperError(process.output)) {
    result.error = L"The on-device clipboard helper returned an error.";
    if (!process.error.empty()) result.error += L": " + Utf8ToWide(Trim(process.error));
    else if (!process.output.empty()) result.error += L": " + Utf8ToWide(Trim(process.output));
    return result;
  }
  std::wstring text = Utf8ToWide(process.output);
  // The helper uses println for compatibility with its original release.
  // Remove only the line ending added by that helper, not whitespace in text.
  if (!text.empty() && text.back() == L'\n') text.pop_back();
  if (!text.empty() && text.back() == L'\r') text.pop_back();
  result.success = true;
  result.empty = text.empty();
  result.text = text;
  result.method = L"helper";
  return result;
}

ClipboardReadResult ReadWithService(const std::wstring& adb, const std::wstring& serial,
                                    int sdk) {
  ClipboardReadResult result;
  if (sdk <= 0) {
    result.error = L"Could not determine the Android SDK version for the direct ADB fallback.";
    return result;
  }

  // Use the exact IClipboard signature for the device. These are read-only
  // transactions; never fall back to setPrimaryClip or an undocumented code.
  const std::vector<std::wstring> call =
      adb_clip_sync::MakeClipboardServiceCall(sdk);
  std::vector<std::wstring> arguments = {L"-s", serial, L"shell"};
  arguments.insert(arguments.end(), call.begin(), call.end());
  const ProcessResult process = RunProcess(adb, arguments, 10000);
  if (!process.started || process.timedOut) {
    result.error = L"ADB clipboard command timed out or could not start.";
    return result;
  }
  if (process.exitCode != 0) {
    result.error = L"ADB clipboard command failed";
    if (!process.error.empty()) result.error += L": " + Utf8ToWide(Trim(process.error));
    return result;
  }
  if (!IsAdbStartupDiagnostic(process.error)) {
    result.error = L"ADB clipboard command returned an error: " +
                   Utf8ToWide(Trim(process.error));
    return result;
  }

  std::vector<uint8_t> bytes;
  std::wstring decodeError;
  const std::string combined = process.output + "\n" + process.error;
  if (!DecodeParcelBytes(combined, &bytes, &decodeError)) {
    result.error = decodeError;
    if (!process.error.empty()) {
      result.error += L" " + Utf8ToWide(Trim(process.error));
    }
    return result;
  }
  adb_clip_parcel::ReadResult parsed =
      adb_clip_parcel::ParseClipboardResponse(bytes, sdk);
  result.success = parsed.success;
  result.empty = parsed.empty;
  result.text = parsed.text;
  result.error = parsed.error;
  result.method = L"ADB service";
  if (!result.success && result.error.empty()) {
    result.error = L"ADB returned an unreadable clipboard response.";
  }
  return result;
}

int GetSdkVersion(const std::wstring& adb, const std::wstring& serial) {
  const ProcessResult process = RunProcess(
      adb, {L"-s", serial, L"shell", L"getprop", L"ro.build.version.sdk"}, 5000);
  if (!process.started || process.exitCode != 0) return 0;
  const std::string value = Trim(process.output);
  if (value.empty()) return 0;
  try {
    return std::stoi(value);
  } catch (...) {
    return 0;
  }
}

bool InstallHelper(const std::wstring& adb, const std::wstring& serial,
                   std::wstring* error) {
  const std::wstring tools = GetToolsDirectory();
  const ProcessResult pushJar = RunProcess(
      adb, {L"-s", serial, L"push", JoinPath(tools, L"clip.jar"),
            L"/data/local/tmp/clip.jar"}, 15000);
  if (!pushJar.started || pushJar.exitCode != 0) {
    *error = L"Could not push the clipboard helper to the device.";
    return false;
  }
  const ProcessResult pushLauncher = RunProcess(
      adb, {L"-s", serial, L"push", JoinPath(tools, L"clip"),
            L"/data/local/tmp/adb_clip_sync"}, 10000);
  if (!pushLauncher.started || pushLauncher.exitCode != 0) {
    *error = L"Could not install the clipboard helper launcher.";
    return false;
  }
  const ProcessResult chmod = RunProcess(
      adb, {L"-s", serial, L"shell", L"chmod", L"755",
            L"/data/local/tmp/adb_clip_sync"}, 5000);
  if (!chmod.started || chmod.exitCode != 0) {
    *error = L"Could not make the clipboard helper executable.";
    return false;
  }
  return true;
}

ClipboardReadResult ReadDeviceClipboard(const std::wstring& adb, const std::wstring& serial,
                                        bool installHelper, std::wstring* helperError) {
  if (installHelper) {
    std::wstring ignored;
    if (!InstallHelper(adb, serial, &ignored) && helperError) *helperError = ignored;
  }
  ClipboardReadResult helper = ReadWithHelper(adb, serial);
  if (helper.success) return helper;
  const int sdk = GetSdkVersion(adb, serial);
  ClipboardReadResult direct = ReadWithService(adb, serial, sdk);
  direct.helperFailed = true;
  if (direct.success) return direct;
  std::wstring helperFailure = helper.error;
  if (helperError && !helperError->empty()) {
    if (helperFailure.empty()) helperFailure = *helperError;
    else helperFailure = *helperError + L"; " + helperFailure;
  }
  if (!helperFailure.empty()) {
    direct.error = L"Helper: " + helperFailure + L"; Direct ADB: " + direct.error;
  }
  return direct;
}

bool SetWindowsClipboard(const std::wstring& text) {
  // Prepare the new value before touching the existing clipboard. A failed
  // allocation or lock must not erase the user's current Windows clipboard.
  const size_t bytes = (text.size() + 1) * sizeof(wchar_t);
  HGLOBAL memory = GlobalAlloc(GMEM_MOVEABLE, bytes);
  if (!memory) return false;
  wchar_t* destination = static_cast<wchar_t*>(GlobalLock(memory));
  if (!destination) {
    GlobalFree(memory);
    return false;
  }
  std::copy(text.begin(), text.end(), destination);
  destination[text.size()] = L'\0';
  GlobalUnlock(memory);

  if (!OpenClipboard(nullptr)) {
    GlobalFree(memory);
    return false;
  }
  if (!EmptyClipboard()) {
    GlobalFree(memory);
    CloseClipboard();
    return false;
  }
  if (!SetClipboardData(CF_UNICODETEXT, memory)) {
    GlobalFree(memory);
    CloseClipboard();
    return false;
  }
  CloseClipboard();
  return true;
}

struct DeviceStatus {
  std::wstring serial;
  std::wstring state = L"Waiting";
  std::wstring detail;
  std::wstring lastText;
  bool hasLastText = false;
  bool lastReadEmpty = false;
  bool helperFailed = false;
  int sdk = 0;
};

struct LogEntry {
  std::wstring time;
  std::wstring message;
};

struct Settings {
  std::wstring adbPath;
  int intervalMs = 2000;
  bool autoStart = false;
  bool installHelper = true;
};

Settings LoadSettings() {
  Settings settings;
  const std::wstring file = JoinPath(GetLocalAppData(), L"ADBClipSync\\settings.ini");
  wchar_t buffer[MAX_PATH] = {};
  DWORD length = GetPrivateProfileStringW(L"General", L"ADBPath", L"", buffer, MAX_PATH,
                                          file.c_str());
  settings.adbPath.assign(buffer, length);
  settings.intervalMs = GetPrivateProfileIntW(L"General", L"IntervalMs", 2000, file.c_str());
  settings.intervalMs = std::max(500, std::min(30000, settings.intervalMs));
  settings.autoStart = GetPrivateProfileIntW(L"General", L"AutoStart", 0, file.c_str()) != 0;
  settings.installHelper = GetPrivateProfileIntW(L"General", L"InstallHelper", 1, file.c_str()) != 0;
  return settings;
}

void SaveSettings(const Settings& settings) {
  const std::wstring directory = JoinPath(GetLocalAppData(), L"ADBClipSync");
  CreateDirectoryRecursive(directory);
  const std::wstring file = JoinPath(directory, L"settings.ini");
  WritePrivateProfileStringW(L"General", L"ADBPath", settings.adbPath.c_str(), file.c_str());
  WritePrivateProfileStringW(L"General", L"IntervalMs",
                             std::to_wstring(settings.intervalMs).c_str(), file.c_str());
  WritePrivateProfileStringW(L"General", L"AutoStart", settings.autoStart ? L"1" : L"0",
                             file.c_str());
  WritePrivateProfileStringW(L"General", L"InstallHelper", settings.installHelper ? L"1" : L"0",
                             file.c_str());
}

bool SetAutoStart(bool enabled, std::wstring* error) {
  HKEY key = nullptr;
  const LONG opened = RegCreateKeyExW(
      HKEY_CURRENT_USER, L"Software\\Microsoft\\Windows\\CurrentVersion\\Run", 0,
      nullptr, REG_OPTION_NON_VOLATILE, KEY_SET_VALUE, nullptr, &key, nullptr);
  if (opened != ERROR_SUCCESS) {
    *error = L"Could not open the Windows startup registry key.";
    return false;
  }
  bool ok = true;
  if (enabled) {
    wchar_t path[MAX_PATH] = {};
    const DWORD length = GetModuleFileNameW(nullptr, path, MAX_PATH);
    if (!length || length == MAX_PATH) {
      *error = L"Could not determine the application path for startup.";
      ok = false;
    } else {
      const std::wstring command = L"\"" + std::wstring(path, length) + L"\"";
      const LONG written = RegSetValueExW(
          key, L"ADBClipSync", 0, REG_SZ,
          reinterpret_cast<const BYTE*>(command.c_str()),
          static_cast<DWORD>((command.size() + 1) * sizeof(wchar_t)));
      if (written != ERROR_SUCCESS) {
        *error = L"Could not register the Windows startup entry.";
        ok = false;
      }
    }
  } else {
    const LONG removed = RegDeleteValueW(key, L"ADBClipSync");
    if (removed != ERROR_SUCCESS && removed != ERROR_FILE_NOT_FOUND) {
      *error = L"Could not remove the Windows startup entry.";
      ok = false;
    }
  }
  RegCloseKey(key);
  return ok;
}

struct SharedState {
  std::mutex mutex;
  std::condition_variable condition;
  bool stop = false;
  bool running = false;
  bool scanRequested = true;
  Settings settings;
  std::vector<DeviceStatus> devices;
  std::vector<LogEntry> logs;
  std::vector<std::wstring> copyNotifications;
  std::wstring adbError;
};

SharedState g_state;
HWND g_window = nullptr;
HANDLE g_deviceNotification = nullptr;
std::thread g_worker;
std::atomic<bool> g_closing{false};

const COLORREF kWindowColor = RGB(15, 23, 42);
const COLORREF kPanelColor = RGB(30, 41, 59);
const COLORREF kButtonColor = RGB(51, 65, 85);
const COLORREF kEditColor = RGB(15, 23, 42);
const COLORREF kTextColor = RGB(226, 232, 240);
const COLORREF kMutedTextColor = RGB(148, 163, 184);

HBRUSH g_windowBrush = nullptr;
HBRUSH g_panelBrush = nullptr;
HBRUSH g_buttonBrush = nullptr;
HBRUSH g_editBrush = nullptr;
HFONT g_uiFont = nullptr;
HFONT g_titleFont = nullptr;
HICON g_appIcon = nullptr;
std::atomic<bool> g_trayIconAdded{false};

void CopyNotifyText(wchar_t* destination, size_t count, const std::wstring& text) {
  if (!count) return;
  const size_t length = std::min(text.size(), count - 1);
  std::copy(text.begin(), text.begin() + length, destination);
  destination[length] = L'\0';
}

LRESULT HandleDarkTheme(UINT message, WPARAM wParam, bool* handled) {
  *handled = true;
  HDC dc = reinterpret_cast<HDC>(wParam);
  switch (message) {
    case WM_CTLCOLORSTATIC:
    case WM_CTLCOLORDLG:
      SetTextColor(dc, kTextColor);
      SetBkColor(dc, kWindowColor);
      return reinterpret_cast<LRESULT>(g_windowBrush);
    case WM_CTLCOLORLISTBOX:
      SetTextColor(dc, kTextColor);
      SetBkColor(dc, kPanelColor);
      return reinterpret_cast<LRESULT>(g_panelBrush);
    case WM_CTLCOLOREDIT:
      SetTextColor(dc, kTextColor);
      SetBkColor(dc, kEditColor);
      return reinterpret_cast<LRESULT>(g_editBrush);
    case WM_CTLCOLORBTN:
      SetTextColor(dc, kTextColor);
      SetBkColor(dc, kButtonColor);
      return reinterpret_cast<LRESULT>(g_buttonBrush);
    case WM_CTLCOLORSCROLLBAR:
      SetTextColor(dc, kMutedTextColor);
      SetBkColor(dc, kPanelColor);
      return reinterpret_cast<LRESULT>(g_panelBrush);
    default:
      *handled = false;
      return 0;
  }
}

void RegisterTrayIcon(HWND window) {
  NOTIFYICONDATAW nid = {};
  nid.cbSize = sizeof(nid);
  nid.hWnd = window;
  nid.uID = 1;
  nid.uFlags = NIF_MESSAGE | NIF_ICON | NIF_TIP;
  nid.uCallbackMessage = WM_TRAYICON;
  nid.hIcon = g_appIcon;
  CopyNotifyText(nid.szTip, sizeof(nid.szTip) / sizeof(nid.szTip[0]), kAppName);
  g_trayIconAdded.store(Shell_NotifyIconW(NIM_ADD, &nid) != FALSE);
}

void RemoveTrayIcon() {
  if (!g_trayIconAdded.exchange(false) || !g_window) return;
  NOTIFYICONDATAW nid = {};
  nid.cbSize = sizeof(nid);
  nid.hWnd = g_window;
  nid.uID = 1;
  Shell_NotifyIconW(NIM_DELETE, &nid);
}

void NotifyClipboardCopied(const std::wstring& serial) {
  if (!g_trayIconAdded.load() || !g_window || g_closing.load()) return;
  NOTIFYICONDATAW nid = {};
  nid.cbSize = sizeof(nid);
  nid.hWnd = g_window;
  nid.uID = 1;
  nid.uFlags = NIF_INFO;
  nid.dwInfoFlags = NIIF_INFO;
  CopyNotifyText(nid.szInfoTitle, sizeof(nid.szInfoTitle) / sizeof(nid.szInfoTitle[0]), kAppName);
  CopyNotifyText(nid.szInfo, sizeof(nid.szInfo) / sizeof(nid.szInfo[0]),
                 L"Clipboard copied from " + serial);
  Shell_NotifyIconW(NIM_MODIFY, &nid);
}

void InitializeTheme(HINSTANCE instance) {
  g_appIcon = LoadIconW(instance, MAKEINTRESOURCEW(ID_APP_ICON));
  if (!g_appIcon) g_appIcon = LoadIconW(nullptr, IDI_APPLICATION);
  g_windowBrush = CreateSolidBrush(kWindowColor);
  g_panelBrush = CreateSolidBrush(kPanelColor);
  g_buttonBrush = CreateSolidBrush(kButtonColor);
  g_editBrush = CreateSolidBrush(kEditColor);
  g_uiFont = CreateFontW(-14, 0, 0, 0, FW_NORMAL, FALSE, FALSE, FALSE,
                         DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS,
                         DEFAULT_QUALITY, DEFAULT_PITCH | FF_DONTCARE, L"Segoe UI");
  g_titleFont = CreateFontW(-20, 0, 0, 0, FW_SEMIBOLD, FALSE, FALSE, FALSE,
                            DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS,
                            DEFAULT_QUALITY, DEFAULT_PITCH | FF_DONTCARE, L"Segoe UI");
}

void CleanupTheme() {
  if (g_windowBrush) DeleteObject(g_windowBrush);
  if (g_panelBrush) DeleteObject(g_panelBrush);
  if (g_buttonBrush) DeleteObject(g_buttonBrush);
  if (g_editBrush) DeleteObject(g_editBrush);
  if (g_uiFont) DeleteObject(g_uiFont);
  if (g_titleFont) DeleteObject(g_titleFont);
  g_windowBrush = g_panelBrush = g_buttonBrush = g_editBrush = nullptr;
  g_uiFont = g_titleFont = nullptr;
}

BOOL CALLBACK SetChildFont(HWND child, LPARAM) {
  if (g_uiFont) SendMessageW(child, WM_SETFONT, reinterpret_cast<WPARAM>(g_uiFont), TRUE);
  return TRUE;
}

void ApplyDialogTheme(HWND dialog) {
  if (g_uiFont) SendMessageW(dialog, WM_SETFONT, reinterpret_cast<WPARAM>(g_uiFont), TRUE);
  EnumChildWindows(dialog, SetChildFont, 0);
}

void DrawDarkButton(const DRAWITEMSTRUCT* item) {
  if (!item) return;
  HDC dc = item->hDC;
  RECT rect = item->rcItem;
  const bool disabled = (item->itemState & ODS_DISABLED) != 0;
  const bool selected = (item->itemState & ODS_SELECTED) != 0;
  FillRect(dc, &rect, selected ? g_editBrush : g_buttonBrush);
  HBRUSH border = CreateSolidBrush(disabled ? kMutedTextColor : RGB(100, 116, 139));
  FrameRect(dc, &rect, border);
  DeleteObject(border);

  wchar_t text[256] = {};
  GetWindowTextW(item->hwndItem, text, 256);
  SetBkMode(dc, TRANSPARENT);
  SetTextColor(dc, disabled ? kMutedTextColor : kTextColor);
  HFONT font = g_uiFont ? g_uiFont : static_cast<HFONT>(GetStockObject(DEFAULT_GUI_FONT));
  HFONT previousFont = static_cast<HFONT>(SelectObject(dc, font));
  RECT textRect = rect;
  InflateRect(&textRect, -4, -2);
  DrawTextW(dc, text, -1, &textRect,
            DT_CENTER | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS);
  SelectObject(dc, previousFont);
  if ((item->itemState & ODS_FOCUS) != 0) DrawFocusRect(dc, &rect);
}

std::wstring CurrentTime() {
  const auto now = std::chrono::system_clock::now();
  const std::time_t time = std::chrono::system_clock::to_time_t(now);
  std::tm local = {};
  localtime_s(&local, &time);
  wchar_t buffer[32] = {};
  std::wcsftime(buffer, 32, L"%H:%M:%S", &local);
  return buffer;
}

void AddLogLocked(const std::wstring& message) {
  g_state.logs.push_back({CurrentTime(), message});
  if (g_state.logs.size() > 300) g_state.logs.erase(g_state.logs.begin());
}

void PostRefresh() {
  if (g_window && !g_closing.load()) PostMessageW(g_window, WM_REFRESH, 0, 0);
}

void RequestScan() {
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    g_state.scanRequested = true;
  }
  g_state.condition.notify_one();
}

void SetMonitoring(bool running) {
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    g_state.running = running;
    g_state.scanRequested = true;
    if (running) AddLogLocked(L"Monitoring started. USB devices are rescanned automatically.");
    else AddLogLocked(L"Monitoring stopped.");
  }
  g_state.condition.notify_one();
  if (g_window) PostMessageW(g_window, WM_MONITORING_CHANGED, running ? 1 : 0, 0);
}

void WorkerMain() {
  std::unique_lock<std::mutex> lock(g_state.mutex);
  while (!g_state.stop) {
    g_state.condition.wait(lock, [] { return g_state.stop || g_state.scanRequested; });
    if (g_state.stop) break;
    if (!g_state.running) {
      g_state.scanRequested = false;
      continue;
    }
    g_state.scanRequested = false;
    const Settings settings = g_state.settings;
    lock.unlock();

    std::wstring adbError;
    const std::wstring adb = FindAdb(settings.adbPath, &adbError);
    std::vector<DeviceStatus> nextDevices;
    if (adb.empty()) {
      {
        std::lock_guard<std::mutex> stateLock(g_state.mutex);
        g_state.devices.clear();
        g_state.adbError = adbError;
        AddLogLocked(adbError);
      }
      PostRefresh();
    } else {
      const ProcessResult devicesProcess = RunProcess(adb, {L"devices", L"-l"}, 6000);
      if (!devicesProcess.started || devicesProcess.exitCode != 0 || devicesProcess.timedOut) {
        const std::wstring error = L"Could not query ADB devices: " +
                                   Utf8ToWide(Trim(devicesProcess.error.empty()
                                                       ? devicesProcess.output
                                                       : devicesProcess.error));
        std::lock_guard<std::mutex> stateLock(g_state.mutex);
        g_state.adbError = error;
        AddLogLocked(error);
      } else {
        const std::vector<Device> connected = ParseDevices(devicesProcess.output);
        std::map<std::wstring, DeviceStatus> previous;
        {
          std::lock_guard<std::mutex> stateLock(g_state.mutex);
          for (const DeviceStatus& device : g_state.devices) previous[device.serial] = device;
          g_state.adbError.clear();
        }
        for (const Device& device : connected) {
          DeviceStatus status;
          const auto old = previous.find(device.serial);
          if (old != previous.end()) status = old->second;
          status.serial = device.serial;
          status.state = L"Reading";
          nextDevices.push_back(status);
        }
        // Publish the device list immediately, then fill in clipboard results.
        {
          std::lock_guard<std::mutex> stateLock(g_state.mutex);
          g_state.devices = nextDevices;
        }
        PostRefresh();

        for (size_t i = 0; i < connected.size(); ++i) {
          if (g_closing.load()) break;
          const Device& device = connected[i];
          DeviceStatus status = nextDevices[i];
          const auto old = previous.find(device.serial);
          const bool isNew = old == previous.end();
          const bool retryHelper = settings.installHelper &&
              (isNew || (old != previous.end() &&
                         (old->second.state == L"Blocked / error" || old->second.helperFailed)));
          const int sdk = GetSdkVersion(adb, device.serial);
          status.sdk = sdk;
          std::wstring helperError;
          ClipboardReadResult read = ReadDeviceClipboard(adb, device.serial,
                                                          retryHelper, &helperError);
          status.helperFailed = read.helperFailed;
          if (read.success) {
            status.detail = read.empty ? L"Empty clipboard" : L"Read successfully";
            if (read.empty) {
              status.state = L"Online";
              // Remember the transition so text copied again after an empty
              // clip is recognized as new. Never clear the Windows clipboard.
              status.lastReadEmpty = true;
            } else if (isNew || !status.hasLastText || status.lastText != read.text ||
                       status.lastReadEmpty) {
              if (SetWindowsClipboard(read.text)) {
                status.lastText = read.text;
                status.hasLastText = true;
                status.lastReadEmpty = false;
                status.state = L"Copied to Windows";
                status.detail = L"Clipboard updated";
                {
                  std::lock_guard<std::mutex> stateLock(g_state.mutex);
                  AddLogLocked(L"Copied clipboard from " + device.serial + L" to Windows.");
                  // Queue the alert for the UI thread. It is added only after
                  // SetWindowsClipboard has succeeded with non-empty text.
                  g_state.copyNotifications.push_back(device.serial);
                }
              } else {
                status.state = L"Clipboard error";
                status.detail = L"Windows rejected the clipboard.";
                status.hasLastText = false;
              }
            } else {
              status.state = L"Online";
              status.lastText = read.text;
              status.hasLastText = true;
              status.lastReadEmpty = false;
            }
          } else {
            status.state = L"Blocked / error";
            status.detail = read.error.empty() ? L"Clipboard access failed" : read.error;
            // A failed read says nothing about the last known clip. Keep that
            // value so a transient error cannot make stale text look new.
            std::lock_guard<std::mutex> stateLock(g_state.mutex);
            AddLogLocked(device.serial + L": " + status.detail);
          }
          nextDevices[i] = status;
          {
            std::lock_guard<std::mutex> stateLock(g_state.mutex);
            g_state.devices = nextDevices;
          }
          PostRefresh();
        }
      }
    }
    lock.lock();
    if (g_state.stop) break;
    // Wait for the configured interval, but wake immediately for USB/device
    // change notifications or a manual scan request.
    g_state.condition.wait_for(lock, std::chrono::milliseconds(settings.intervalMs), [] {
      return g_state.stop || g_state.scanRequested || !g_state.running;
    });
    // A timeout is the normal polling trigger. Arm the next pass explicitly;
    // otherwise the top-level wait would sleep forever after the first scan.
    if (!g_state.stop && g_state.running) g_state.scanRequested = true;
  }
}

void RefreshWindow() {
  if (!g_window) return;
  std::vector<DeviceStatus> devices;
  std::vector<LogEntry> logs;
  std::vector<std::wstring> copyNotifications;
  std::wstring adbError;
  bool running = false;
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    devices = g_state.devices;
    logs = g_state.logs;
    copyNotifications = g_state.copyNotifications;
    g_state.copyNotifications.clear();
    adbError = g_state.adbError;
    running = g_state.running;
  }
  const HWND list = GetDlgItem(g_window, 101);
  const HWND log = GetDlgItem(g_window, 102);
  const HWND status = GetDlgItem(g_window, 103);
  SendMessageW(list, WM_SETREDRAW, FALSE, 0);
  const int count = static_cast<int>(SendMessageW(list, LB_GETCOUNT, 0, 0));
  for (int i = count - 1; i >= 0; --i) SendMessageW(list, LB_DELETESTRING, i, 0);
  for (const DeviceStatus& device : devices) {
    std::wstring line = device.serial + L"  |  " + device.state;
    if (!device.detail.empty()) line += L"  |  " + device.detail;
    if (device.hasLastText && !device.lastReadEmpty && !device.lastText.empty()) {
      std::wstring preview = device.lastText;
      std::replace(preview.begin(), preview.end(), L'\n', L' ');
      std::replace(preview.begin(), preview.end(), L'\r', L' ');
      if (preview.size() > 80) preview = preview.substr(0, 80) + L"...";
      line += L"  |  " + preview;
    }
    SendMessageW(list, LB_ADDSTRING, 0, reinterpret_cast<LPARAM>(line.c_str()));
  }
  SendMessageW(list, WM_SETREDRAW, TRUE, 0);
  InvalidateRect(list, nullptr, TRUE);

  SendMessageW(log, WM_SETREDRAW, FALSE, 0);
  const int logCount = static_cast<int>(SendMessageW(log, LB_GETCOUNT, 0, 0));
  for (int i = logCount - 1; i >= 0; --i) SendMessageW(log, LB_DELETESTRING, i, 0);
  for (const LogEntry& entry : logs) {
    const std::wstring line = L"[" + entry.time + L"] " + entry.message;
    SendMessageW(log, LB_ADDSTRING, 0, reinterpret_cast<LPARAM>(line.c_str()));
  }
  SendMessageW(log, LB_SETCURSEL, logs.empty() ? 0 : logs.size() - 1, 0);
  SendMessageW(log, WM_SETREDRAW, TRUE, 0);
  InvalidateRect(log, nullptr, TRUE);

  std::wstring statusText = running ? L"Monitoring: ON" : L"Monitoring: OFF";
  if (!adbError.empty()) statusText += L"  |  " + adbError;
  else if (devices.empty()) statusText += L"  |  No online ADB devices";
  else statusText += L"  |  " + std::to_wstring(devices.size()) + L" device(s)";
  SetWindowTextW(status, statusText.c_str());
  HWND toggle = GetDlgItem(g_window, 104);
  SetWindowTextW(toggle, running ? L"Stop" : L"Start");
  InvalidateRect(toggle, nullptr, TRUE);

  // Shell notifications are issued from the UI thread, after the successful
  // clipboard update has been recorded by the worker.
  for (const std::wstring& serial : copyNotifications) NotifyClipboardCopied(serial);
}

INT_PTR CALLBACK SettingsDialogProc(HWND dialog, UINT message, WPARAM wParam, LPARAM lParam) {
  bool themeHandled = false;
  const LRESULT themeResult = HandleDarkTheme(message, wParam, &themeHandled);
  if (themeHandled) return themeResult;
  switch (message) {
    case WM_INITDIALOG: {
      ApplyDialogTheme(dialog);
      SendMessageW(dialog, DM_SETDEFID, IDOK, 0);
      if (g_appIcon) {
        SendMessageW(dialog, WM_SETICON, ICON_BIG, reinterpret_cast<LPARAM>(g_appIcon));
        SendMessageW(dialog, WM_SETICON, ICON_SMALL, reinterpret_cast<LPARAM>(g_appIcon));
      }
      const Settings settings = LoadSettings();
      SetWindowTextW(GetDlgItem(dialog, 201), settings.adbPath.c_str());
      SetWindowTextW(GetDlgItem(dialog, 202), std::to_wstring(settings.intervalMs).c_str());
      CheckDlgButton(dialog, 203, settings.autoStart ? BST_CHECKED : BST_UNCHECKED);
      CheckDlgButton(dialog, 204, settings.installHelper ? BST_CHECKED : BST_UNCHECKED);
      return TRUE;
    }
    case WM_DRAWITEM: {
      const DRAWITEMSTRUCT* item = reinterpret_cast<DRAWITEMSTRUCT*>(lParam);
      if (item && item->CtlType == ODT_BUTTON) {
        DrawDarkButton(item);
        return TRUE;
      }
      break;
    }
    case WM_COMMAND:
      if (LOWORD(wParam) == IDOK) {
        Settings settings;
        wchar_t buffer[1024] = {};
        GetWindowTextW(GetDlgItem(dialog, 201), buffer, 1024);
        settings.adbPath = buffer;
        GetWindowTextW(GetDlgItem(dialog, 202), buffer, 1024);
        try {
          settings.intervalMs = std::max(500, std::min(30000, std::stoi(buffer)));
        } catch (...) {
          settings.intervalMs = 2000;
        }
        settings.autoStart = IsDlgButtonChecked(dialog, 203) == BST_CHECKED;
        settings.installHelper = IsDlgButtonChecked(dialog, 204) == BST_CHECKED;
        SaveSettings(settings);
        std::wstring startupError;
        if (!SetAutoStart(settings.autoStart, &startupError)) {
          MessageBoxW(dialog, startupError.c_str(), kAppName, MB_ICONWARNING);
        }
        {
          std::lock_guard<std::mutex> lock(g_state.mutex);
          g_state.settings = settings;
          g_state.scanRequested = true;
        }
        g_state.condition.notify_one();
        EndDialog(dialog, IDOK);
        return TRUE;
      }
      if (LOWORD(wParam) == IDCANCEL) {
        EndDialog(dialog, IDCANCEL);
        return TRUE;
      }
      if (LOWORD(wParam) == 205) {  // Browse for adb.exe
        wchar_t file[MAX_PATH] = {};
        OPENFILENAMEW dialogFile = {};
        dialogFile.lStructSize = sizeof(dialogFile);
        dialogFile.hwndOwner = dialog;
        dialogFile.lpstrFilter = L"ADB executable\0adb.exe\0All files\0*.*\0";
        dialogFile.lpstrFile = file;
        dialogFile.nMaxFile = MAX_PATH;
        dialogFile.Flags = OFN_FILEMUSTEXIST | OFN_PATHMUSTEXIST;
        dialogFile.lpstrDefExt = L"exe";
        if (GetOpenFileNameW(&dialogFile)) {
          SetWindowTextW(GetDlgItem(dialog, 201), file);
        }
        return TRUE;
      }
      break;
  }
  return FALSE;
}

void CreateControls(HWND window) {
  const HFONT font = g_uiFont ? g_uiFont : static_cast<HFONT>(GetStockObject(DEFAULT_GUI_FONT));
  auto label = [&](int id, int x, int y, int width, const wchar_t* text) {
    HWND control = CreateWindowW(L"STATIC", text, WS_CHILD | WS_VISIBLE,
                                 x, y, width, 22, window, reinterpret_cast<HMENU>(id),
                                 nullptr, nullptr);
    SendMessageW(control, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
  };
  auto button = [&](int id, int x, int y, int width, const wchar_t* text) {
    HWND control = CreateWindowW(L"BUTTON", text, WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_OWNERDRAW,
                                 x, y, width, 32, window, reinterpret_cast<HMENU>(id),
                                 nullptr, nullptr);
    SendMessageW(control, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
  };

  HWND iconControl = CreateWindowW(L"STATIC", L"", WS_CHILD | WS_VISIBLE | SS_ICON,
                                   16, 8, 32, 32, window, nullptr, nullptr, nullptr);
  if (g_appIcon) SendMessageW(iconControl, STM_SETICON, reinterpret_cast<WPARAM>(g_appIcon), 0);
  label(109, 56, 12, 500, L"ADB Clipboard Sync");
  if (g_titleFont) {
    SendMessageW(GetDlgItem(window, 109), WM_SETFONT,
                 reinterpret_cast<WPARAM>(g_titleFont), TRUE);
  }
  label(105, 16, 38, 600, L"Connected ADB devices  |  Auto-detect: ON");
  HWND list = CreateWindowW(L"LISTBOX", L"",
                            WS_CHILD | WS_VISIBLE | WS_VSCROLL | WS_BORDER | LBS_NOTIFY | LBS_HASSTRINGS,
                            16, 64, 752, 166, window, reinterpret_cast<HMENU>(101), nullptr, nullptr);
  SendMessageW(list, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
  button(104, 16, 244, 110, L"Start");
  button(106, 136, 244, 110, L"Sync now");
  button(107, 256, 244, 110, L"Settings");
  label(103, 380, 248, 390, L"Monitoring: OFF");
  label(108, 16, 292, 500, L"Activity log");
  HWND log = CreateWindowW(L"LISTBOX", L"",
                           WS_CHILD | WS_VISIBLE | WS_VSCROLL | WS_BORDER | LBS_NOTIFY | LBS_HASSTRINGS,
                           16, 318, 752, 190, window, reinterpret_cast<HMENU>(102), nullptr, nullptr);
  SendMessageW(log, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
}

LRESULT CALLBACK WindowProc(HWND window, UINT message, WPARAM wParam, LPARAM lParam) {
  bool themeHandled = false;
  const LRESULT themeResult = HandleDarkTheme(message, wParam, &themeHandled);
  if (themeHandled) return themeResult;
  switch (message) {
    case WM_CREATE: {
      g_window = window;
      RegisterTrayIcon(window);
      CreateControls(window);
      InitCommonControls();
      std::wstring setupError;
      if (EnsureEmbeddedFiles(&setupError)) {
        std::lock_guard<std::mutex> lock(g_state.mutex);
        AddLogLocked(L"Bundled ADB and clipboard helper files are ready.");
      } else {
        std::lock_guard<std::mutex> lock(g_state.mutex);
        AddLogLocked(setupError);
      }
      // Register for USB arrival/removal notifications. Polling remains a
      // fallback for devices that only appear after USB debugging is enabled.
      static const GUID usbDeviceInterface = {0xA5DCBF10, 0x6530, 0x11D2,
                                               {0x90, 0x1F, 0x00, 0xC0, 0x4F, 0xB9, 0x51, 0xED}};
      DEV_BROADCAST_DEVICEINTERFACE_W filter = {};
      filter.dbcc_size = sizeof(filter);
      filter.dbcc_devicetype = DBT_DEVTYP_DEVICEINTERFACE;
      filter.dbcc_classguid = usbDeviceInterface;
      g_deviceNotification = RegisterDeviceNotificationW(window, &filter,
                                                          DEVICE_NOTIFY_WINDOW_HANDLE);
      {
        std::lock_guard<std::mutex> lock(g_state.mutex);
        g_state.settings = LoadSettings();
        g_state.running = true;
        AddLogLocked(L"Application started. Enable USB debugging and authorize the computer on each phone.");
      }
      if (!g_worker.joinable()) g_worker = std::thread(WorkerMain);
      SetMonitoring(true);
      return 0;
    }
    case WM_COMMAND:
      switch (LOWORD(wParam)) {
        case 104: {  // Start / Stop
          bool running = false;
          {
            std::lock_guard<std::mutex> lock(g_state.mutex);
            running = g_state.running;
          }
          SetMonitoring(!running);
          return 0;
        }
        case 106:  // Sync now
          RequestScan();
          return 0;
        case 107:  // Settings
          DialogBoxParamW(GetModuleHandleW(nullptr), MAKEINTRESOURCEW(200), window,
                          SettingsDialogProc, 0);
          return 0;
      }
      break;
    case WM_REFRESH:
      RefreshWindow();
      return 0;
    case WM_MONITORING_CHANGED:
      RefreshWindow();
      return 0;
    case WM_SCAN_NOW:
      RequestScan();
      return 0;
    case WM_DRAWITEM: {
      const DRAWITEMSTRUCT* item = reinterpret_cast<DRAWITEMSTRUCT*>(lParam);
      if (item && item->CtlType == ODT_BUTTON) {
        DrawDarkButton(item);
        return TRUE;
      }
      break;
    }
    case WM_DEVICECHANGE:
      if (wParam == DBT_DEVICEARRIVAL || wParam == DBT_DEVICEREMOVECOMPLETE) RequestScan();
      return 0;
    case WM_TRAYICON:
      if (lParam == WM_LBUTTONDBLCLK) {
        ShowWindow(window, SW_RESTORE);
        SetForegroundWindow(window);
      }
      return 0;
    case WM_CLOSE:
      g_closing = true;
      {
        std::lock_guard<std::mutex> lock(g_state.mutex);
        g_state.stop = true;
        g_state.running = false;
      }
      g_state.condition.notify_all();
      if (g_deviceNotification) UnregisterDeviceNotification(g_deviceNotification);
      RemoveTrayIcon();
      g_window = nullptr;
      DestroyWindow(window);
      return 0;
    case WM_DESTROY:
      RemoveTrayIcon();
      PostQuitMessage(0);
      return 0;
  }
  return DefWindowProcW(window, message, wParam, lParam);
}

ATOM RegisterAppWindowClass(HINSTANCE instance) {
  WNDCLASSEXW windowClass = {};
  windowClass.cbSize = sizeof(windowClass);
  windowClass.style = CS_HREDRAW | CS_VREDRAW;
  windowClass.lpfnWndProc = WindowProc;
  windowClass.hInstance = instance;
  windowClass.hCursor = LoadCursor(nullptr, IDC_ARROW);
  windowClass.hbrBackground = g_windowBrush;
  windowClass.lpszClassName = kWindowClass;
  windowClass.hIcon = g_appIcon;
  windowClass.hIconSm = g_appIcon;
  return RegisterClassExW(&windowClass);
}

}  // namespace

int WINAPI wWinMain(HINSTANCE instance, HINSTANCE, PWSTR, int showCommand) {
  CoInitializeEx(nullptr, COINIT_APARTMENTTHREADED);
  INITCOMMONCONTROLSEX controls = {};
  controls.dwSize = sizeof(controls);
  controls.dwICC = ICC_STANDARD_CLASSES | ICC_LISTVIEW_CLASSES;
  InitCommonControlsEx(&controls);
  InitializeTheme(instance);
  RegisterAppWindowClass(instance);
  HWND window = CreateWindowExW(0, kWindowClass, kAppName, WS_OVERLAPPEDWINDOW,
                                CW_USEDEFAULT, CW_USEDEFAULT, 800, 560, nullptr, nullptr,
                                instance, nullptr);
  if (!window) {
    MessageBoxW(nullptr, L"Could not create the application window.", kAppName, MB_ICONERROR);
    CleanupTheme();
    CoUninitialize();
    return 1;
  }
  ShowWindow(window, showCommand);
  UpdateWindow(window);
  MSG message = {};
  while (GetMessageW(&message, nullptr, 0, 0) > 0) {
    if (!IsDialogMessageW(window, &message)) {
      TranslateMessage(&message);
      DispatchMessageW(&message);
    }
  }
  g_closing = true;
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    g_state.stop = true;
  }
  g_state.condition.notify_all();
  if (g_worker.joinable()) g_worker.join();
  CleanupTheme();
  CoUninitialize();
  return static_cast<int>(message.wParam);
}
