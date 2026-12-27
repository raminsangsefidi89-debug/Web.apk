#include "../src/parcel_reader.h"
#include "../src/clipboard_service.h"
#include "../src/source_app.h"
#include "../src/text_transport.h"

#include <cassert>
#include <cstdio>
#include <iostream>
#include <string>
#include <vector>

using adb_clip_parcel::DecodeServiceOutput;
using adb_clip_parcel::ParseClipboardResponse;
using adb_clip_sync::MakeClipboardServiceCall;

static void Put32(std::vector<uint8_t>* b, uint32_t v) {
  b->push_back(v & 0xff);
  b->push_back((v >> 8) & 0xff);
  b->push_back((v >> 16) & 0xff);
  b->push_back((v >> 24) & 0xff);
}

static void Put64(std::vector<uint8_t>* b, uint64_t v) {
  Put32(b, static_cast<uint32_t>(v));
  Put32(b, static_cast<uint32_t>(v >> 32));
}

static void Pad4(std::vector<uint8_t>* b) {
  while (b->size() % 4) b->push_back(0);
}

static void Put16(std::vector<uint8_t>* b, const std::wstring& value) {
  Put32(b, static_cast<uint32_t>(value.size()));
  for (wchar_t ch : value) {
    const uint16_t unit = static_cast<uint16_t>(ch);
    b->push_back(unit & 0xff);
    b->push_back(unit >> 8);
  }
  b->push_back(0);
  b->push_back(0);
  Pad4(b);
}

static void Put8(std::vector<uint8_t>* b, const std::vector<uint8_t>& value) {
  Put32(b, static_cast<uint32_t>(value.size()));
  b->insert(b->end(), value.begin(), value.end());
  b->push_back(0);
  Pad4(b);
}

static void PutChar16(std::vector<uint8_t>* b, const std::wstring& value) {
  Put32(b, 1);
  Put16(b, value);
}

static void PutChar8(std::vector<uint8_t>* b, const std::vector<uint8_t>& value) {
  Put32(b, 1);
  Put8(b, value);
}

static std::vector<uint8_t> MakeClip(int sdk, const std::wstring& label,
                                     const std::wstring& text,
                                     const std::wstring& mime = L"text/plain") {
  std::vector<uint8_t> b;
  Put32(&b, 0);  // Binder: no exception
  Put32(&b, 1);  // non-null ClipData
  if (sdk >= 11) PutChar8(&b, {'l', 'a', 'b', 'e', 'l'});
  else PutChar16(&b, label);
  Put32(&b, 1);  // one MIME type
  Put16(&b, mime);
  Put32(&b, 0xffffffff);  // null extras bundle
  if (sdk >= 9) Put64(&b, 0);  // timestamp
  if (sdk >= 12) {
    Put32(&b, 0);  // styled flag
    Put32(&b, 0);  // classification
    Put32(&b, 0xffffffff);  // null confidence bundle
  }
  Put32(&b, 0);  // no icon
  Put32(&b, 1);  // one item
  if (sdk >= 11) {
    std::vector<uint8_t> utf8;
    for (wchar_t ch : text) {
      const uint16_t unit = static_cast<uint16_t>(ch);
      if (unit < 0x80) {
        utf8.push_back(unit);
      } else if (unit < 0x800) {
        utf8.push_back(0xc0 | (unit >> 6));
        utf8.push_back(0x80 | (unit & 0x3f));
      } else {
        utf8.push_back(0xe0 | (unit >> 12));
        utf8.push_back(0x80 | ((unit >> 6) & 0x3f));
        utf8.push_back(0x80 | (unit & 0x3f));
      }
    }
    PutChar8(&b, utf8);
  } else {
    PutChar16(&b, text);
  }
  return b;
}

static std::string Dump(const std::vector<uint8_t>& bytes) {
  std::string out = "Result: Parcel(\n";
  for (size_t at = 0; at < bytes.size(); at += 16) {
    char line[256] = {};
    std::snprintf(line, sizeof(line), "0x%08x: ", static_cast<unsigned>(at));
    out += line;
    for (size_t i = at; i < std::min(at + 16, bytes.size()); i += 4) {
      uint32_t word = 0;
      for (size_t j = 0; j < 4 && i + j < bytes.size(); ++j) {
        word |= static_cast<uint32_t>(bytes[i + j]) << (j * 8);
      }
      char wordText[16] = {};
      std::snprintf(wordText, sizeof(wordText), "%08x ", word);
      out += wordText;
    }
    out += "'................'\n";
  }
  out += ")";
  return out;
}

