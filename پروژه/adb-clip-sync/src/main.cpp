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
#include "source_app.h"
#include "text_transport.h"
#include "clipboard_models.h"
#include "liquid_glass.h"
#include "emerald_ui.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cctype>
#include <condition_variable>
#include <cstdint>
#include <cstdio>
#include <ctime>
#include <cwchar>
#include <cwctype>
#include <initializer_list>
#include <limits>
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
#define ID_CLAY_ILLUSTRATION 102

namespace {

const wchar_t* const kAppName = L"ADB Clipboard Sync";
const wchar_t* const kVersion = L"1.6.0";
const wchar_t* const kCreatorName = L"Ramin sangsefidi";
const wchar_t* const kRepositoryUrl =
    L"https://github.com/raminsangsefidi89-debug/Web.apk";
const wchar_t* const kWindowClass = L"ADBClipSyncWindow";
const wchar_t* const kTrayMenuOwnerClass = L"ADBClipSyncTrayMenuOwner";
const UINT WM_REFRESH = WM_APP + 1;
const UINT WM_SCAN_NOW = WM_APP + 2;
const UINT WM_MONITORING_CHANGED = WM_APP + 3;
const UINT WM_TRAYICON = WM_APP + 4;
const UINT WM_EXIT_APPLICATION = WM_APP + 5;
const int kTrayRestoreCommand = 1;
const int kTrayExitCommand = 2;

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

std::string AnsiToUtf8(const char* input) {
  if (!input) return "";
  const int wideSize = MultiByteToWideChar(CP_ACP, 0, input, -1, nullptr, 0);
  if (wideSize <= 0) return "";
  std::wstring wide(static_cast<size_t>(wideSize), L'\0');
  if (!MultiByteToWideChar(CP_ACP, 0, input, -1, wide.data(), wideSize)) return "";
  if (wideSize > 0) wide.resize(static_cast<size_t>(wideSize - 1));
  return WideToUtf8(wide);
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
  // Always refresh embedded payloads.  A same-size helper update must not be
  // hidden by a size-only cache check after an application upgrade.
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
  bool headerSeen = false;
  while (start <= output.size()) {
    const size_t end = output.find('\n', start);
    std::string line = output.substr(start, end == std::string::npos ? std::string::npos
                                                                     : end - start);
    start = end == std::string::npos ? output.size() + 1 : end + 1;
    line = Trim(line);
    if (!headerSeen) {
      if (line.find("List of devices attached") != std::string::npos) headerSeen = true;
      continue;
    }
    if (line.empty()) continue;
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
    const size_t model = line.find("model:");
    if (model != std::string::npos) {
      const size_t value = model + 6;
      const size_t finish = line.find(' ', value);
      device.model = Utf8ToWide(line.substr(value, finish - value));
    }
    if (device.state == L"device" || device.state == L"unauthorized" ||
        device.state == L"offline" || device.state == L"unknown") {
      devices.push_back(device);
    }
  }
  return devices;
}

struct ClipboardReadResult {
  bool success = false;
  bool empty = false;
  bool helperFailed = false;
  std::wstring text;  // retained for the direct text-only ADB fallback
  std::wstring error;
  std::wstring method;
  adb_clip_sync::ClipboardClip clip;
};

bool ReadFileBytes(const std::wstring& path, std::vector<uint8_t>* bytes,
                   uint64_t maximum = 16 * 1024 * 1024ULL) {
  if (!bytes) return false;
  bytes->clear();
  HANDLE file = CreateFileW(path.c_str(), GENERIC_READ,
                            FILE_SHARE_READ | FILE_SHARE_WRITE, nullptr,
                            OPEN_EXISTING, FILE_ATTRIBUTE_NORMAL, nullptr);
  if (file == INVALID_HANDLE_VALUE) return false;
  LARGE_INTEGER size = {};
  bool ok = GetFileSizeEx(file, &size) && size.QuadPart >= 0 &&
            static_cast<uint64_t>(size.QuadPart) <= maximum;
  if (ok) {
    bytes->resize(static_cast<size_t>(size.QuadPart));
    DWORD total = 0;
    while (total < bytes->size()) {
      DWORD count = 0;
      const DWORD remaining = static_cast<DWORD>(bytes->size() - total);
      if (!ReadFile(file, bytes->data() + total, remaining, &count, nullptr) || !count) {
        ok = false;
        break;
      }
      total += count;
    }
  }
  CloseHandle(file);
  if (!ok) bytes->clear();
  return ok;
}

bool WriteBinaryFile(const std::wstring& path, const void* data, size_t size) {
  if (size > MAXDWORD) return false;
  return WriteFileBytes(path, data, static_cast<DWORD>(size));
}

std::wstring RemoteTempPath(const wchar_t* name) {
  return L"/data/local/tmp/" + std::wstring(name);
}

bool ProcessSucceeded(const ProcessResult& process) {
  return process.started && !process.timedOut && process.exitCode == 0;
}

bool IsAdbStartupDiagnostic(const std::string& error);
bool LooksLikeHelperError(const std::string& output);

size_t FindHelperProtocol(const std::string& output) {
  const std::string prefix = "ADB_CLIP_V2 ";
  size_t start = 0;
  while (start <= output.size()) {
    const size_t end = output.find('\n', start);
    if (output.compare(start, prefix.size(), prefix) == 0) return start;
    if (end == std::string::npos) break;
    start = end + 1;
  }
  return std::string::npos;
}

std::string HelperProtocolPayload(const std::string& output) {
  const size_t offset = FindHelperProtocol(output);
  return offset == std::string::npos ? output : output.substr(offset);
}

bool HelperHasErrorOutput(const ProcessResult& process) {
  if (FindHelperProtocol(process.output) != std::string::npos) {
    return !adb_clip_sync::ParseHelperProtocol(
        HelperProtocolPayload(process.output)).valid;
  }
  return !IsAdbStartupDiagnostic(process.error) || LooksLikeHelperError(process.output);
}

std::wstring HelperErrorText(const ProcessResult& process,
                             const std::wstring& fallback) {
  const adb_clip_sync::HelperProtocolResult parsed =
      adb_clip_sync::ParseHelperProtocol(HelperProtocolPayload(process.output));
  std::wstring detail;
  if (parsed.hasError) detail = Utf8ToWide(parsed.error);
  else if (!process.error.empty()) detail = Utf8ToWide(Trim(process.error));
  else if (!process.output.empty()) detail = Utf8ToWide(Trim(process.output));
  return detail.empty() ? fallback : fallback + L": " + detail;
}

// Decode the hex dump printed by Android's `service` command.  The actual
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
  return message.find("exception") != std::string::npos ||
         message.find("java.lang.") != std::string::npos ||
         message.find("android.os.") != std::string::npos ||
         output.find("\n\tat ") != std::string::npos ||
         output.find("\nat ") != std::string::npos;
}

ClipboardReadResult ReadWithHelper(const std::wstring& adb, const std::wstring& serial) {
  ClipboardReadResult result;
  const ProcessResult process = RunProcess(
      adb, {L"-s", serial, L"shell", L"/data/local/tmp/adb_clip_sync"}, 15000);
  const size_t protocolOffset = FindHelperProtocol(process.output);
  if (protocolOffset != std::string::npos) result.method = L"helper-v2";
  if (!ProcessSucceeded(process) || HelperHasErrorOutput(process)) {
    if (result.method.empty()) result.method = L"helper";
    result.error = HelperErrorText(process, L"The on-device clipboard helper is unavailable or failed.");
    return result;
  }

  if (protocolOffset == std::string::npos) {
    // Compatibility with the original v1 helper: it printed plain text.
    result.success = true;
    result.method = L"helper-v1";
    result.text = Utf8ToWide(process.output);
    if (!result.text.empty() && result.text.back() == L'\n') result.text.pop_back();
    if (!result.text.empty() && result.text.back() == L'\r') result.text.pop_back();
    result.empty = result.text.empty();
    result.clip.hasText = !result.text.empty();
    result.clip.textUtf8 = WideToUtf8(result.text);
    return result;
  }

  const adb_clip_sync::HelperProtocolResult parsed =
      adb_clip_sync::ParseHelperProtocol(process.output.substr(protocolOffset));
  if (!adb_clip_sync::IsReadResponse(parsed)) {
    result.error = HelperErrorText(process, L"The Android helper returned an invalid clip response.");
    return result;
  }

  bool sawRecord = false;
  for (const adb_clip_sync::HelperRecord& record : parsed.records) {
    if (record.type == adb_clip_sync::HelperRecordType::Empty) {
      sawRecord = true;
      continue;
    }
    if (record.type != adb_clip_sync::HelperRecordType::Text &&
        record.type != adb_clip_sync::HelperRecordType::Image) {
      continue;
    }
    sawRecord = true;
    const bool image = record.type == adb_clip_sync::HelperRecordType::Image;
    const std::wstring remote = RemoteTempPath(image ? L"adb_clip_image.bin" : L"adb_clip_text.txt");
    DWORD tempError = ERROR_SUCCESS;
    const std::wstring local = MakeTempFile(image ? L"img" : L"txt", &tempError);
    if (local.empty()) {
      result.error = L"Could not create a local clipboard transfer file.";
      return result;
    }
    DeleteFileW(local.c_str());
    const ProcessResult pull = RunProcess(adb, {L"-s", serial, L"pull", remote, local}, 20000);
    std::vector<uint8_t> bytes;
    const bool readOk = ProcessSucceeded(pull) && ReadFileBytes(local, &bytes, record.size);
    DeleteFileW(local.c_str());
    if (!readOk || bytes.size() != record.size) {
      result.error = image ? L"Could not pull the Android clipboard image."
                           : L"Could not pull the Android clipboard text.";
      return result;
    }
    if (image) {
      result.clip.hasImage = true;
      result.clip.imageEncoding = adb_clip_sync::ImageEncoding::Encoded;
      result.clip.imageBytes = std::move(bytes);
    } else {
      result.clip.hasText = true;
      result.clip.textUtf8.assign(bytes.begin(), bytes.end());
    }
  }
  // Remove only helper-owned transfer files; never touch the clipboard itself.
  RunProcess(adb, {L"-s", serial, L"shell", L"rm", L"-f",
                   RemoteTempPath(L"adb_clip_text.txt"), RemoteTempPath(L"adb_clip_image.bin")}, 3000);
  result.success = sawRecord;
  result.empty = !result.clip.HasContent();
  if (!result.clip.hasText) result.text.clear();
  else result.text = Utf8ToWide(result.clip.textUtf8);
  if (!result.success && result.error.empty()) result.error = L"The Android helper returned no clip.";
  return result;
}

ClipboardReadResult ReadWithService(const std::wstring& adb, const std::wstring& serial,
                                    int sdk) {
  ClipboardReadResult result;
  if (sdk <= 0) {
    result.error = L"Could not determine the Android SDK version for the direct ADB fallback.";
    return result;
  }
  const std::vector<std::wstring> call = adb_clip_sync::MakeClipboardServiceCall(sdk);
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
    return result;
  }
  adb_clip_parcel::ReadResult parsed = adb_clip_parcel::ParseClipboardResponse(bytes, sdk);
  result.success = parsed.success;
  result.empty = parsed.empty;
  result.text = parsed.text;
  result.error = parsed.error;
  result.method = L"ADB service";
  result.clip.hasText = !parsed.text.empty();
  result.clip.textUtf8 = WideToUtf8(parsed.text);
  if (!result.success && result.error.empty()) result.error = L"ADB returned an unreadable clipboard response.";
  return result;
}

int GetSdkVersion(const std::wstring& adb, const std::wstring& serial) {
  const ProcessResult process = RunProcess(
      adb, {L"-s", serial, L"shell", L"getprop", L"ro.build.version.sdk"}, 5000);
  if (!process.started || process.exitCode != 0) return 0;
  const std::string value = Trim(process.output);
  if (value.empty()) return 0;
  try { return std::stoi(value); } catch (...) { return 0; }
}

bool InstallHelper(const std::wstring& adb, const std::wstring& serial,
                   std::wstring* error) {
  const std::wstring tools = GetToolsDirectory();
  const ProcessResult pushJar = RunProcess(
      adb, {L"-s", serial, L"push", JoinPath(tools, L"clip.jar"),
            L"/data/local/tmp/clip.jar"}, 15000);
  if (!ProcessSucceeded(pushJar)) {
    *error = L"Could not push the clipboard helper to the device.";
    return false;
  }
  const ProcessResult pushLauncher = RunProcess(
      adb, {L"-s", serial, L"push", JoinPath(tools, L"clip"),
            L"/data/local/tmp/adb_clip_sync"}, 10000);
  if (!ProcessSucceeded(pushLauncher)) {
    *error = L"Could not install the clipboard helper launcher.";
    return false;
  }
  const ProcessResult chmod = RunProcess(
      adb, {L"-s", serial, L"shell", L"chmod", L"755",
            L"/data/local/tmp/adb_clip_sync"}, 5000);
  if (!ProcessSucceeded(chmod)) {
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
  // A v2 protocol error is meaningful (often an image permission error); do
  // not hide it by falling back to an older, text-only value.
  if (helper.method == L"helper-v2") return helper;
  const int sdk = GetSdkVersion(adb, serial);
  ClipboardReadResult direct = ReadWithService(adb, serial, sdk);
  direct.helperFailed = true;
  if (direct.success) return direct;
  std::wstring helperFailure = helper.error;
  if (helperError && !helperError->empty()) {
    if (helperFailure.empty()) helperFailure = *helperError;
    else helperFailure = *helperError + L"; " + helperFailure;
  }
  if (!helperFailure.empty()) direct.error = L"Helper: " + helperFailure + L"; Direct ADB: " + direct.error;
  return direct;
}

struct WindowsClipboardReadResult {
  bool success = false;
  std::wstring error;
  adb_clip_sync::ClipboardClip clip;
};

bool ReadGlobalBytes(HANDLE handle, std::vector<uint8_t>* bytes) {
  if (!handle || !bytes) return false;
  const SIZE_T size = GlobalSize(handle);
  if (!size || size > 16 * 1024 * 1024ULL) return false;
  const void* data = GlobalLock(handle);
  if (!data) return false;
  const uint8_t* begin = static_cast<const uint8_t*>(data);
  bytes->assign(begin, begin + size);
  GlobalUnlock(handle);
  return true;
}

bool DibToHbitmap(const std::vector<uint8_t>& dib, HBITMAP* output) {
  if (!output) return false;
  *output = nullptr;
  if (dib.size() < sizeof(BITMAPINFOHEADER)) return false;
  const BITMAPINFOHEADER* header = reinterpret_cast<const BITMAPINFOHEADER*>(dib.data());
  if (header->biSize < sizeof(BITMAPINFOHEADER) || header->biWidth <= 0 ||
      header->biHeight == 0 || header->biHeight == std::numeric_limits<LONG>::min() ||
      header->biPlanes != 1) return false;
  const LONG height = header->biHeight < 0 ? -header->biHeight : header->biHeight;
  if (height <= 0 || height > 16384 || header->biWidth > 16384) return false;
  if (header->biBitCount != 1 && header->biBitCount != 4 && header->biBitCount != 8 &&
      header->biBitCount != 16 && header->biBitCount != 24 && header->biBitCount != 32) {
    return false;
  }
  if (header->biCompression != BI_RGB && header->biCompression != BI_BITFIELDS) return false;
  uint64_t offset = header->biSize;
  if (header->biCompression == BI_BITFIELDS && header->biSize == sizeof(BITMAPINFOHEADER)) {
    offset += 12;
  }
  if (header->biBitCount <= 8) {
    const DWORD colors = header->biClrUsed ? header->biClrUsed : (1UL << header->biBitCount);
    offset += static_cast<uint64_t>(colors) * sizeof(RGBQUAD);
  }
  if (offset >= dib.size()) return false;
  const uint64_t rowStride =
      ((static_cast<uint64_t>(header->biWidth) * header->biBitCount + 31) / 32) * 4;
  if (rowStride == 0 || rowStride * static_cast<uint64_t>(height) > dib.size() - offset) {
    return false;
  }
  HDC screen = GetDC(nullptr);
  if (!screen) return false;
  HDC memory = CreateCompatibleDC(screen);
  if (!memory) { ReleaseDC(nullptr, screen); return false; }
  HBITMAP bitmap = CreateCompatibleBitmap(screen, header->biWidth, height);
  if (!bitmap) { DeleteDC(memory); ReleaseDC(nullptr, screen); return false; }
  const int copied = SetDIBits(memory, bitmap, 0, height,
                               dib.data() + offset,
                               reinterpret_cast<const BITMAPINFO*>(dib.data()),
                               DIB_RGB_COLORS);
  DeleteDC(memory);
  ReleaseDC(nullptr, screen);
  if (!copied) { DeleteObject(bitmap); return false; }
  *output = bitmap;
  return true;
}

bool HbitmapToDib(HBITMAP bitmap, std::vector<uint8_t>* dib) {
  if (!bitmap || !dib) return false;
  dib->clear();
  BITMAP value = {};
  if (!GetObjectW(bitmap, sizeof(value), &value) || value.bmWidth <= 0 || value.bmHeight <= 0 ||
      value.bmWidth > 16384 || value.bmHeight > 16384) return false;
  const int width = value.bmWidth;
  const int height = value.bmHeight;
  const size_t pixelBytes = static_cast<size_t>(width) * height * 4;
  if (pixelBytes > 16 * 1024 * 1024ULL) return false;
  dib->assign(sizeof(BITMAPINFOHEADER) + pixelBytes, 0);
  BITMAPINFOHEADER* header = reinterpret_cast<BITMAPINFOHEADER*>(dib->data());
  header->biSize = sizeof(BITMAPINFOHEADER);
  header->biWidth = width;
  header->biHeight = height;  // CF_DIB uses bottom-up rows by convention.
  header->biPlanes = 1;
  header->biBitCount = 32;
  header->biCompression = BI_RGB;
  header->biSizeImage = static_cast<DWORD>(pixelBytes);
  HDC screen = GetDC(nullptr);
  if (!screen) { dib->clear(); return false; }
  const int copied = GetDIBits(screen, bitmap, 0, height, dib->data() + sizeof(BITMAPINFOHEADER),
                               reinterpret_cast<BITMAPINFO*>(dib->data()), DIB_RGB_COLORS);
  ReleaseDC(nullptr, screen);
  if (!copied) dib->clear();
  return copied != 0;
}

bool GetPngEncoder(CLSID* encoder) {
  if (!encoder) return false;
  UINT count = 0;
  UINT bytes = 0;
  if (Gdiplus::GetImageEncodersSize(&count, &bytes) != Gdiplus::Ok || !bytes) return false;
  std::vector<Gdiplus::ImageCodecInfo> codecs(count);
  if (Gdiplus::GetImageEncoders(count, bytes, codecs.data()) != Gdiplus::Ok) return false;
  for (UINT i = 0; i < count; ++i) {
    if (codecs[i].MimeType && std::wcscmp(codecs[i].MimeType, L"image/png") == 0) {
      *encoder = codecs[i].Clsid;
      return true;
    }
  }
  return false;
}

bool HbitmapToPng(HBITMAP bitmap, std::vector<uint8_t>* png) {
  if (!bitmap || !png) return false;
  png->clear();
  if (!adb_clip_liquid_glass::Initialize()) return false;
  Gdiplus::Bitmap* source = Gdiplus::Bitmap::FromHBITMAP(bitmap, nullptr);
  if (!source || source->GetLastStatus() != Gdiplus::Ok) { delete source; return false; }
  CLSID encoder = {};
  IStream* stream = nullptr;
  // The stream owns its HGLOBAL when fDeleteOnRelease is TRUE.  Releasing the
  // stream on every path therefore also releases the encoded PNG buffer.
  bool ok = GetPngEncoder(&encoder) &&
            CreateStreamOnHGlobal(nullptr, TRUE, &stream) == S_OK;
  if (ok) ok = source->Save(stream, &encoder, nullptr) == Gdiplus::Ok;
  HGLOBAL memory = nullptr;
  if (ok && GetHGlobalFromStream(stream, &memory) == S_OK && memory) {
    const SIZE_T size = GlobalSize(memory);
    const void* data = GlobalLock(memory);
    if (data && size) {
      const uint8_t* begin = static_cast<const uint8_t*>(data);
      png->assign(begin, begin + size);
    } else ok = false;
    if (data) GlobalUnlock(memory);
  } else if (ok) ok = false;
  if (stream) stream->Release();
  delete source;
  if (!ok) png->clear();
  return ok;
}

bool DibToPng(const std::vector<uint8_t>& dib, std::vector<uint8_t>* png) {
  HBITMAP bitmap = nullptr;
  if (!DibToHbitmap(dib, &bitmap)) return false;
  const bool ok = HbitmapToPng(bitmap, png);
  DeleteObject(bitmap);
  return ok;
}

bool EncodedToHbitmap(const std::vector<uint8_t>& encoded, HBITMAP* output) {
  if (!output) return false;
  *output = nullptr;
  if (encoded.empty() || !adb_clip_liquid_glass::Initialize()) return false;
  HGLOBAL memory = GlobalAlloc(GMEM_MOVEABLE, encoded.size());
  if (!memory) return false;
  void* destination = GlobalLock(memory);
  if (!destination) { GlobalFree(memory); return false; }
  std::copy(encoded.begin(), encoded.end(), static_cast<uint8_t*>(destination));
  GlobalUnlock(memory);
  IStream* stream = nullptr;
  if (CreateStreamOnHGlobal(memory, TRUE, &stream) != S_OK) {
    GlobalFree(memory);
    return false;
  }
  Gdiplus::Bitmap* bitmap = Gdiplus::Bitmap::FromStream(stream);
  if (bitmap && bitmap->GetLastStatus() == Gdiplus::Ok) {
    HBITMAP handle = nullptr;
    if (bitmap->GetHBITMAP(Gdiplus::Color(255, 255, 255, 255), &handle) == Gdiplus::Ok) {
      *output = handle;
    }
  }
  delete bitmap;
  stream->Release();  // also releases memory
  return *output != nullptr;
}

bool EncodedToDib(const std::vector<uint8_t>& encoded, std::vector<uint8_t>* dib) {
  HBITMAP bitmap = nullptr;
  if (!EncodedToHbitmap(encoded, &bitmap)) return false;
  const bool ok = HbitmapToDib(bitmap, dib);
  DeleteObject(bitmap);
  return ok;
}

WindowsClipboardReadResult ReadWindowsClipboard() {
  WindowsClipboardReadResult result;
  if (!OpenClipboard(nullptr)) {
    result.error = L"Windows could not open the clipboard.";
    return result;
  }
  result.success = true;
  HANDLE text = GetClipboardData(CF_UNICODETEXT);
  if (text) {
    const wchar_t* value = static_cast<const wchar_t*>(GlobalLock(text));
    if (value) {
      result.clip.hasText = true;
      result.clip.textUtf8 = WideToUtf8(value);
      GlobalUnlock(text);
    }
  }
  if (!result.clip.hasText) {
    HANDLE ansi = GetClipboardData(CF_TEXT);
    if (ansi) {
      const char* value = static_cast<const char*>(GlobalLock(ansi));
      if (value) {
        result.clip.hasText = true;
        result.clip.textUtf8 = AnsiToUtf8(value);
        GlobalUnlock(ansi);
      }
    }
  }
  HANDLE image = GetClipboardData(CF_DIB);
  if (!image) image = GetClipboardData(CF_DIBV5);
  std::vector<uint8_t> bytes;
  if (image && ReadGlobalBytes(image, &bytes)) {
    result.clip.hasImage = true;
    result.clip.imageEncoding = adb_clip_sync::ImageEncoding::Dib;
    result.clip.imageBytes = std::move(bytes);
  } else {
    HANDLE bitmap = GetClipboardData(CF_BITMAP);
    if (bitmap && HbitmapToDib(static_cast<HBITMAP>(bitmap), &bytes)) {
      result.clip.hasImage = true;
      result.clip.imageEncoding = adb_clip_sync::ImageEncoding::Dib;
      result.clip.imageBytes = std::move(bytes);
    }
  }
  CloseClipboard();
  return result;
}

HGLOBAL AllocateGlobalBytes(const void* data, size_t size) {
  if (size > MAXDWORD) return nullptr;
  HGLOBAL memory = GlobalAlloc(GMEM_MOVEABLE, size ? size : 1);
  if (!memory) return nullptr;
  void* destination = GlobalLock(memory);
  if (!destination) { GlobalFree(memory); return nullptr; }
  if (size) std::copy(static_cast<const uint8_t*>(data),
                      static_cast<const uint8_t*>(data) + size,
                      static_cast<uint8_t*>(destination));
  GlobalUnlock(memory);
  return memory;
}

bool SetWindowsClipboard(const adb_clip_sync::ClipboardClip& clip) {
  if (!clip.HasContent()) return false;
  HGLOBAL textMemory = nullptr;
  HGLOBAL imageMemory = nullptr;
  std::vector<uint8_t> dib;
  if (clip.hasText && !clip.textUtf8.empty()) {
    // CF_UNICODETEXT requires a NUL-terminated UTF-16 buffer, not UTF-8 bytes.
    const std::wstring wide = Utf8ToWide(clip.textUtf8);
    if (wide.empty()) return false;
    std::vector<wchar_t> terminated(wide.begin(), wide.end());
    terminated.push_back(L'\0');
    textMemory = AllocateGlobalBytes(terminated.data(), terminated.size() * sizeof(wchar_t));
    if (!textMemory) return false;
  }
  if (clip.hasImage) {
    if (clip.imageEncoding == adb_clip_sync::ImageEncoding::Dib) dib = clip.imageBytes;
    else if (!EncodedToDib(clip.imageBytes, &dib)) {
      if (textMemory) GlobalFree(textMemory);
      return false;
    }
    imageMemory = AllocateGlobalBytes(dib.data(), dib.size());
    if (!imageMemory) { if (textMemory) GlobalFree(textMemory); return false; }
  }
  if (!OpenClipboard(nullptr)) {
    if (textMemory) GlobalFree(textMemory);
    if (imageMemory) GlobalFree(imageMemory);
    return false;
  }
  bool ok = EmptyClipboard() != FALSE;
  bool textOwned = false;
  bool imageOwned = false;
  if (ok && textMemory) {
    ok = SetClipboardData(CF_UNICODETEXT, textMemory) != nullptr;
    textOwned = ok;
  }
  if (ok && imageMemory) {
    ok = SetClipboardData(CF_DIB, imageMemory) != nullptr;
    imageOwned = ok;
  }
  if (!textOwned && textMemory) GlobalFree(textMemory);
  if (!imageOwned && imageMemory) GlobalFree(imageMemory);
  CloseClipboard();
  return ok;
}

bool PushFileToDevice(const std::wstring& adb, const std::wstring& serial,
                      const std::wstring& local, const std::wstring& remote) {
  const ProcessResult push = RunProcess(adb, {L"-s", serial, L"push", local, remote}, 20000);
  return ProcessSucceeded(push);
}

bool WriteWithHelper(const std::wstring& adb, const std::wstring& serial,
                     const adb_clip_sync::ClipboardClip& clip, std::wstring* error) {
  if (!clip.HasContent()) {
    *error = L"Empty clips are not written to the Android clipboard.";
    return false;
  }
  const bool text = clip.hasText && !clip.textUtf8.empty();
  const bool image = clip.hasImage;
  std::vector<uint8_t> encodedImage;
  if (image && clip.imageEncoding == adb_clip_sync::ImageEncoding::Dib) {
    if (!DibToPng(clip.imageBytes, &encodedImage)) {
      *error = L"Windows could not convert the clipboard image to PNG.";
      return false;
    }
  } else if (image) {
    encodedImage = clip.imageBytes;
  }
  DWORD tempError = ERROR_SUCCESS;
  const std::wstring textLocal = text ? MakeTempFile(L"txt", &tempError) : L"";
  const std::wstring imageLocal = image ? MakeTempFile(L"img", &tempError) : L"";
  if ((text && textLocal.empty()) || (image && imageLocal.empty())) {
    if (!textLocal.empty()) DeleteFileW(textLocal.c_str());
    if (!imageLocal.empty()) DeleteFileW(imageLocal.c_str());
    *error = L"Could not create an Android upload file.";
    return false;
  }
  bool filesOk = true;
  if (text) {
    filesOk = WriteBinaryFile(textLocal, clip.textUtf8.data(), clip.textUtf8.size());
  }
  if (image) {
    filesOk = filesOk && WriteBinaryFile(imageLocal, encodedImage.data(), encodedImage.size());
  }
  const std::wstring textRemote = RemoteTempPath(L"adb_clip_upload_text.txt");
  const std::wstring imageRemote = RemoteTempPath(L"adb_clip_upload_image.bin");
  bool pushed = filesOk;
  if (pushed && text) pushed = PushFileToDevice(adb, serial, textLocal, textRemote);
  if (pushed && image) pushed = PushFileToDevice(adb, serial, imageLocal, imageRemote);
  if (!textLocal.empty()) DeleteFileW(textLocal.c_str());
  if (!imageLocal.empty()) DeleteFileW(imageLocal.c_str());
  if (!pushed) {
    *error = L"Could not upload the clipboard to Android.";
    return false;
  }
  std::wstring command;
  if (text && image) {
    command = L"/data/local/tmp/adb_clip_sync write-both " +
              adb_clip_sync::ShellSingleQuote(textRemote) + L" " +
              adb_clip_sync::ShellSingleQuote(imageRemote);
  } else if (text) {
    command = L"/data/local/tmp/adb_clip_sync write-text " +
              adb_clip_sync::ShellSingleQuote(textRemote);
  } else {
    command = L"/data/local/tmp/adb_clip_sync write-image " +
              adb_clip_sync::ShellSingleQuote(imageRemote);
  }
  const ProcessResult process = RunProcess(adb, {L"-s", serial, L"shell", command}, 20000);
  RunProcess(adb, {L"-s", serial, L"shell", L"rm", L"-f", textRemote, imageRemote}, 3000);
  if (!ProcessSucceeded(process) || HelperHasErrorOutput(process)) {
    *error = HelperErrorText(process, L"The Android helper could not write the clipboard.");
    return false;
  }
  const adb_clip_sync::HelperProtocolResult parsed =
      adb_clip_sync::ParseHelperProtocol(HelperProtocolPayload(process.output));
  const std::string expected = text && image ? "OK BOTH" : (text ? "OK TEXT" : "OK IMAGE");
  if (!adb_clip_sync::IsWriteResponse(parsed, expected)) {
    *error = L"The Android helper returned an invalid or unexpected write response.";
    return false;
  }
  return true;
}

bool WriteDeviceClipboard(const std::wstring& adb, const std::wstring& serial,
                          const adb_clip_sync::ClipboardClip& clip, bool installHelper,
                          std::wstring* error) {
  if (installHelper) {
    std::wstring installError;
    if (!InstallHelper(adb, serial, &installError)) {
      *error = installError;
      return false;
    }
  }
  return WriteWithHelper(adb, serial, clip, error);
}

std::wstring GetForegroundApp(const std::wstring& adb, const std::wstring& serial) {
  const std::vector<std::vector<std::wstring>> commands = {
      {L"dumpsys", L"activity", L"activities"},
      {L"dumpsys", L"window", L"windows"},
      {L"dumpsys", L"window"}};
  for (const std::vector<std::wstring>& command : commands) {
    std::vector<std::wstring> arguments = {L"-s", serial, L"shell"};
    arguments.insert(arguments.end(), command.begin(), command.end());
    const ProcessResult process = RunProcess(adb, arguments, 5000);
    if (!ProcessSucceeded(process)) continue;
    const std::string package = adb_clip_sync::ExtractForegroundPackage(process.output);
    if (!package.empty()) return Utf8ToWide(package);
  }
  return L"Unknown app";
}

std::wstring GetWindowsForegroundAppName() {
  const HWND foreground = GetForegroundWindow();
  if (!foreground) return L"Windows";
  DWORD processId = 0;
  GetWindowThreadProcessId(foreground, &processId);
  if (!processId) return L"Windows";
  HANDLE process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, processId);
  if (!process) return L"Windows";
  wchar_t path[MAX_PATH] = {};
  DWORD length = MAX_PATH;
  const BOOL ok = QueryFullProcessImageNameW(process, 0, path, &length);
  CloseHandle(process);
  if (!ok || !length) return L"Windows";
  const std::wstring fullPath(path, length);
  const size_t slash = fullPath.find_last_of(L"\\/");
  const std::wstring name = slash == std::wstring::npos ? fullPath : fullPath.substr(slash + 1);
  return name.empty() ? L"Windows" : name;
}