static void CheckText(int sdk) {
  std::wstring expected;
  expected.push_back(L'A');
  expected.push_back(0);
  expected.push_back(0x20ac);
  expected.push_back(0xd83d);
  expected.push_back(0xdc4b);
  const auto bytes = MakeClip(sdk, L"METADATA MUST NOT BE COPIED", expected);
  std::vector<uint8_t> decoded;
  std::wstring error;
  assert(DecodeServiceOutput(Dump(bytes), &decoded, &error));
  assert(decoded == bytes);
  const auto result = ParseClipboardResponse(decoded, sdk);
  assert(result.success);
  assert(!result.empty);
  assert(result.text == expected);
  assert(result.text.find(L"METADATA") == std::wstring::npos);
}

static void CheckServiceCalls() {
  const std::vector<std::wstring> prefix = {L"service", L"call", L"clipboard"};
  std::vector<std::wstring> expected = prefix;
  expected.insert(expected.end(), {L"2", L"s16", L"com.android.shell"});
  assert(MakeClipboardServiceCall(8) == expected);

  expected = prefix;
  expected.insert(expected.end(), {L"3", L"s16", L"com.android.shell"});
  assert(MakeClipboardServiceCall(9) == expected);

  expected = prefix;
  expected.insert(expected.end(), {L"3", L"s16", L"com.android.shell", L"i32", L"0"});
  assert(MakeClipboardServiceCall(10) == expected);
  assert(MakeClipboardServiceCall(11) == expected);

  expected = prefix;
  expected.insert(expected.end(), {L"4", L"s16", L"com.android.shell", L"i32", L"0"});
  assert(MakeClipboardServiceCall(12) == expected);
  assert(MakeClipboardServiceCall(13) == expected);

  expected = prefix;
  expected.insert(expected.end(), {L"4", L"s16", L"com.android.shell", L"s16", L"",
                                   L"i32", L"0", L"i32", L"0"});
  assert(MakeClipboardServiceCall(14) == expected);
  assert(MakeClipboardServiceCall(15) == expected);
  assert(MakeClipboardServiceCall(0).empty());
}

static void CheckSourceAndTransport() {
  using adb_clip_sync::ExtractForegroundPackage;
  using adb_clip_sync::MakeHelperWriteCommand;
  using adb_clip_sync::ShellSingleQuote;

  assert(ExtractForegroundPackage(
             "mResumedActivity: ActivityRecord{abc u0 com.example.app/.Main}\n") ==
         "com.example.app");
  assert(ExtractForegroundPackage(
             "topResumedActivity=ActivityRecord{abc u0 org.example/.Main}\n") ==
         "org.example");
  assert(ExtractForegroundPackage(
             "mCurrentFocus=Window{abc u0 com.example.app/com.example.app.Main}\n") ==
         "com.example.app");
  assert(ExtractForegroundPackage("mResumedActivity: null\n").empty());
  assert(ExtractForegroundPackage("no activity here\n").empty());

  assert(ShellSingleQuote(L"hello world") == L"'hello world'");
  assert(ShellSingleQuote(L"a'b") == L"'a'\\''b'");
  assert(ShellSingleQuote(L"line1\nline2") == L"'line1\nline2'");
  assert(MakeHelperWriteCommand(L"hello") ==
         L"/data/local/tmp/adb_clip_sync 'hello'");
}

int main() {
  CheckServiceCalls();
  CheckText(9);
  CheckText(14);
  CheckSourceAndTransport();

  std::vector<uint8_t> empty = {0, 0, 0, 0, 0, 0, 0, 0};
  auto emptyResult = ParseClipboardResponse(empty, 14);
  assert(emptyResult.success && emptyResult.empty);

  std::vector<uint8_t> denied;
  Put32(&denied, 0xfffffffe);  // SecurityException
  Put16(&denied, L"Unknown package");
  auto deniedResult = ParseClipboardResponse(denied, 14);
  assert(!deniedResult.success);
  assert(deniedResult.error.find(L"Unknown package") != std::wstring::npos);

  auto truncated = ParseClipboardResponse({0, 0, 0}, 14);
  assert(!truncated.success);

  const auto nonText = MakeClip(14, L"label", L"not plain text", L"image/png");
  const auto nonTextResult = ParseClipboardResponse(nonText, 14);
  assert(!nonTextResult.success);
  assert(!nonTextResult.empty);

  std::vector<uint8_t> badDump;
  std::wstring badDumpError;
  assert(!DecodeServiceOutput("Result: Parcel(0000000g 00000000 '........')",
                              &badDump, &badDumpError));

  std::vector<uint8_t> singleLine;
  std::wstring singleLineError;
  assert(DecodeServiceOutput("Result: Parcel(00000000 00000000 '........')",
                             &singleLine, &singleLineError));
  assert(singleLine.size() == 8);
  assert(ParseClipboardResponse(singleLine, 14).success);

  std::cout << "parcel reader and source/transport tests passed\n";
  return 0;
}