struct DeviceStatus {
  std::wstring serial;
  std::wstring state = L"Waiting";
  std::wstring detail;
  adb_clip_sync::SyncBaseline sync;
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
  bool syncImages = true;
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
  settings.syncImages = GetPrivateProfileIntW(L"General", L"SyncImages", 1, file.c_str()) != 0;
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
  WritePrivateProfileStringW(L"General", L"SyncImages", settings.syncImages ? L"1" : L"0",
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

struct CopyNotification {
  std::wstring text;
  std::wstring sourceApp;
  bool hasImage = false;
};

struct SharedState {
  std::mutex mutex;
  std::condition_variable condition;
  bool stop = false;
  bool running = false;
  bool scanRequested = true;
  Settings settings;
  std::vector<DeviceStatus> devices;
  std::vector<LogEntry> logs;
  std::vector<CopyNotification> copyNotifications;
  adb_clip_sync::ClipboardClip lastWindowsClip;
  bool hasLastWindowsClip = false;
  uint64_t lastWindowsHash = 0;
  adb_clip_sync::ClipboardClip windowsClip;
  bool hasWindowsClip = false;
  bool windowsSyncRequested = false;
  bool needsUsbDebugging = false;
  std::wstring usbDevice;
  bool usbPromptShown = false;
  bool usbPromptRequested = false;
  bool androidSyncRequested = false;
  std::wstring androidSyncSerial;
  std::wstring adbError;
};

SharedState g_state;
HWND g_window = nullptr;
int g_currentTab = 1;  // Devices, matching the supplied reference.
HWND g_notificationWindow = nullptr;
HWND g_trayMenuOwner = nullptr;
HANDLE g_deviceNotification = nullptr;
std::thread g_worker;
std::atomic<bool> g_closing{false};

const COLORREF kWindowColor = adb_clip_emerald::kWindowColor;
const COLORREF kPanelColor = adb_clip_emerald::kPanelColor;
const COLORREF kButtonColor = adb_clip_emerald::kButtonColor;
const COLORREF kEditColor = adb_clip_emerald::kEditColor;
const COLORREF kTextColor = adb_clip_emerald::kTextColor;
const COLORREF kMutedTextColor = adb_clip_emerald::kMutedTextColor;
const COLORREF kAccentColor = adb_clip_emerald::kAccentColor;
const COLORREF kAccentStrong = adb_clip_emerald::kAccentStrong;
const COLORREF kAccentDark = adb_clip_emerald::kAccentDark;
const COLORREF kBorderColor = adb_clip_emerald::kBorderColor;

HBRUSH g_windowBrush = nullptr;
HBRUSH g_panelBrush = nullptr;
HBRUSH g_buttonBrush = nullptr;
HBRUSH g_editBrush = nullptr;
HFONT g_uiFont = nullptr;
HFONT g_titleFont = nullptr;
HICON g_appIcon = nullptr;
HBITMAP g_clayBitmap = nullptr;
std::atomic<bool> g_trayIconAdded{false};

void FillRectColor(HDC dc, const RECT& rect, COLORREF color) {
  if (!dc) return;
  HBRUSH brush = CreateSolidBrush(color);
  if (!brush) return;
  FillRect(dc, &rect, brush);
  DeleteObject(brush);
}

void FillClientBackground(HWND window, HDC dc) {
  if (!window || !dc) return;
  RECT client = {};
  GetClientRect(window, &client);
  if (g_windowBrush) {
    FillRect(dc, &client, g_windowBrush);
  } else {
    // Theme initialization happens before window creation. Keep the Clay
    // background deterministic for unexpected early paint messages.
    FillRectColor(dc, client, kWindowColor);
  }
}

LRESULT PaintWindowBackground(HWND window) {
  PAINTSTRUCT paint = {};
  HDC dc = BeginPaint(window, &paint);
  if (!dc) return 0;
  FillClientBackground(window, dc);
  EndPaint(window, &paint);
  return 0;
}

void CopyNotifyText(wchar_t* destination, size_t count, const std::wstring& text) {
  if (!count) return;
  const size_t length = std::min(text.size(), count - 1);
  std::copy(text.begin(), text.begin() + length, destination);
  destination[length] = L'\0';
}

LRESULT HandleDarkTheme(UINT message, WPARAM wParam, LPARAM lParam,
                        bool* handled) {
  *handled = true;
  if (message != WM_CTLCOLORSTATIC && message != WM_CTLCOLORDLG &&
      message != WM_CTLCOLORLISTBOX && message != WM_CTLCOLOREDIT &&
      message != WM_CTLCOLORBTN && message != WM_CTLCOLORSCROLLBAR) {
    *handled = false;
    return 0;
  }
  HDC dc = reinterpret_cast<HDC>(wParam);
  HWND control = reinterpret_cast<HWND>(lParam);
  const int id = control ? GetDlgCtrlID(control) : 0;
  COLORREF textColor = kTextColor;
  if (id == 109 || id == 301 || id == 304) textColor = kTextColor;
  if (id == 103 || id == 105 || id == 108 || id == 206 || id == 207 ||
      id == 302 || id == 303 || id == 305) {
    textColor = kMutedTextColor;
  }
  // Never use a hollow brush for a dialog/control background. Acrylic and
  // DWM can fail or be disabled, and a hollow brush then exposes the white
  // default dialog/list/button face. An explicit light brush is deterministic
  // on every Windows configuration.
  HBRUSH windowBrush = g_windowBrush;
  HBRUSH panelBrush = g_panelBrush;
  HBRUSH editBrush = g_editBrush;
  if (!windowBrush) {
    windowBrush = static_cast<HBRUSH>(GetStockObject(WHITE_BRUSH));
  }
  if (!panelBrush) panelBrush = windowBrush;
  if (!editBrush) editBrush = windowBrush;
  SetBkMode(dc, OPAQUE);
  switch (message) {
    case WM_CTLCOLORSTATIC:
    case WM_CTLCOLORDLG:
      SetTextColor(dc, textColor);
      SetBkColor(dc, kWindowColor);
      return reinterpret_cast<LRESULT>(windowBrush);
    case WM_CTLCOLORLISTBOX:
      SetTextColor(dc, kTextColor);
      SetBkColor(dc, kPanelColor);
      return reinterpret_cast<LRESULT>(panelBrush);
    case WM_CTLCOLOREDIT:
      SetTextColor(dc, kTextColor);
      SetBkColor(dc, kEditColor);
      return reinterpret_cast<LRESULT>(editBrush);
    case WM_CTLCOLORBTN:
      // Checkboxes and other non-owner-drawn buttons need their own opaque
      // background. Owner-drawn buttons are painted in WM_DRAWITEM.
      SetTextColor(dc, textColor);
      SetBkColor(dc, kWindowColor);
      return reinterpret_cast<LRESULT>(windowBrush);
    case WM_CTLCOLORSCROLLBAR:
      SetTextColor(dc, kMutedTextColor);
      SetBkColor(dc, kPanelColor);
      return reinterpret_cast<LRESULT>(panelBrush);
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
  if (Shell_NotifyIconW(NIM_ADD, &nid)) {
    nid.uVersion = NOTIFYICON_VERSION_4;
    Shell_NotifyIconW(NIM_SETVERSION, &nid);
    g_trayIconAdded.store(true);
  } else {
    g_trayIconAdded.store(false);
  }
}

void RemoveTrayIcon() {
  if (!g_window || !g_trayIconAdded.load()) return;
  NOTIFYICONDATAW nid = {};
  nid.cbSize = sizeof(nid);
  nid.hWnd = g_window;
  nid.uID = 1;
  if (Shell_NotifyIconW(NIM_DELETE, &nid)) {
    g_trayIconAdded.store(false);
  }
}

void RestoreMainWindow(HWND window) {
  if (!window || g_closing.load()) return;
  ShowWindow(window, SW_RESTORE);
  SetForegroundWindow(window);
}

void RequestApplicationExit(HWND window) {
  if (!window || g_closing.exchange(true)) return;
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    g_state.stop = true;
    g_state.running = false;
    g_state.scanRequested = true;
  }
  g_state.condition.notify_all();
  if (g_deviceNotification) {
    UnregisterDeviceNotification(g_deviceNotification);
    g_deviceNotification = nullptr;
  }
  if (g_notificationWindow) {
    DestroyWindow(g_notificationWindow);
    g_notificationWindow = nullptr;
  }
  if (g_trayMenuOwner) {
    HWND owner = g_trayMenuOwner;
    g_trayMenuOwner = nullptr;
    DestroyWindow(owner);
  }
  // Remove the tray icon while g_window is still valid. Destroying the window
  // is the explicit exit path; hiding it through WM_CLOSE never reaches here.
  RemoveTrayIcon();
  DestroyWindow(window);
}

void ShowTrayMenu(HWND window) {
  HMENU menu = CreatePopupMenu();
  if (!menu) return;
  AppendMenuW(menu, MF_STRING, kTrayRestoreCommand, L"Open ADB Clipboard Sync");
  AppendMenuW(menu, MF_SEPARATOR, 0, nullptr);
  AppendMenuW(menu, MF_STRING, kTrayExitCommand, L"Exit");

  // TrackPopupMenu needs a foreground owner to dismiss correctly. A hidden
  // main window cannot reliably provide that focus, so use a tiny off-screen
  // tool window only for the duration of the tray menu.
  if (!g_trayMenuOwner) {
    g_trayMenuOwner = CreateWindowExW(
        WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE, kTrayMenuOwnerClass, L"",
        WS_POPUP, -32000, -32000, 1, 1, nullptr, nullptr,
        GetModuleHandleW(nullptr), nullptr);
  }
  HWND owner = g_trayMenuOwner ? g_trayMenuOwner : window;
  if (g_trayMenuOwner) ShowWindow(owner, SW_SHOWNOACTIVATE);
  SetForegroundWindow(owner);
  POINT cursor = {};
  GetCursorPos(&cursor);
  const UINT command = TrackPopupMenu(
      menu, TPM_RIGHTBUTTON | TPM_RETURNCMD | TPM_NONOTIFY,
      cursor.x, cursor.y, 0, owner, nullptr);
  if (g_trayMenuOwner) ShowWindow(owner, SW_HIDE);
  PostMessageW(owner, WM_NULL, 0, 0);
  DestroyMenu(menu);
  if (command == static_cast<UINT>(kTrayRestoreCommand)) {
    RestoreMainWindow(window);
  } else if (command == static_cast<UINT>(kTrayExitCommand)) {
    RequestApplicationExit(window);
  }
}

const wchar_t* const kNotificationWindowClass = L"ADBClipSyncNotificationWindow";
bool g_notificationLiquidGlass = false;
std::wstring g_notificationText;
std::wstring g_notificationSource;
adb_clip_liquid_glass::LayeredSurface g_notificationSurface;
enum class NotificationPhase { Showing, Visible, Hiding };
NotificationPhase g_notificationPhase = NotificationPhase::Visible;
ULONGLONG g_notificationPhaseStarted = 0;
BYTE g_notificationOpacity = 0;
constexpr ULONGLONG kNotificationFadeMilliseconds = 180;
constexpr ULONGLONG kNotificationHoldMilliseconds = 6000;
constexpr UINT kNotificationAnimationTimer = 1;
constexpr UINT kNotificationAnimationInterval = 16;

void ApplyRoundedWindow(HWND window, int radius = 24,
                        bool enableGlass = true) {
  RECT rect = {};
  if (!GetWindowRect(window, &rect)) return;
  const int width = rect.right - rect.left;
  const int height = rect.bottom - rect.top;
  if (width <= 0 || height <= 0) return;
  HRGN region = CreateRoundRectRgn(0, 0, width, height, radius, radius);
  if (region && !SetWindowRgn(window, region, TRUE)) DeleteObject(region);
  if (enableGlass) {
    adb_clip_emerald::ApplyGlass(window);
  } else {
    adb_clip_emerald::SetGlassState(window, false);
  }
}

bool SetNotificationOpacity(HWND window, BYTE opacity) {
  if (g_notificationLiquidGlass) {
    return adb_clip_liquid_glass::UpdateLayeredSurface(
        window, g_notificationSurface, opacity);
  }
  return SetLayeredWindowAttributes(window, 0, opacity, LWA_ALPHA) != FALSE;
}

void AdvanceNotificationAnimation(HWND window) {
  if (!window || g_notificationWindow != window) return;
  const ULONGLONG now = GetTickCount64();
  if (g_notificationPhase == NotificationPhase::Visible) {
    if (now - g_notificationPhaseStarted < kNotificationHoldMilliseconds) {
      return;
    }
    g_notificationPhase = NotificationPhase::Hiding;
    g_notificationPhaseStarted = now;
  }

  if (g_notificationPhase == NotificationPhase::Showing) {
    const ULONGLONG elapsed = now - g_notificationPhaseStarted;
    const double progress = std::min(
        1.0, static_cast<double>(elapsed) /
                 static_cast<double>(kNotificationFadeMilliseconds));
    const double eased = progress * progress * (3.0 - 2.0 * progress);
    g_notificationOpacity = static_cast<BYTE>(eased * 255.0 + 0.5);
    if (progress >= 1.0) {
      g_notificationPhase = NotificationPhase::Visible;
      g_notificationPhaseStarted = now;
      g_notificationOpacity = 255;
    }
    SetNotificationOpacity(window, g_notificationOpacity);
    return;
  }

  const ULONGLONG elapsed = now - g_notificationPhaseStarted;
  const double progress = std::min(
      1.0, static_cast<double>(elapsed) /
               static_cast<double>(kNotificationFadeMilliseconds));
  const double eased = progress * progress * (3.0 - 2.0 * progress);
  g_notificationOpacity = static_cast<BYTE>(255.0 - eased * 255.0 + 0.5);
  if (progress >= 1.0) {
    KillTimer(window, kNotificationAnimationTimer);
    g_notificationOpacity = 0;
    DestroyWindow(window);
    return;
  }
  SetNotificationOpacity(window, g_notificationOpacity);
}

LRESULT CALLBACK NotificationWindowProc(HWND window, UINT message,
                                        WPARAM wParam, LPARAM lParam) {
  switch (message) {
    case WM_ERASEBKGND: {
      HDC dc = reinterpret_cast<HDC>(wParam);
      if (dc) {
        RECT client = {};
        GetClientRect(window, &client);
        FillRectColor(dc, client, kPanelColor);
      }
      return 1;
    }
    case WM_PAINT: {
      if (g_notificationLiquidGlass) {
        ValidateRect(window, nullptr);
        return 0;
      }
      PAINTSTRUCT paint = {};
      HDC dc = BeginPaint(window, &paint);
      RECT client = {};
      GetClientRect(window, &client);
      // Fill the complete client area before the rounded panel. Otherwise the
      // unpainted corners retain the default white window background.
      FillRectColor(dc, client, kPanelColor);
      HBRUSH brush = CreateSolidBrush(kPanelColor);
      HPEN pen = CreatePen(PS_SOLID, 1, kBorderColor);
      HGDIOBJ oldBrush = SelectObject(dc, brush);
      HGDIOBJ oldPen = SelectObject(dc, pen);
      RoundRect(dc, 0, 0, client.right, client.bottom, 28, 28);
      SelectObject(dc, oldBrush);
      SelectObject(dc, oldPen);
      DeleteObject(brush);
      DeleteObject(pen);

      if (g_appIcon) DrawIconEx(dc, 16, 16, g_appIcon, 32, 32, 0, nullptr, DI_NORMAL);
      SetBkMode(dc, TRANSPARENT);
      const wchar_t* const fontFamily =
          adb_clip_liquid_glass::NotificationFontFamily();
      HFONT titleFont = CreateFontW(
          -16, 0, 0, 0, FW_BOLD, FALSE, FALSE, FALSE, DEFAULT_CHARSET,
          OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS, DEFAULT_QUALITY,
          DEFAULT_PITCH | FF_DONTCARE, fontFamily);
      HFONT bodyFont = CreateFontW(
          -18, 0, 0, 0, FW_NORMAL, FALSE, FALSE, FALSE, DEFAULT_CHARSET,
          OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS, DEFAULT_QUALITY,
          DEFAULT_PITCH | FF_DONTCARE, fontFamily);
      HFONT fallbackFont = g_uiFont
          ? g_uiFont
          : static_cast<HFONT>(GetStockObject(DEFAULT_GUI_FONT));
      SetTextColor(dc, kTextColor);
      HFONT oldFont = static_cast<HFONT>(
          SelectObject(dc, titleFont ? titleFont : fallbackFont));
      RECT title = {adb_clip_liquid_glass::kNotificationTextX,
                    adb_clip_liquid_glass::kNotificationTitleY,
                    client.right - adb_clip_liquid_glass::kNotificationBodyRight,
                    adb_clip_liquid_glass::kNotificationTitleY + 30};
      DrawTextW(dc, g_notificationSource.c_str(),
                static_cast<int>(g_notificationSource.size()), &title,
                DT_LEFT | DT_SINGLELINE | DT_END_ELLIPSIS | DT_NOPREFIX);
      SelectObject(dc, oldFont);
      SetTextColor(dc, kTextColor);
      oldFont = static_cast<HFONT>(
          SelectObject(dc, bodyFont ? bodyFont : fallbackFont));
      RECT body = {adb_clip_liquid_glass::kNotificationTextX,
                   adb_clip_liquid_glass::kNotificationBodyY,
                   client.right - adb_clip_liquid_glass::kNotificationBodyRight,
                   client.bottom - adb_clip_liquid_glass::kNotificationBodyBottom};
      DrawTextW(dc, g_notificationText.c_str(),
                static_cast<int>(g_notificationText.size()), &body,
                DT_LEFT | DT_WORDBREAK | DT_END_ELLIPSIS | DT_NOPREFIX);
      SelectObject(dc, oldFont);
      if (titleFont) DeleteObject(titleFont);
      if (bodyFont) DeleteObject(bodyFont);
      EndPaint(window, &paint);
      return 0;
    }
    case WM_TIMER:
      if (wParam == kNotificationAnimationTimer) {
        AdvanceNotificationAnimation(window);
      }
      return 0;
    case WM_LBUTTONDOWN:
      DestroyWindow(window);
      return 0;
    case WM_DESTROY:
      if (g_notificationWindow == window) {
        g_notificationWindow = nullptr;
        g_notificationLiquidGlass = false;
        adb_clip_liquid_glass::ReleaseLayeredSurface(&g_notificationSurface);
        g_notificationOpacity = 0;
      }
      return 0;
  }
  return DefWindowProcW(window, message, wParam, lParam);
}

ATOM RegisterNotificationWindowClass(HINSTANCE instance) {
  WNDCLASSEXW windowClass = {};
  windowClass.cbSize = sizeof(windowClass);
  windowClass.lpfnWndProc = NotificationWindowProc;
  windowClass.hInstance = instance;
  windowClass.hCursor = LoadCursor(nullptr, IDC_ARROW);
  windowClass.lpszClassName = kNotificationWindowClass;
  return RegisterClassExW(&windowClass);
}

void ShowGraphicalNotification(const std::wstring& text,
                               const std::wstring& sourceApp,
                               bool allowLiquidGlass = true) {
  if (!g_window || g_closing.load()) return;
  if (g_notificationWindow) {
    DestroyWindow(g_notificationWindow);
    g_notificationWindow = nullptr;
  }
  adb_clip_liquid_glass::ReleaseLayeredSurface(&g_notificationSurface);

  adb_clip_liquid_glass::NotificationLayout layout;
  if (!adb_clip_liquid_glass::MeasureNotification(sourceApp, text, &layout)) {
    // GDI+ is optional at runtime. Keep a usable light notification even on a
    // Windows configuration where text measurement is unavailable.
    layout.contentWidth = 400;
    layout.contentHeight = 180;
    layout.title = sourceApp.empty() ? L"Unknown app" : sourceApp;
    layout.body = text;
  }
  const bool useLiquidGlass =
      allowLiquidGlass && adb_clip_liquid_glass::Initialize();
  const int margin = useLiquidGlass ? adb_clip_liquid_glass::kMargin : 0;
  layout.width = layout.contentWidth + 2 * margin;
  layout.height = layout.contentHeight + 2 * margin;
  g_notificationText = layout.body;
  g_notificationSource = layout.title;

  RECT work = {};
  if (!SystemParametersInfoW(SPI_GETWORKAREA, 0, &work, 0)) {
    work.right = GetSystemMetrics(SM_CXSCREEN);
    work.bottom = GetSystemMetrics(SM_CYSCREEN);
  }
  const int edge = useLiquidGlass ? 12 : 20;
  const int x = std::max(0, static_cast<int>(work.right) - layout.width - edge);
  const int y = std::max(0, static_cast<int>(work.bottom) - layout.height - edge);
  // Both renderers use a layered window so the same opacity animation works
  // when GDI+ is unavailable. The fallback still paints through WM_PAINT.
  const DWORD extendedStyle =
      WS_EX_TOOLWINDOW | WS_EX_TOPMOST | WS_EX_NOACTIVATE | WS_EX_LAYERED;
  HWND notification = CreateWindowExW(
      extendedStyle, kNotificationWindowClass, L"", WS_POPUP,
      x, y, layout.width, layout.height, nullptr, nullptr,
      GetModuleHandleW(nullptr), nullptr);
  if (!notification) return;
  g_notificationWindow = notification;
  g_notificationLiquidGlass = useLiquidGlass;
  if (useLiquidGlass) {
    if (!adb_clip_liquid_glass::Render(notification, g_appIcon, layout,
                                       &g_notificationSurface, true, 0)) {
      // Retry once with the rounded GDI window if layered rendering is
      // unavailable on this Windows configuration.
      DestroyWindow(notification);
      g_notificationWindow = nullptr;
      ShowGraphicalNotification(text, sourceApp, false);
      return;
    }
  } else {
    ApplyRoundedWindow(notification, 28, false);
    SetLayeredWindowAttributes(notification, 0, 0, LWA_ALPHA);
  }
  g_notificationPhase = NotificationPhase::Showing;
  g_notificationPhaseStarted = GetTickCount64();
  g_notificationOpacity = 0;
  SetTimer(notification, kNotificationAnimationTimer,
           kNotificationAnimationInterval, nullptr);
  ShowWindow(notification, SW_SHOWNOACTIVATE);
  UpdateWindow(notification);
}

void ShowUsbDebuggingPrompt(const std::wstring& serial) {
  std::wstring body = L"Connect your phone and enable Developer options > USB debugging. ";
  body += L"Then authorize this computer on the phone. The app will sync automatically when USB reconnects.";
  if (!serial.empty()) body = L"Device " + serial + L" needs USB debugging authorization. " + body;
  ShowGraphicalNotification(body, L"Enable USB debugging");
}

void LoadClayIllustration() {
  const HMODULE module = GetModuleHandleW(nullptr);
  HRSRC resource = FindResourceW(module, MAKEINTRESOURCEW(ID_CLAY_ILLUSTRATION), RT_RCDATA);
  if (!resource) return;
  HGLOBAL loaded = LoadResource(module, resource);
  const void* data = loaded ? LockResource(loaded) : nullptr;
  const DWORD size = SizeofResource(module, resource);
  if (!data || !size) return;
  std::vector<uint8_t> bytes(static_cast<const uint8_t*>(data),
                             static_cast<const uint8_t*>(data) + size);
  EncodedToHbitmap(bytes, &g_clayBitmap);
}

void InitializeTheme(HINSTANCE instance) {
  adb_clip_liquid_glass::Initialize();
  LoadClayIllustration();
  g_appIcon = LoadIconW(instance, MAKEINTRESOURCEW(ID_APP_ICON));
  if (!g_appIcon) g_appIcon = LoadIconW(nullptr, IDI_APPLICATION);
  g_windowBrush = CreateSolidBrush(kWindowColor);
  g_panelBrush = CreateSolidBrush(kPanelColor);
  g_buttonBrush = CreateSolidBrush(kButtonColor);
  g_editBrush = CreateSolidBrush(kEditColor);
  const wchar_t* const fontFamily = adb_clip_liquid_glass::NotificationFontFamily();
  g_uiFont = CreateFontW(-14, 0, 0, 0, FW_NORMAL, FALSE, FALSE, FALSE,
                         DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS,
                         DEFAULT_QUALITY, DEFAULT_PITCH | FF_DONTCARE, fontFamily);
  g_titleFont = CreateFontW(-20, 0, 0, 0, FW_SEMIBOLD, FALSE, FALSE, FALSE,
                            DEFAULT_CHARSET, OUT_DEFAULT_PRECIS, CLIP_DEFAULT_PRECIS,
                            DEFAULT_QUALITY, DEFAULT_PITCH | FF_DONTCARE, fontFamily);
}

void CleanupTheme() {
  if (g_windowBrush) DeleteObject(g_windowBrush);
  if (g_panelBrush) DeleteObject(g_panelBrush);
  if (g_buttonBrush) DeleteObject(g_buttonBrush);
  if (g_editBrush) DeleteObject(g_editBrush);
  if (g_uiFont) DeleteObject(g_uiFont);
  if (g_titleFont) DeleteObject(g_titleFont);
  if (g_clayBitmap) DeleteObject(g_clayBitmap);
  g_clayBitmap = nullptr;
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
  if (!item || !item->hDC) return;
  HDC dc = item->hDC;
  RECT rect = item->rcItem;
  FillRectColor(dc, item->rcItem, kWindowColor);
  const int id = GetDlgCtrlID(item->hwndItem);
  const bool activeTab = id >= 111 && id <= 113 && id - 111 == g_currentTab;
  const bool primary = id == 106 || id == 125 || id == 128 || id == 129 || id == 208;
  const bool disabled = (item->itemState & ODS_DISABLED) != 0;
  const bool selected = (item->itemState & ODS_SELECTED) != 0 || activeTab;
  const bool hot = (item->itemState & ODS_HOTLIGHT) != 0;
  const bool green = primary || (selected && !activeTab);
  const COLORREF topColor = disabled ? kPanelColor
      : (green ? kAccentStrong : (selected || hot ? kAccentDark : kButtonColor));
  const COLORREF bottomColor = disabled ? kEditColor
      : (green ? kAccentColor : (selected || hot ? kAccentDark : kButtonColor));
  const COLORREF foreground = disabled ? kMutedTextColor
      : ((primary || (selected && !activeTab)) ? RGB(255, 255, 255) : kTextColor);
  if (adb_clip_liquid_glass::Initialize()) {
    namespace gp = Gdiplus;
    gp::Graphics graphics(dc);
    graphics.SetSmoothingMode(gp::SmoothingModeAntiAlias);
    const gp::REAL x = static_cast<gp::REAL>(rect.left) + 0.5f;
    const gp::REAL y = static_cast<gp::REAL>(rect.top) + 0.5f;
    const gp::REAL width = static_cast<gp::REAL>(rect.right - rect.left) - 1.0f;
    const gp::REAL height = static_cast<gp::REAL>(rect.bottom - rect.top) - 1.0f;
    gp::GraphicsPath path;
    adb_clip_liquid_glass::AddRoundedRect(&path, x, y, width, height,
                                          activeTab ? 18.0f : 14.0f);
    gp::LinearGradientBrush fill(gp::RectF(x, y, width, height),
        adb_clip_liquid_glass::EmeraldColor(topColor),
        adb_clip_liquid_glass::EmeraldColor(bottomColor),
        gp::LinearGradientModeVertical);
    graphics.FillPath(&fill, &path);
    gp::Pen border(adb_clip_liquid_glass::EmeraldColor(
                       disabled ? kMutedTextColor : kAccentColor, 190), 1.2f);
    graphics.DrawPath(&border, &path);
    gp::SolidBrush highlight(gp::Color(55, 255, 255, 255));
    gp::GraphicsPath sheen;
    adb_clip_liquid_glass::AddRoundedRect(&sheen, x + 2, y + 2,
                                          width - 4, height * 0.42f, 12.0f);
    graphics.FillPath(&highlight, &sheen);
    graphics.Flush();
  } else {
    HBRUSH fill = CreateSolidBrush(green ? kAccentStrong : kButtonColor);
    HPEN border = CreatePen(PS_SOLID, 1, disabled ? kMutedTextColor : kBorderColor);
    HGDIOBJ oldBrush = SelectObject(dc, fill);
    HGDIOBJ oldPen = SelectObject(dc, border);
    RoundRect(dc, rect.left, rect.top, rect.right, rect.bottom, 18, 18);
    SelectObject(dc, oldBrush);
    SelectObject(dc, oldPen);
    DeleteObject(fill);
    DeleteObject(border);
  }
  wchar_t text[256] = {};
  GetWindowTextW(item->hwndItem, text, 256);
  SetBkMode(dc, TRANSPARENT);
  SetTextColor(dc, foreground);
  HFONT font = g_uiFont ? g_uiFont : static_cast<HFONT>(GetStockObject(DEFAULT_GUI_FONT));
  HFONT previousFont = static_cast<HFONT>(SelectObject(dc, font));
  RECT textRect = rect;
  InflateRect(&textRect, -5, -2);
  DrawTextW(dc, text, -1, &textRect,
            DT_CENTER | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS);
  SelectObject(dc, previousFont);
}

bool ListItemText(HWND list, int index, std::wstring* text) {
  if (!list || !text) return false;
  const LRESULT length = SendMessageW(list, LB_GETTEXTLEN, index, 0);
  if (length == LB_ERR || length < 0 || length > 1024 * 1024) return false;
  std::wstring value(static_cast<size_t>(length) + 1, L'\0');
  const LRESULT copied = SendMessageW(list, LB_GETTEXT, index,
                                      reinterpret_cast<LPARAM>(value.data()));
  if (copied == LB_ERR) return false;
  value.resize(static_cast<size_t>(copied));
  *text = std::move(value);
  return true;
}

std::wstring SelectedDeviceSerial(HWND list) {
  if (!list) return L"";
  const int selected = static_cast<int>(SendMessageW(list, LB_GETCURSEL, 0, 0));
  if (selected == LB_ERR) return L"";
  std::wstring text;
  if (!ListItemText(list, selected, &text)) return L"";
  const size_t separator = text.find(L"  |  ");
  return text.substr(0, separator);
}

void DrawListItem(const DRAWITEMSTRUCT* item) {
  if (!item || !item->hDC) return;
  // The listbox itself may still have its default white background. Fill the
  // complete item before drawing the rounded row, including empty/error rows.
  FillRectColor(item->hDC, item->rcItem, kPanelColor);
  if (static_cast<int>(item->itemID) < 0) return;
  std::wstring text;
  if (!ListItemText(item->hwndItem, item->itemID, &text)) return;
  RECT rect = item->rcItem;
  InflateRect(&rect, -2, -2);
  const bool selected = (item->itemState & ODS_SELECTED) != 0;
  if (adb_clip_liquid_glass::Initialize()) {
    namespace gp = Gdiplus;
    gp::Graphics graphics(item->hDC);
    graphics.SetSmoothingMode(gp::SmoothingModeAntiAlias);
    const gp::REAL x = static_cast<gp::REAL>(rect.left);
    const gp::REAL y = static_cast<gp::REAL>(rect.top);
    const gp::REAL width = static_cast<gp::REAL>(rect.right - rect.left);
    const gp::REAL height = static_cast<gp::REAL>(rect.bottom - rect.top);
    gp::GraphicsPath path;
    adb_clip_liquid_glass::AddRoundedRect(&path, x, y, width, height, 8.0f);
    const COLORREF fillColor = selected ? kAccentDark
                                        : ((item->itemID & 1) ? kPanelColor : kEditColor);
    gp::SolidBrush fill(adb_clip_liquid_glass::EmeraldColor(fillColor, 235));
    graphics.FillPath(&fill, &path);
    gp::Pen border(adb_clip_liquid_glass::EmeraldColor(
                       selected ? kAccentColor : kBorderColor,
                       selected ? 220 : 65),
                   selected ? 1.4f : 1.0f);
    graphics.DrawPath(&border, &path);
    graphics.Flush();
  } else {
    HBRUSH fill = CreateSolidBrush(selected ? kAccentDark : kPanelColor);
    HPEN border = CreatePen(PS_SOLID, 1, selected ? kAccentColor : kBorderColor);
    HGDIOBJ oldBrush = SelectObject(item->hDC, fill);
    HGDIOBJ oldPen = SelectObject(item->hDC, border);
    RoundRect(item->hDC, rect.left, rect.top, rect.right, rect.bottom, 8, 8);
    SelectObject(item->hDC, oldBrush);
    SelectObject(item->hDC, oldPen);
    DeleteObject(fill);
    DeleteObject(border);
  }
  SetBkMode(item->hDC, TRANSPARENT);
  SetTextColor(item->hDC, selected ? kTextColor : kMutedTextColor);
  HFONT font = g_uiFont ? g_uiFont : static_cast<HFONT>(GetStockObject(DEFAULT_GUI_FONT));
  HFONT previousFont = static_cast<HFONT>(SelectObject(item->hDC, font));
  RECT textRect = rect;
  InflateRect(&textRect, -10, -2);
  DrawTextW(item->hDC, text.c_str(), static_cast<int>(text.size()), &textRect,
            DT_LEFT | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS | DT_NOPREFIX);
  SelectObject(item->hDC, previousFont);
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

void SetMonitoring(bool running);

void RequestScan() {
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    g_state.scanRequested = true;
  }
  g_state.condition.notify_one();
}

void RequestWindowsSync() {
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    g_state.windowsSyncRequested = true;
    g_state.scanRequested = true;
  }
  SetMonitoring(true);
  g_state.condition.notify_one();
}

void RequestAndroidSync(const std::wstring& serial = L"") {
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    g_state.androidSyncRequested = true;
    g_state.androidSyncSerial = serial;
    g_state.scanRequested = true;
  }
  SetMonitoring(true);
  g_state.condition.notify_one();
}

void SetMonitoring(bool running) {
  bool changed = false;
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    changed = g_state.running != running;
    g_state.running = running;
    g_state.scanRequested = true;
    if (changed && running) AddLogLocked(L"Monitoring started. USB devices are rescanned automatically.");
    else if (changed) AddLogLocked(L"Monitoring stopped.");
  }
  g_state.condition.notify_one();
  if (g_window) PostMessageW(g_window, WM_MONITORING_CHANGED, running ? 1 : 0, 0);
}

void RequestManualScan() {
  SetMonitoring(true);
  RequestScan();
}

std::wstring ClipPreview(const adb_clip_sync::ClipboardClip& clip) {
  if (clip.hasImage && clip.hasText && !clip.textUtf8.empty()) {
    return L"Text + image (" + std::to_wstring(clip.imageBytes.size()) + L" bytes)";
  }
  if (clip.hasImage) return L"Image (" + std::to_wstring(clip.imageBytes.size()) + L" bytes)";
  if (!clip.textUtf8.empty()) {
    std::wstring text = Utf8ToWide(clip.textUtf8);
    std::replace(text.begin(), text.end(), L'\n', L' ');
    std::replace(text.begin(), text.end(), L'\r', L' ');
    if (text.size() > 100) text = text.substr(0, 100) + L"...";
    return text;
  }
  return L"Empty clipboard";
}

void QueueNotificationLocked(const adb_clip_sync::ClipboardClip& clip,
                             const std::wstring& source) {
  CopyNotification notification;
  notification.sourceApp = source.empty() ? L"ADB Clipboard" : source;
  notification.hasImage = clip.hasImage;
  if (clip.hasText && !clip.textUtf8.empty()) {
    notification.text = Utf8ToWide(clip.textUtf8);
    if (clip.hasImage) notification.text += L"\n+ image";
  } else if (clip.hasImage) {
    notification.text = L"Image copied (" + std::to_wstring(clip.imageBytes.size()) + L" bytes)";
  } else {
    notification.text = L"Clipboard is empty";
  }
  if (notification.text.size() > 240) notification.text = notification.text.substr(0, 240) + L"...";
  g_state.copyNotifications.push_back(notification);
}

adb_clip_sync::ClipboardClip FilterClipForSettings(
    const adb_clip_sync::ClipboardClip& input, const Settings& settings) {
  adb_clip_sync::ClipboardClip result = input;
  if (!settings.syncImages) {
    result.hasImage = false;
    result.imageEncoding = adb_clip_sync::ImageEncoding::None;
    result.imageBytes.clear();
  }
  return result;
}

bool IsUsbAuthorizationError(const std::wstring& text) {
  std::wstring lowered = text;
  std::transform(lowered.begin(), lowered.end(), lowered.begin(), [](wchar_t ch) {
    return static_cast<wchar_t>(std::towlower(ch));
  });
  return lowered.find(L"unauthorized") != std::wstring::npos ||
         lowered.find(L"offline") != std::wstring::npos ||
         lowered.find(L"no permissions") != std::wstring::npos ||
         lowered.find(L"permission denied") != std::wstring::npos;
}

struct ObservedDevice {
  size_t index = 0;
  std::wstring serial;
  DeviceStatus status;
  adb_clip_sync::ClipboardClip androidClip;
  adb_clip_sync::SyncBaseline preservedSync;
  adb_clip_sync::SyncChanges changes;
  adb_clip_sync::SyncAction action = adb_clip_sync::SyncAction::None;
  bool readSuccess = false;
  bool known = false;
  bool broadcast = false;
  bool conflict = false;
  bool reportError = false;
  bool preserveBaselines = false;
};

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
    const bool windowsSyncRequested = g_state.windowsSyncRequested;
    const bool androidSyncRequested = g_state.androidSyncRequested;
    const std::wstring requestedSerial = g_state.androidSyncSerial;
    g_state.windowsSyncRequested = false;
    g_state.androidSyncRequested = false;
    g_state.androidSyncSerial.clear();
    lock.unlock();

    std::wstring adbError;
    const std::wstring adb = FindAdb(settings.adbPath, &adbError);
    WindowsClipboardReadResult windowsRead = ReadWindowsClipboard();
    adb_clip_sync::ClipboardClip windowsClip = windowsRead.clip;
    adb_clip_sync::ClipboardClip windowsAfter = windowsClip;

    if (adb.empty()) {
      std::lock_guard<std::mutex> stateLock(g_state.mutex);
      for (DeviceStatus& device : g_state.devices) {
        device.state = L"ADB unavailable";
        device.detail = adbError;
      }
      g_state.adbError = adbError;
      g_state.needsUsbDebugging = false;
      g_state.usbPromptRequested = false;
      if (windowsSyncRequested) g_state.windowsSyncRequested = true;
      if (androidSyncRequested) {
        g_state.androidSyncRequested = true;
        g_state.androidSyncSerial = requestedSerial;
      }
      AddLogLocked(adbError);
      PostRefresh();
    } else {
      const ProcessResult devicesProcess = RunProcess(adb, {L"devices", L"-l"}, 6000);
      if (!ProcessSucceeded(devicesProcess)) {
        const std::wstring error = L"Could not query ADB devices: " +
            Utf8ToWide(Trim(devicesProcess.error.empty() ? devicesProcess.output
                                                          : devicesProcess.error));
        std::lock_guard<std::mutex> stateLock(g_state.mutex);
        g_state.adbError = error;
        g_state.needsUsbDebugging = false;
        g_state.usbPromptRequested = false;
        if (windowsSyncRequested) g_state.windowsSyncRequested = true;
        if (androidSyncRequested) {
          g_state.androidSyncRequested = true;
          g_state.androidSyncSerial = requestedSerial;
        }
        AddLogLocked(error);
        PostRefresh();
      } else {
        const std::vector<Device> connected = ParseDevices(devicesProcess.output);
        std::map<std::wstring, DeviceStatus> previous;
        {
          std::lock_guard<std::mutex> stateLock(g_state.mutex);
          for (const DeviceStatus& device : g_state.devices) previous[device.serial] = device;
          g_state.adbError.clear();
        }

        std::vector<DeviceStatus> nextDevices;
        std::map<std::wstring, size_t> connectedIndices;
        size_t onlineCount = 0;
        bool needsUsb = false;
        std::wstring usbSerial;
        for (const Device& device : connected) {
          if (device.state == L"device") ++onlineCount;
          else {
            needsUsb = true;
            if (usbSerial.empty()) usbSerial = device.serial;
          }
          DeviceStatus status;
          const auto old = previous.find(device.serial);
          if (old != previous.end()) status = old->second;
          status.serial = device.serial;
          status.state = device.state == L"device" ? L"Reading" : device.state;
          status.detail = device.state == L"device" ? L"Waiting for clipboard"
                                                    : L"Authorize USB debugging";
          connectedIndices[device.serial] = nextDevices.size();
          nextDevices.push_back(status);
        }
        if (onlineCount == 0) needsUsb = true;

        // Keep disconnected devices and their baselines visible.  In particular,
        // a reconnect must not look like a brand-new device and overwrite Android.
        for (const auto& entry : previous) {
          if (connectedIndices.find(entry.first) != connectedIndices.end()) continue;
          DeviceStatus status = entry.second;
          status.state = L"Disconnected";
          status.detail = L"USB disconnected; synchronization baseline retained";
          nextDevices.push_back(status);
        }

        {
          std::lock_guard<std::mutex> stateLock(g_state.mutex);
          const bool oldNeedsUsb = g_state.needsUsbDebugging;
          g_state.needsUsbDebugging = needsUsb;
          if (needsUsb) {
            g_state.usbPromptRequested = true;
            if (!oldNeedsUsb) g_state.usbPromptShown = false;
            if (!usbSerial.empty()) g_state.usbDevice = usbSerial;
          } else {
            g_state.usbPromptRequested = false;
            g_state.usbPromptShown = false;
            g_state.usbDevice.clear();
          }
          g_state.devices = nextDevices;
        }
        PostRefresh();

        if (onlineCount != 0 && windowsRead.success) {
          std::vector<ObservedDevice> observations;
          for (const Device& device : connected) {
            if (device.state != L"device") continue;
            if (g_closing.load()) break;
            const size_t index = connectedIndices[device.serial];
            DeviceStatus status = nextDevices[index];
            const auto old = previous.find(device.serial);
            const bool known = old != previous.end();
            const bool retryHelper = settings.installHelper &&
                (!known || old->second.state == L"Blocked / error" || old->second.helperFailed);
            if (status.sdk == 0) status.sdk = GetSdkVersion(adb, device.serial);
            std::wstring helperError;
            ClipboardReadResult read = ReadDeviceClipboard(adb, device.serial,
                                                            retryHelper, &helperError);
            status.helperFailed = read.helperFailed;

            ObservedDevice observed;
            observed.index = index;
            observed.serial = device.serial;
            observed.status = status;
            observed.preservedSync = observed.status.sync;
            observed.known = known;
            if (!read.success) {
              observed.status.state = L"Blocked / error";
              observed.status.detail = read.error.empty() ? L"Clipboard access failed" : read.error;
              observed.reportError = !known || old->second.state != observed.status.state ||
                                     old->second.detail != observed.status.detail;
              if (IsUsbAuthorizationError(observed.status.detail)) {
                std::lock_guard<std::mutex> stateLock(g_state.mutex);
                g_state.needsUsbDebugging = true;
                g_state.usbPromptRequested = true;
                g_state.usbPromptShown = false;
                g_state.usbDevice = device.serial;
              }
              if (observed.reportError) {
                std::lock_guard<std::mutex> stateLock(g_state.mutex);
                AddLogLocked(device.serial + L": " + observed.status.detail);
              }
              observations.push_back(std::move(observed));
              nextDevices[index] = observations.back().status;
              continue;
            }

            observed.readSuccess = true;
            observed.androidClip = std::move(read.clip);
            observed.changes = adb_clip_sync::GetSyncChanges(
                observed.status.sync, windowsClip, observed.androidClip);
            // A suppression flag applies to exactly one read-back observation.
            observed.status.sync.suppressNextAndroidChange = false;
            observed.action = adb_clip_sync::ChooseSyncAction(
                observed.changes, observed.status.sync, windowsClip,
                observed.androidClip, false, false);
            observations.push_back(std::move(observed));
          }

          const size_t noDevice = observations.size();
          size_t primary = noDevice;
          bool conflict = false;
          bool automaticHold = false;

          if (androidSyncRequested) {
            // An explicit Android request is scoped to the selected device.  If
            // no selection was made, use the first online device.
            for (size_t i = 0; i < observations.size(); ++i) {
              ObservedDevice& observed = observations[i];
              observed.action = adb_clip_sync::SyncAction::None;
              if (!observed.readSuccess) continue;
              if ((requestedSerial.empty() && primary == noDevice) ||
                  (!requestedSerial.empty() && observed.serial == requestedSerial)) {
                primary = i;
              }
            }
            const bool targetAvailable = primary != noDevice;
            for (size_t i = 0; i < observations.size(); ++i) {
              ObservedDevice& observed = observations[i];
              observed.preserveBaselines =
                  adb_clip_sync::ShouldPreserveBaselineForManualRequest(
                      true, targetAvailable, i == primary, observed.readSuccess);
              if (!observed.preserveBaselines) continue;
              observed.status.state = L"Online";
              observed.status.detail = targetAvailable
                  ? L"Read successfully; manual request scoped to another device"
                  : L"Requested device unavailable; changes left pending";
            }
            if (!targetAvailable) {
              std::lock_guard<std::mutex> stateLock(g_state.mutex);
              AddLogLocked(requestedSerial.empty()
                  ? L"No online Android device is available for Copy to Windows."
                  : L"The selected Android device is not online.");
            } else if (observations[primary].androidClip.HasContent()) {
              observations[primary].action = adb_clip_sync::SyncAction::PullAndroid;
            }
          } else if (windowsSyncRequested) {
            for (ObservedDevice& observed : observations) {
              if (observed.readSuccess) {
                observed.action = windowsClip.HasContent()
                    ? adb_clip_sync::SyncAction::PushWindows
                    : adb_clip_sync::SyncAction::None;
              }
            }
          } else {
            bool windowsChanged = false;
            for (const ObservedDevice& observed : observations) {
              if (observed.readSuccess && observed.changes.windows) windowsChanged = true;
            }
            if (windowsChanged && !windowsClip.HasContent()) {
              // Do not silently clear either clipboard.  Keep the change pending
              // and let the user make an explicit choice instead.
              automaticHold = true;
              for (ObservedDevice& observed : observations) {
                if (observed.readSuccess) observed.action = adb_clip_sync::SyncAction::None;
              }
            } else if (windowsChanged) {
              // Windows has priority when it changed since any device's baseline.
              for (ObservedDevice& observed : observations) {
                if (observed.readSuccess) {
                  observed.action = adb_clip_sync::SyncAction::PushWindows;
                }
              }
            } else {
              std::vector<size_t> pullCandidates;
              for (size_t i = 0; i < observations.size(); ++i) {
                if (observations[i].readSuccess &&
                    observations[i].action == adb_clip_sync::SyncAction::PullAndroid) {
                  pullCandidates.push_back(i);
                }
              }
              // First sight is also a potential conflict when one phone already
              // matches Windows and therefore did not need a Pull action.
              std::vector<size_t> conflictCandidates = pullCandidates;
              for (size_t i = 0; i < observations.size(); ++i) {
                if (observations[i].readSuccess && observations[i].changes.firstSight &&
                    std::find(conflictCandidates.begin(), conflictCandidates.end(), i) ==
                        conflictCandidates.end()) {
                  conflictCandidates.push_back(i);
                }
              }
              bool differentAndroidClips = false;
              for (size_t i = 1; i < conflictCandidates.size(); ++i) {
                if (!adb_clip_sync::SameClipboardClip(
                        observations[conflictCandidates[0]].androidClip,
                        observations[conflictCandidates[i]].androidClip)) {
                  differentAndroidClips = true;
                  break;
                }
              }
              if (differentAndroidClips) {
                conflict = true;
                for (size_t index : conflictCandidates) {
                  observations[index].conflict = true;
                  observations[index].status.state = L"Conflict";
                  observations[index].status.detail =
                      L"Multiple Android clips changed; select one and choose Copy to Windows";
                }
                for (ObservedDevice& observed : observations) {
                  observed.action = adb_clip_sync::SyncAction::None;
                }
                bool alreadyConflict = false;
                for (const auto& entry : previous) {
                  if (entry.second.state == L"Conflict") alreadyConflict = true;
                }
                if (!alreadyConflict) {
                  std::lock_guard<std::mutex> stateLock(g_state.mutex);
                  AddLogLocked(L"Multiple Android clipboard changes need a manual choice.");
                }
              } else if (!pullCandidates.empty()) {
                primary = pullCandidates.front();
                const adb_clip_sync::ClipboardClip& source = observations[primary].androidClip;
                for (size_t i = 0; i < observations.size(); ++i) {
                  if (i == primary || !observations[i].readSuccess) continue;
                  if (adb_clip_sync::SameClipboardClip(observations[i].androidClip, source)) {
                    observations[i].action = adb_clip_sync::SyncAction::None;
                  } else {
                    // After Android -> Windows, propagate the new value to the
                    // other online devices instead of leaving them stale.
                    observations[i].action = adb_clip_sync::SyncAction::PushWindows;
                    observations[i].broadcast = true;
                  }
                }
              }
            }
          }

          auto finishObservation = [&](ObservedDevice& observed,
                                       const adb_clip_sync::ClipboardClip& windowsNow) {
            observed.status.sync.android = observed.androidClip;
            observed.status.sync.hasAndroid = true;
            observed.status.sync.windows = windowsNow;
            observed.status.sync.hasWindows = true;
            observed.status.sync.suppressNextAndroidChange = false;
            nextDevices[observed.index] = observed.status;
          };

          bool pullAttempted = false;
          bool pullDone = false;
          bool primaryHandled = false;
          adb_clip_sync::ClipboardClip pulledClip;
          if (primary != noDevice &&
              observations[primary].action == adb_clip_sync::SyncAction::PullAndroid) {
            pullAttempted = true;
            primaryHandled = true;
            ObservedDevice& observed = observations[primary];
            const adb_clip_sync::ClipboardClip filtered =
                FilterClipForSettings(observed.androidClip, settings);
            if (!filtered.HasContent()) {
              observed.status.state = L"Online";
              observed.status.detail = L"Image sync is disabled; there is no text to copy";
              finishObservation(observed, windowsClip);
            } else if (SetWindowsClipboard(filtered)) {
              // SetWindowsClipboard stores a DIB for encoded Android images.
              // Read the actual Windows representation so the next poll does
              // not mistake PNG-vs-DIB encoding for a new Windows change.
              WindowsClipboardReadResult actualWindows = ReadWindowsClipboard();
              if (actualWindows.success && actualWindows.clip.HasContent()) {
                windowsAfter = actualWindows.clip;
              } else {
                windowsAfter = filtered;
                if (windowsAfter.hasImage &&
                    windowsAfter.imageEncoding != adb_clip_sync::ImageEncoding::Dib) {
                  std::vector<uint8_t> dib;
                  if (EncodedToDib(windowsAfter.imageBytes, &dib)) {
                    windowsAfter.imageEncoding = adb_clip_sync::ImageEncoding::Dib;
                    windowsAfter.imageBytes = std::move(dib);
                  }
                }
              }
              windowsClip = windowsAfter;
              pulledClip = windowsAfter;
              pullDone = true;
              observed.status.state = L"Copied to Windows";
              observed.status.detail = L"Clipboard updated from Android";
              observed.status.sync.retryAndroid = false;
              observed.status.sync.retryWindows = false;
              finishObservation(observed, windowsAfter);
              std::lock_guard<std::mutex> stateLock(g_state.mutex);
              AddLogLocked(L"Copied clipboard from " + observed.serial + L" to Windows.");
            } else {
              const bool reportError = !observed.known ||
                  observed.status.state != L"Clipboard error" ||
                  observed.status.detail != L"Windows rejected the clipboard.";
              observed.status.state = L"Clipboard error";
              observed.status.detail = L"Windows rejected the clipboard.";
              finishObservation(observed, windowsClip);
              observed.status.sync.retryAndroid = true;
              observed.status.sync.retryWindows = false;
              nextDevices[observed.index] = observed.status;
              if (reportError) {
                std::lock_guard<std::mutex> stateLock(g_state.mutex);
                AddLogLocked(observed.serial + L": Windows rejected the clipboard.");
              }
            }
          }

          bool pushSucceeded = false;
          for (size_t observationIndex = 0; observationIndex < observations.size(); ++observationIndex) {
            ObservedDevice& observed = observations[observationIndex];
            if (observationIndex == primary && primaryHandled) continue;
            if (!observed.readSuccess) {
              nextDevices[observed.index] = observed.status;
              continue;
            }
            if (observed.preserveBaselines) {
              // Restore the complete snapshot, including retry and suppression
              // flags, rather than merely skipping the write.
              adb_clip_sync::RestoreBaselineForManualRequest(
                  observed.preserveBaselines, observed.preservedSync,
                  &observed.status.sync);
              nextDevices[observed.index] = observed.status;
              continue;
            }
            if (observed.conflict || conflict) {
              if (observed.conflict) {
                observed.status.state = L"Conflict";
                nextDevices[observed.index] = observed.status;
              } else {
                observed.status.state = L"Online";
                observed.status.detail = L"Read successfully; another device needs a manual choice";
                finishObservation(observed, windowsAfter);
              }
              continue;
            }
            if (automaticHold) {
              observed.status.state = L"Online";
              observed.status.detail = L"Windows clipboard is empty; automatic clearing is disabled";
              nextDevices[observed.index] = observed.status;
              continue;
            }
            if (observed.broadcast && pullAttempted && !pullDone) {
              observed.broadcast = false;
              observed.status.state = L"Online";
              observed.status.detail = L"Broadcast cancelled because Android copy failed";
              finishObservation(observed, windowsAfter);
              nextDevices[observed.index] = observed.status;
              continue;
            }
            if (observed.action == adb_clip_sync::SyncAction::PushWindows) {
              const adb_clip_sync::ClipboardClip& source =
                  (pullDone && observed.broadcast) ? pulledClip : windowsClip;
              const adb_clip_sync::ClipboardClip filtered =
                  FilterClipForSettings(source, settings);
              if (!filtered.HasContent()) {
                observed.status.state = L"Online";
                observed.status.detail = L"Image sync is disabled; there is no text to copy";
                finishObservation(observed, windowsAfter);
              } else {
                std::wstring writeError;
                if (WriteDeviceClipboard(adb, observed.serial, filtered,
                                         settings.installHelper && (!observed.known || observed.status.helperFailed),
                                         &writeError)) {
                  // Read back the actual Android representation.  A DIB sent
                  // from Windows commonly comes back as PNG; using that actual
                  // value prevents an immediate Android -> Windows echo.
                  ClipboardReadResult verified = ReadWithHelper(adb, observed.serial);
                  const bool usable = verified.success &&
                      verified.clip.hasImage == filtered.hasImage &&
                      (filtered.textUtf8.empty() ||
                       (verified.clip.hasText && verified.clip.textUtf8 == filtered.textUtf8));
                  const bool suppress = !usable;
                  observed.androidClip = usable ? verified.clip : filtered;
                  observed.status.state = L"Synced to Android";
                  observed.status.detail = usable
                      ? L"Clipboard updated from Windows"
                      : L"Written; read-back will establish the new baseline";
                  observed.status.sync.retryAndroid = false;
                  observed.status.sync.retryWindows = false;
                  finishObservation(observed, windowsAfter);
                  observed.status.sync.suppressNextAndroidChange = suppress;
                  nextDevices[observed.index] = observed.status;
                  pushSucceeded = true;
                } else {
                  const bool reportError = !observed.known ||
                      observed.status.state != L"Sync error" ||
                      observed.status.detail != writeError;
                  observed.status.state = L"Sync error";
                  observed.status.detail = writeError;
                  finishObservation(observed, windowsAfter);
                  observed.status.sync.retryWindows = true;
                  observed.status.sync.retryAndroid = false;
                  nextDevices[observed.index] = observed.status;
                  if (reportError) {
                    std::lock_guard<std::mutex> stateLock(g_state.mutex);
                    AddLogLocked(observed.serial + L": " + writeError);
                  }
                }
              }
            } else {
              // No write is needed.  Record both observed values so the next
              // pass can detect a genuinely new change on either side.
              observed.status.state = L"Online";
              observed.status.detail = observed.androidClip.HasContent()
                  ? L"Read successfully" : L"Empty clipboard";
              finishObservation(observed, windowsAfter);
            }
            nextDevices[observed.index] = observed.status;
          }

          if (pullDone) {
            const std::wstring source = GetForegroundApp(adb, observations[primary].serial);
            std::lock_guard<std::mutex> stateLock(g_state.mutex);
            QueueNotificationLocked(pulledClip, source);
            if (pushSucceeded) AddLogLocked(L"Synchronized the remaining Android devices.");
          } else if (pushSucceeded) {
            const std::wstring source = GetWindowsForegroundAppName();
            std::lock_guard<std::mutex> stateLock(g_state.mutex);
            QueueNotificationLocked(windowsClip, source);
            AddLogLocked(L"Copied clipboard from Windows to Android.");
          }
        } else {
          if (windowsRead.success) {
            std::lock_guard<std::mutex> stateLock(g_state.mutex);
            g_state.windowsClip = windowsClip;
            g_state.hasWindowsClip = true;
            g_state.lastWindowsClip = windowsClip;
            g_state.hasLastWindowsClip = true;
          } else {
            std::lock_guard<std::mutex> stateLock(g_state.mutex);
            for (size_t i = 0; i < connected.size(); ++i) {
              if (connected[i].state == L"device" && connectedIndices.count(connected[i].serial)) {
                DeviceStatus& status = nextDevices[connectedIndices[connected[i].serial]];
                status.state = L"Clipboard error";
                status.detail = windowsRead.error.empty()
                    ? L"Windows clipboard is unavailable" : windowsRead.error;
              }
            }
          }
        }

        {
          std::lock_guard<std::mutex> stateLock(g_state.mutex);
          if (windowsRead.success) {
            g_state.lastWindowsClip = windowsAfter;
            g_state.hasLastWindowsClip = true;
            g_state.lastWindowsHash = adb_clip_sync::ClipboardHash(windowsAfter);
            g_state.windowsClip = windowsAfter;
            g_state.hasWindowsClip = true;
          }
          g_state.devices = nextDevices;
        }
        PostRefresh();
      }
    }

    lock.lock();
    if (g_state.stop) break;
    g_state.condition.wait_for(lock, std::chrono::milliseconds(settings.intervalMs), [] {
      return g_state.stop || g_state.scanRequested || !g_state.running;
    });
    if (!g_state.stop && g_state.running) g_state.scanRequested = true;
  }
}

adb_clip_sync::ClipboardClip g_previewClip;

void UpdateDeviceDetails() {
  if (!g_window) return;
  const std::wstring serial = SelectedDeviceSerial(GetDlgItem(g_window, 101));
  std::vector<DeviceStatus> devices;
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    devices = g_state.devices;
  }
  std::wstring details;
  for (const DeviceStatus& device : devices) {
    if (!serial.empty() && device.serial != serial) continue;
    if (serial.empty() && !details.empty()) continue;
    details = device.serial + L"\r\n" + device.state;
    if (!device.detail.empty()) details += L"\r\n" + device.detail;
    if (device.sync.hasAndroid) {
      details += L"\r\nLast Android clip: " + ClipPreview(device.sync.android);
    }
    if (!serial.empty()) break;
  }
  HWND control = GetDlgItem(g_window, 132);
  if (control) SetWindowTextW(control, details.c_str());
}

void ShowUsbDebuggingPrompt(const std::wstring& serial);

void RefreshWindow() {
  if (!g_window) return;
  std::vector<DeviceStatus> devices;
  std::vector<LogEntry> logs;
  std::vector<CopyNotification> copyNotifications;
  std::wstring adbError;
  std::wstring usbDevice;
  adb_clip_sync::ClipboardClip windowsClip;
  bool hasWindowsClip = false;
  bool running = false;
  bool usbPrompt = false;
  bool usbPromptShown = false;
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    devices = g_state.devices;
    logs = g_state.logs;
    copyNotifications = g_state.copyNotifications;
    g_state.copyNotifications.clear();
    adbError = g_state.adbError;
    running = g_state.running;
    windowsClip = g_state.windowsClip;
    hasWindowsClip = g_state.hasWindowsClip;
    usbDevice = g_state.usbDevice;
    usbPrompt = g_state.usbPromptRequested && !g_state.usbPromptShown;
    usbPromptShown = g_state.usbPromptShown;
    if (usbPrompt) g_state.usbPromptShown = true;
  }
  (void)usbPromptShown;

  const HWND list = GetDlgItem(g_window, 101);
  const HWND log = GetDlgItem(g_window, 102);
  const HWND status = GetDlgItem(g_window, 103);
  if (list) {
    const std::wstring selectedSerial = SelectedDeviceSerial(list);
    SendMessageW(list, WM_SETREDRAW, FALSE, 0);
    const int count = static_cast<int>(SendMessageW(list, LB_GETCOUNT, 0, 0));
    for (int i = count - 1; i >= 0; --i) SendMessageW(list, LB_DELETESTRING, i, 0);
    for (const DeviceStatus& device : devices) {
      std::wstring line = device.serial + L"  |  " + device.state;
      if (!device.detail.empty()) line += L"  |  " + device.detail;
      if (device.sync.hasAndroid) line += L"  |  " + ClipPreview(device.sync.android);
      SendMessageW(list, LB_ADDSTRING, 0, reinterpret_cast<LPARAM>(line.c_str()));
    }
    int selectedIndex = LB_ERR;
    for (size_t i = 0; i < devices.size(); ++i) {
      if (!selectedSerial.empty() && devices[i].serial == selectedSerial) {
        selectedIndex = static_cast<int>(i);
        break;
      }
    }
    if (selectedIndex == LB_ERR && !devices.empty()) selectedIndex = 0;
    if (selectedIndex != LB_ERR) SendMessageW(list, LB_SETCURSEL, selectedIndex, 0);
    SendMessageW(list, WM_SETREDRAW, TRUE, 0);
    InvalidateRect(list, nullptr, TRUE);
    UpdateDeviceDetails();
  }
  if (log) {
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
  }
  if (status) {
    std::wstring statusText = running ? L"Monitoring: ON" : L"Monitoring: OFF";
    if (!adbError.empty()) statusText += L"  |  " + adbError;
    else if (devices.empty()) statusText += L"  |  No online ADB devices";
    else statusText += L"  |  " + std::to_wstring(devices.size()) + L" device(s)";
    SetWindowTextW(status, statusText.c_str());
  }
  HWND toggle = GetDlgItem(g_window, 104);
  if (toggle) {
    SetWindowTextW(toggle, running ? L"Stop" : L"Start");
    InvalidateRect(toggle, nullptr, TRUE);
  }

  if (g_currentTab == 0) {
    g_previewClip = hasWindowsClip ? windowsClip : adb_clip_sync::ClipboardClip{};
    HWND text = GetDlgItem(g_window, 120);
    if (text) {
      SendMessageW(text, EM_SETLIMITTEXT, 16 * 1024 * 1024, 0);
      SetWindowTextW(text, hasWindowsClip ? Utf8ToWide(windowsClip.textUtf8).c_str() : L"");
    }
    HWND imageInfo = GetDlgItem(g_window, 122);
    if (imageInfo) {
      std::wstring info = L"No image in clipboard";
      if (hasWindowsClip && windowsClip.hasImage) {
        info = L"Image ready  |  " + std::to_wstring(windowsClip.imageBytes.size()) + L" bytes";
      }
      SetWindowTextW(imageInfo, info.c_str());
    }
    InvalidateRect(GetDlgItem(g_window, 121), nullptr, TRUE);
  }

  for (const CopyNotification& notification : copyNotifications) {
    ShowGraphicalNotification(notification.text, notification.sourceApp);
  }
  if (usbPrompt) ShowUsbDebuggingPrompt(usbDevice);
}

INT_PTR CALLBACK AboutDialogProc(HWND dialog, UINT message, WPARAM wParam,
                                 LPARAM lParam) {
  bool themeHandled = false;
  const LRESULT themeResult =
      HandleDarkTheme(message, wParam, lParam, &themeHandled);
  if (themeHandled) return themeResult;
  switch (message) {
    case WM_ERASEBKGND: {
      HDC dc = reinterpret_cast<HDC>(wParam);
      bool releaseDc = false;
      if (!dc) {
        dc = GetDC(dialog);
        releaseDc = dc != nullptr;
      }
      FillClientBackground(dialog, dc);
      if (releaseDc) ReleaseDC(dialog, dc);
      return TRUE;
    }
    case WM_PAINT:
      PaintWindowBackground(dialog);
      return TRUE;
    case WM_INITDIALOG: {
      ApplyDialogTheme(dialog);
      ApplyRoundedWindow(dialog);
      SetWindowTextW(GetDlgItem(dialog, 301), kAppName);
      const std::wstring subtitle =
          L"Version " + std::wstring(kVersion) + L"  |  Clay Mint  |  Liquid Glass";
      SetWindowTextW(GetDlgItem(dialog, 302), subtitle.c_str());
      SetWindowTextW(GetDlgItem(dialog, 304), kCreatorName);
      SetWindowTextW(GetDlgItem(dialog, 306), kRepositoryUrl);
      if (g_appIcon) {
        SendMessageW(GetDlgItem(dialog, 300), STM_SETICON,
                     reinterpret_cast<WPARAM>(g_appIcon), 0);
        SendMessageW(dialog, WM_SETICON, ICON_BIG,
                     reinterpret_cast<LPARAM>(g_appIcon));
        SendMessageW(dialog, WM_SETICON, ICON_SMALL,
                     reinterpret_cast<LPARAM>(g_appIcon));
      }
      SendMessageW(dialog, DM_SETDEFID, IDOK, 0);
      InvalidateRect(dialog, nullptr, TRUE);
      return TRUE;
    }
    case WM_SIZE:
      ApplyRoundedWindow(dialog);
      return 0;
    case WM_DRAWITEM: {
      const DRAWITEMSTRUCT* item = reinterpret_cast<DRAWITEMSTRUCT*>(lParam);
      if (item && item->CtlType == ODT_BUTTON) {
        DrawDarkButton(item);
        return TRUE;
      }
      break;
    }
    case WM_COMMAND:
      if (LOWORD(wParam) == IDOK || LOWORD(wParam) == IDCANCEL) {
        EndDialog(dialog, LOWORD(wParam));
        return TRUE;
      }
      if (LOWORD(wParam) == 306) {  // Repository link
        ShellExecuteW(dialog, L"open", kRepositoryUrl, nullptr, nullptr,
                      SW_SHOWNORMAL);
        return TRUE;
      }
      break;
  }
  return FALSE;
}

void DrawImagePreview(HDC dc, const RECT& rect) {
  if (!dc) return;
  FillRectColor(dc, rect, kPanelColor);
  RECT inner = rect;
  InflateRect(&inner, -10, -10);
  if (!g_previewClip.hasImage) {
    SetBkMode(dc, TRANSPARENT);
    SetTextColor(dc, kMutedTextColor);
    DrawTextW(dc, L"No image in clipboard", -1, &inner,
              DT_CENTER | DT_VCENTER | DT_SINGLELINE);
    return;
  }
  HBITMAP bitmap = nullptr;
  if (g_previewClip.imageEncoding == adb_clip_sync::ImageEncoding::Dib) {
    DibToHbitmap(g_previewClip.imageBytes, &bitmap);
  } else {
    EncodedToHbitmap(g_previewClip.imageBytes, &bitmap);
  }
  if (!bitmap) {
    SetBkMode(dc, TRANSPARENT);
    SetTextColor(dc, kMutedTextColor);
    DrawTextW(dc, L"Image preview unavailable", -1, &inner,
              DT_CENTER | DT_VCENTER | DT_WORDBREAK);
    return;
  }
  BITMAP value = {};
  GetObjectW(bitmap, sizeof(value), &value);
  HDC memory = CreateCompatibleDC(dc);
  HGDIOBJ previous = memory ? SelectObject(memory, bitmap) : nullptr;
  if (memory && value.bmWidth > 0 && value.bmHeight > 0) {
    const double scale = std::min(
        static_cast<double>(inner.right - inner.left) / value.bmWidth,
        static_cast<double>(inner.bottom - inner.top) / value.bmHeight);
    const int width = std::max(1, static_cast<int>(value.bmWidth * scale));
    const int height = std::max(1, static_cast<int>(value.bmHeight * scale));
    const int x = inner.left + (inner.right - inner.left - width) / 2;
    const int y = inner.top + (inner.bottom - inner.top - height) / 2;
    SetStretchBltMode(dc, HALFTONE);
    StretchBlt(dc, x, y, width, height, memory, 0, 0,
               value.bmWidth, value.bmHeight, SRCCOPY);
  }
  if (memory) {
    SelectObject(memory, previous);
    DeleteDC(memory);
  }
  DeleteObject(bitmap);
  HPEN border = CreatePen(PS_SOLID, 1, kBorderColor);
  HGDIOBJ oldPen = SelectObject(dc, border);
  HGDIOBJ oldBrush = SelectObject(dc, GetStockObject(HOLLOW_BRUSH));
  RoundRect(dc, rect.left, rect.top, rect.right, rect.bottom, 22, 22);
  SelectObject(dc, oldBrush);
  SelectObject(dc, oldPen);
  DeleteObject(border);
}

void DrawClayIllustration(HDC dc, const RECT& rect) {
  if (!dc) return;
  FillRectColor(dc, rect, kPanelColor);
  RECT inner = rect;
  InflateRect(&inner, -8, -8);
  if (g_clayBitmap) {
    BITMAP value = {};
    GetObjectW(g_clayBitmap, sizeof(value), &value);
    HDC memory = CreateCompatibleDC(dc);
    HGDIOBJ previous = memory ? SelectObject(memory, g_clayBitmap) : nullptr;
    if (memory && value.bmWidth > 0 && value.bmHeight > 0) {
      const double scale = std::min(
          static_cast<double>(inner.right - inner.left) / value.bmWidth,
          static_cast<double>(inner.bottom - inner.top) / value.bmHeight);
      const int width = std::max(1, static_cast<int>(value.bmWidth * scale));
      const int height = std::max(1, static_cast<int>(value.bmHeight * scale));
      const int x = inner.left + (inner.right - inner.left - width) / 2;
      const int y = inner.top + (inner.bottom - inner.top - height) / 2;
      SetStretchBltMode(dc, HALFTONE);
      StretchBlt(dc, x, y, width, height, memory, 0, 0,
                 value.bmWidth, value.bmHeight, SRCCOPY);
    }
    if (memory) {
      SelectObject(memory, previous);
      DeleteDC(memory);
    }
  } else {
    SetBkMode(dc, TRANSPARENT);
    SetTextColor(dc, kMutedTextColor);
    DrawTextW(dc, L"Android  |  ADB  |  Windows", -1, &inner,
              DT_CENTER | DT_VCENTER | DT_SINGLELINE);
  }
}

void SavePreviewImage() {
  if (!g_previewClip.hasImage) {
    ShowGraphicalNotification(L"There is no image in the Windows clipboard.", L"Clipboard");
    return;
  }
  wchar_t file[MAX_PATH] = L"clipboard-image.png";
  OPENFILENAMEW dialog = {};
  dialog.lStructSize = sizeof(dialog);
  dialog.hwndOwner = g_window;
  dialog.lpstrFilter = L"PNG image\0*.png\0All files\0*.*\0";
  dialog.lpstrFile = file;
  dialog.nMaxFile = MAX_PATH;
  dialog.lpstrDefExt = L"png";
  dialog.Flags = OFN_OVERWRITEPROMPT | OFN_PATHMUSTEXIST;
  if (!GetSaveFileNameW(&dialog)) return;
  std::vector<uint8_t> bytes;
  bool ok = false;
  if (g_previewClip.imageEncoding == adb_clip_sync::ImageEncoding::Dib) {
    ok = DibToPng(g_previewClip.imageBytes, &bytes);
  } else {
    HBITMAP bitmap = nullptr;
    if (EncodedToHbitmap(g_previewClip.imageBytes, &bitmap)) {
      ok = HbitmapToPng(bitmap, &bytes);
      DeleteObject(bitmap);
    }
  }
  if (!ok || bytes.empty() || !WriteBinaryFile(file, bytes.data(), bytes.size())) {
    MessageBoxW(g_window, L"Could not save the clipboard image as PNG.", kAppName, MB_ICONWARNING);
  }
}

void LoadSettingsIntoControls() {
  if (!g_window) return;
  const Settings settings = LoadSettings();
  SetWindowTextW(GetDlgItem(g_window, 201), settings.adbPath.c_str());
  SetWindowTextW(GetDlgItem(g_window, 202), std::to_wstring(settings.intervalMs).c_str());
  CheckDlgButton(g_window, 203, settings.autoStart ? BST_CHECKED : BST_UNCHECKED);
  CheckDlgButton(g_window, 204, settings.installHelper ? BST_CHECKED : BST_UNCHECKED);
  CheckDlgButton(g_window, 207, settings.syncImages ? BST_CHECKED : BST_UNCHECKED);
}

void ApplySettingsFromControls() {
  if (!g_window) return;
  Settings settings;
  wchar_t buffer[1024] = {};
  GetWindowTextW(GetDlgItem(g_window, 201), buffer, 1024);
  settings.adbPath = buffer;
  GetWindowTextW(GetDlgItem(g_window, 202), buffer, 1024);
  const std::wstring intervalText(buffer);
  size_t consumed = 0;
  int interval = 0;
  try {
    interval = std::stoi(intervalText, &consumed);
  } catch (...) {
    consumed = 0;
  }
  if (consumed != intervalText.size() || interval < 500 || interval > 30000) {
    MessageBoxW(g_window, L"Enter a polling interval from 500 to 30000 milliseconds.",
                kAppName, MB_ICONWARNING);
    return;
  }
  settings.intervalMs = interval;
  settings.autoStart = IsDlgButtonChecked(g_window, 203) == BST_CHECKED;
  settings.installHelper = IsDlgButtonChecked(g_window, 204) == BST_CHECKED;
  settings.syncImages = IsDlgButtonChecked(g_window, 207) == BST_CHECKED;
  SaveSettings(settings);
  std::wstring startupError;
  if (!SetAutoStart(settings.autoStart, &startupError)) {
    ShowGraphicalNotification(startupError, L"Settings");
  }
  {
    std::lock_guard<std::mutex> lock(g_state.mutex);
    g_state.settings = settings;
    g_state.scanRequested = true;
  }
  g_state.condition.notify_one();
  ShowGraphicalNotification(L"Settings saved. USB synchronization will use these values.", L"Settings");
}

void ResetSettingsControls() {
  if (!g_window) return;
  const Settings defaults;
  SetWindowTextW(GetDlgItem(g_window, 201), L"");
  SetWindowTextW(GetDlgItem(g_window, 202), std::to_wstring(defaults.intervalMs).c_str());
  CheckDlgButton(g_window, 203, defaults.autoStart ? BST_CHECKED : BST_UNCHECKED);
  CheckDlgButton(g_window, 204, defaults.installHelper ? BST_CHECKED : BST_UNCHECKED);
  CheckDlgButton(g_window, 207, defaults.syncImages ? BST_CHECKED : BST_UNCHECKED);
  ApplySettingsFromControls();
}

void BrowseAdb() {
  wchar_t file[MAX_PATH] = {};
  OPENFILENAMEW dialog = {};
  dialog.lStructSize = sizeof(dialog);
  dialog.hwndOwner = g_window;
  dialog.lpstrFilter = L"ADB executable\0adb.exe\0All files\0*.*\0";
  dialog.lpstrFile = file;
  dialog.nMaxFile = MAX_PATH;
  dialog.Flags = OFN_FILEMUSTEXIST | OFN_PATHMUSTEXIST;
  dialog.lpstrDefExt = L"exe";
  if (GetOpenFileNameW(&dialog)) SetWindowTextW(GetDlgItem(g_window, 201), file);
}

void ShowTab(int tab) {
  if (!g_window || tab < 0 || tab > 2) return;
  g_currentTab = tab;
  const int contentIds[] = {
      101, 102, 104, 106, 108, 120, 121, 122, 123, 124, 125, 126, 127, 128, 129,
      130, 131, 132, 133, 201, 202, 203, 204, 205, 206, 207, 208, 209, 210, 211};
  for (int id : contentIds) {
    HWND control = GetDlgItem(g_window, id);
    if (control) ShowWindow(control, SW_HIDE);
  }
  auto show = [&](std::initializer_list<int> ids) {
    for (int id : ids) {
      HWND control = GetDlgItem(g_window, id);
      if (control) ShowWindow(control, SW_SHOW);
    }
  };
  if (tab == 0) {
    show({105, 128, 120, 121, 122, 123, 124, 125, 127});
  } else if (tab == 1) {
    show({101, 102, 104, 105, 106, 108, 126, 129, 130, 131, 132, 133});
  } else {
    show({105, 201, 202, 203, 204, 205, 206, 207, 208, 209, 210, 211});
    LoadSettingsIntoControls();
  }
  for (int i = 0; i < 3; ++i) {
    HWND tabButton = GetDlgItem(g_window, 111 + i);
    if (tabButton) {
      SendMessageW(tabButton, BM_SETSTATE, i == tab, 0);
      InvalidateRect(tabButton, nullptr, TRUE);
    }
  }
  InvalidateRect(g_window, nullptr, TRUE);
  RefreshWindow();
}

void CreateControls(HWND window) {
  const HFONT font = g_uiFont ? g_uiFont : static_cast<HFONT>(GetStockObject(DEFAULT_GUI_FONT));
  auto label = [&](int id, int x, int y, int width, int height, const wchar_t* text) {
    HWND control = CreateWindowW(L"STATIC", text, WS_CHILD | WS_VISIBLE,
                                 x, y, width, height, window, reinterpret_cast<HMENU>(id),
                                 nullptr, nullptr);
    SendMessageW(control, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
  };
  auto button = [&](int id, int x, int y, int width, int height, const wchar_t* text) {
    HWND control = CreateWindowW(L"BUTTON", text,
                                 WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_OWNERDRAW |
                                 ((id >= 111 && id <= 113) ? BS_PUSHLIKE : 0),
                                 x, y, width, height, window, reinterpret_cast<HMENU>(id),
                                 nullptr, nullptr);
    SendMessageW(control, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
  };
  auto edit = [&](int id, int x, int y, int width, int height, bool readOnly, bool multiline) {
    DWORD style = WS_CHILD | WS_VISIBLE | WS_BORDER | ES_AUTOHSCROLL |
                  (readOnly ? 0 : WS_TABSTOP) | (id == 202 ? ES_NUMBER : 0);
    if (readOnly) style |= ES_READONLY;
    if (multiline) style |= ES_MULTILINE | ES_AUTOVSCROLL | WS_VSCROLL;
    HWND control = CreateWindowW(L"EDIT", L"", style, x, y, width, height, window,
                                 reinterpret_cast<HMENU>(id), nullptr, nullptr);
    SendMessageW(control, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
    if (id == 202) SendMessageW(control, EM_SETLIMITTEXT, 5, 0);
  };
  auto checkbox = [&](int id, int x, int y, int width, const wchar_t* text) {
    HWND control = CreateWindowW(L"BUTTON", text,
                                 WS_CHILD | WS_VISIBLE | WS_TABSTOP | BS_AUTOCHECKBOX,
                                 x, y, width, 26, window, reinterpret_cast<HMENU>(id),
                                 nullptr, nullptr);
    SendMessageW(control, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
  };

  HWND iconControl = CreateWindowW(L"STATIC", L"", WS_CHILD | WS_VISIBLE | SS_ICON,
                                   20, 14, 38, 38, window, nullptr, nullptr, nullptr);
  if (g_appIcon) SendMessageW(iconControl, STM_SETICON, reinterpret_cast<WPARAM>(g_appIcon), 0);
  label(109, 68, 17, 280, 30, L"ADB Clipboard");
  if (g_titleFont) SendMessageW(GetDlgItem(window, 109), WM_SETFONT,
                                reinterpret_cast<WPARAM>(g_titleFont), TRUE);
  button(111, 350, 14, 130, 38, L"Clipboard");
  button(112, 492, 14, 130, 38, L"Devices");
  button(113, 634, 14, 130, 38, L"Settings");
  button(110, 866, 14, 110, 38, L"About");
  label(105, 22, 62, 900, 24, L"Clipboard, devices and settings  |  automatic USB sync");

  // Devices tab.
  HWND list = CreateWindowW(L"LISTBOX", L"",
      WS_CHILD | WS_VISIBLE | WS_VSCROLL | WS_BORDER | LBS_NOTIFY | LBS_HASSTRINGS | LBS_OWNERDRAWFIXED,
      20, 100, 600, 190, window, reinterpret_cast<HMENU>(101), nullptr, nullptr);
  SendMessageW(list, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);
  CreateWindowW(L"STATIC", L"", WS_CHILD | WS_VISIBLE | SS_OWNERDRAW,
                640, 100, 320, 165, window, reinterpret_cast<HMENU>(133), nullptr, nullptr);
  label(131, 640, 270, 320, 24, L"USB debugging and sync status");
  edit(132, 640, 298, 320, 82, true, true);
  button(104, 20, 310, 120, 36, L"Stop");
  button(106, 150, 310, 130, 36, L"Sync now");
  button(126, 290, 310, 150, 36, L"Test connection");
  button(129, 450, 310, 180, 36, L"Copy selected to Windows");
  label(108, 20, 395, 500, 24, L"Activity log");
  HWND log = CreateWindowW(L"LISTBOX", L"",
      WS_CHILD | WS_VISIBLE | WS_VSCROLL | WS_BORDER | LBS_NOTIFY | LBS_HASSTRINGS | LBS_OWNERDRAWFIXED,
      20, 425, 940, 195, window, reinterpret_cast<HMENU>(102), nullptr, nullptr);
  SendMessageW(log, WM_SETFONT, reinterpret_cast<WPARAM>(font), TRUE);

  // Clipboard tab: the edit is deliberately read-only and scrollable so the
  // complete clip is visible rather than a truncated preview.
  label(123, 20, 82, 600, 24, L"Full clipboard text (read-only)");
  edit(120, 20, 110, 600, 350, true, true);
  CreateWindowW(L"STATIC", L"", WS_CHILD | WS_VISIBLE | SS_OWNERDRAW | WS_BORDER,
                640, 110, 320, 240, window, reinterpret_cast<HMENU>(121), nullptr, nullptr);
  label(122, 640, 360, 320, 24, L"No image in clipboard");
  button(124, 20, 490, 130, 36, L"Refresh");
  button(125, 160, 490, 180, 36, L"Copy to Windows");
  button(128, 350, 490, 150, 36, L"Sync now");
  button(127, 510, 490, 150, 36, L"Save image");

  // Settings tab.
  label(206, 20, 100, 700, 24, L"ADB executable (optional)");
  edit(201, 20, 128, 700, 28, false, false);
  button(205, 740, 128, 120, 30, L"Browse...");
  label(211, 20, 178, 300, 24, L"Poll interval (milliseconds)");
  edit(202, 20, 208, 150, 28, false, false);
  checkbox(203, 20, 258, 360, L"Start automatically with Windows");
  checkbox(204, 20, 294, 360, L"Install the Android helper on new devices");
  checkbox(207, 20, 330, 360, L"Synchronize clipboard images");
  button(208, 20, 380, 170, 36, L"Apply settings");
  button(209, 200, 380, 170, 36, L"Reset defaults");
  label(210, 20, 440, 900, 70,
        L"USB debugging: Developer options > USB debugging > authorize this computer. "
        "The app rescans at startup and after USB arrival/removal.");

  label(103, 20, 650, 940, 24, L"Monitoring: OFF");
  ShowTab(g_currentTab);
}

LRESULT CALLBACK WindowProc(HWND window, UINT message, WPARAM wParam, LPARAM lParam) {
  bool themeHandled = false;
  const LRESULT themeResult = HandleDarkTheme(message, wParam, lParam, &themeHandled);
  if (themeHandled) return themeResult;
  switch (message) {
    case WM_ERASEBKGND: {
      HDC dc = reinterpret_cast<HDC>(wParam);
      bool releaseDc = false;
      if (!dc) { dc = GetDC(window); releaseDc = dc != nullptr; }
      FillClientBackground(window, dc);
      if (releaseDc) ReleaseDC(window, dc);
      return 1;
    }
    case WM_PAINT:
      return PaintWindowBackground(window);
    case WM_CREATE: {
      g_window = window;
      InitCommonControls();
      RegisterTrayIcon(window);
      ApplyRoundedWindow(window);
      CreateControls(window);
      std::wstring setupError;
      if (EnsureEmbeddedFiles(&setupError)) {
        std::lock_guard<std::mutex> lock(g_state.mutex);
        AddLogLocked(L"Bundled ADB and clipboard helper files are ready.");
      } else {
        std::lock_guard<std::mutex> lock(g_state.mutex);
        AddLogLocked(setupError);
      }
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
        g_state.windowsSyncRequested = false;
        AddLogLocked(L"Application started. USB devices will synchronize automatically.");
      }
      SetMonitoring(true);
      if (!g_worker.joinable()) g_worker = std::thread(WorkerMain);
      return 0;
    }
    case WM_COMMAND:
      if (HIWORD(wParam) == LBN_SELCHANGE && LOWORD(wParam) == 101) {
        UpdateDeviceDetails();
        return 0;
      }
      switch (LOWORD(wParam)) {
        case 104: {
          bool running = false;
          { std::lock_guard<std::mutex> lock(g_state.mutex); running = g_state.running; }
          SetMonitoring(!running);
          return 0;
        }
        case 106:
        case 128:
          RequestWindowsSync();
          return 0;
        case 107:
          ShowTab(2);
          return 0;
        case 110:
          DialogBoxParamW(GetModuleHandleW(nullptr), MAKEINTRESOURCEW(201), window,
                          AboutDialogProc, 0);
          return 0;
        case 111: ShowTab(0); return 0;
        case 112: ShowTab(1); return 0;
        case 113: ShowTab(2); return 0;
        case 124:
          RequestManualScan();
          return 0;
        case 125:
          RequestAndroidSync(SelectedDeviceSerial(GetDlgItem(window, 101)));
          return 0;
        case 129:
          RequestAndroidSync(SelectedDeviceSerial(GetDlgItem(window, 101)));
          return 0;
        case 126:
          RequestManualScan();
          return 0;
        case 127:
          SavePreviewImage();
          return 0;
        case 205:
          BrowseAdb();
          return 0;
        case 208:
          ApplySettingsFromControls();
          return 0;
        case 209:
          ResetSettingsControls();
          return 0;
      }
      break;
    case WM_REFRESH:
    case WM_MONITORING_CHANGED:
      RefreshWindow();
      return 0;
    case WM_SCAN_NOW:
      RequestScan();
      return 0;
    case WM_SIZE:
      ApplyRoundedWindow(window);
      return 0;
    case WM_MEASUREITEM: {
      MEASUREITEMSTRUCT* measure = reinterpret_cast<MEASUREITEMSTRUCT*>(lParam);
      if (measure && measure->CtlType == ODT_LISTBOX) {
        measure->itemHeight = 32;
        return TRUE;
      }
      break;
    }
    case WM_DRAWITEM: {
      const DRAWITEMSTRUCT* item = reinterpret_cast<DRAWITEMSTRUCT*>(lParam);
      if (item && item->CtlType == ODT_BUTTON) {
        DrawDarkButton(item);
        return TRUE;
      }
      if (item && item->CtlType == ODT_LISTBOX) {
        DrawListItem(item);
        return TRUE;
      }
      if (item && item->CtlType == ODT_STATIC && item->CtlID == 121) {
        DrawImagePreview(item->hDC, item->rcItem);
        return TRUE;
      }
      if (item && item->CtlType == ODT_STATIC && item->CtlID == 133) {
        DrawClayIllustration(item->hDC, item->rcItem);
        return TRUE;
      }
      break;
    }
    case WM_DEVICECHANGE:
      if (wParam == DBT_DEVICEARRIVAL) RequestScan();
      else if (wParam == DBT_DEVICEREMOVECOMPLETE || wParam == DBT_DEVNODES_CHANGED) RequestScan();
      return 0;
    case WM_TRAYICON: {
      const UINT mouseMessage = static_cast<UINT>(lParam & 0xFFFF);
      if (mouseMessage == WM_LBUTTONDBLCLK) RestoreMainWindow(window);
      else if (mouseMessage == WM_RBUTTONUP || mouseMessage == WM_CONTEXTMENU) ShowTrayMenu(window);
      return 0;
    }
    case WM_CLOSE:
      ShowWindow(window, SW_HIDE);
      return 0;
    case WM_EXIT_APPLICATION:
      RequestApplicationExit(window);
      return 0;
    case WM_DESTROY:
      g_closing = true;
      {
        std::lock_guard<std::mutex> lock(g_state.mutex);
        g_state.stop = true;
        g_state.running = false;
      }
      g_state.condition.notify_all();
      if (g_trayMenuOwner) {
        HWND owner = g_trayMenuOwner;
        g_trayMenuOwner = nullptr;
        DestroyWindow(owner);
      }
      RemoveTrayIcon();
      if (g_window == window) g_window = nullptr;
      if (g_notificationWindow) {
        DestroyWindow(g_notificationWindow);
        g_notificationWindow = nullptr;
      }
      PostQuitMessage(0);
      return 0;
  }
  return DefWindowProcW(window, message, wParam, lParam);
}

LRESULT CALLBACK TrayMenuOwnerProc(HWND window, UINT message,
                                   WPARAM wParam, LPARAM lParam) {
  if (message == WM_CLOSE) {
    ShowWindow(window, SW_HIDE);
    return 0;
  }
  if (message == WM_DESTROY && g_trayMenuOwner == window) {
    g_trayMenuOwner = nullptr;
  }
  return DefWindowProcW(window, message, wParam, lParam);
}

ATOM RegisterTrayMenuOwnerClass(HINSTANCE instance) {
  WNDCLASSEXW windowClass = {};
  windowClass.cbSize = sizeof(windowClass);
  windowClass.lpfnWndProc = TrayMenuOwnerProc;
  windowClass.hInstance = instance;
  windowClass.lpszClassName = kTrayMenuOwnerClass;
  return RegisterClassExW(&windowClass);
}

ATOM RegisterAppWindowClass(HINSTANCE instance) {
  WNDCLASSEXW windowClass = {};
  windowClass.cbSize = sizeof(windowClass);
  windowClass.style = CS_HREDRAW | CS_VREDRAW;
  windowClass.lpfnWndProc = WindowProc;
  windowClass.hInstance = instance;
  windowClass.hCursor = LoadCursor(nullptr, IDC_ARROW);
  windowClass.hbrBackground = nullptr;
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
  RegisterNotificationWindowClass(instance);
  RegisterTrayMenuOwnerClass(instance);
  RegisterAppWindowClass(instance);
  HWND window = CreateWindowExW(WS_EX_APPWINDOW, kWindowClass, kAppName, WS_OVERLAPPEDWINDOW,
                                CW_USEDEFAULT, CW_USEDEFAULT, 1040, 780, nullptr, nullptr,
                                instance, nullptr);
  if (!window) {
    MessageBoxW(nullptr, L"Could not create the application window.", kAppName, MB_ICONERROR);
    adb_clip_liquid_glass::Shutdown();
    CleanupTheme();
    CoUninitialize();
    return 1;
  }
  ApplyRoundedWindow(window);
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
  adb_clip_liquid_glass::Shutdown();
  CleanupTheme();
  CoUninitialize();
  return static_cast<int>(message.wParam);
}
