#pragma once

#include <algorithm>
#include <cctype>
#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

// A small, bounds-checked reader for the subset of Android Parcel used by
// IClipboard.getPrimaryClip. It deliberately does not guess at printable text:
// unknown layouts and styled spans are rejected so metadata is never copied.
namespace adb_clip_parcel {

struct ReadResult {
  bool success = false;
  bool empty = false;
  std::wstring text;
  std::wstring error;
};

class Reader {
 public:
  explicit Reader(const std::vector<uint8_t>& bytes) : bytes_(bytes) {}

  size_t position() const { return position_; }
  size_t remaining() const { return bytes_.size() - position_; }

  bool ReadI32(int32_t* value) {
    uint32_t word = 0;
    if (!ReadU32(&word)) return false;
    *value = static_cast<int32_t>(word);
    return true;
  }

  bool ReadU32(uint32_t* value) {
    if (remaining() < 4) return Fail(L"Unexpected end of Parcel.");
    *value = static_cast<uint32_t>(bytes_[position_]) |
             (static_cast<uint32_t>(bytes_[position_ + 1]) << 8) |
             (static_cast<uint32_t>(bytes_[position_ + 2]) << 16) |
             (static_cast<uint32_t>(bytes_[position_ + 3]) << 24);
    position_ += 4;
    return true;
  }

  bool Skip(size_t count) {
    if (count > remaining()) return Fail(L"Unexpected end of Parcel.");
    position_ += count;
    return true;
  }

  bool ReadString16(std::wstring* value, bool* isNull = nullptr) {
    int32_t length = 0;
    if (!ReadI32(&length)) return false;
    if (length == -1) {
      if (isNull) *isNull = true;
      value->clear();
      return true;
    }
    if (length < 0 || static_cast<size_t>(length) > remaining() / 2) {
      return Fail(L"Invalid UTF-16 string length in Parcel.");
    }
    const size_t dataBytes = static_cast<size_t>(length) * 2;
    const size_t padded = Align4(dataBytes + 2);
    if (padded > remaining()) return Fail(L"Truncated UTF-16 string in Parcel.");
    value->clear();
    value->reserve(length);
    for (int32_t i = 0; i < length; ++i) {
      const size_t at = position_ + static_cast<size_t>(i) * 2;
      const uint16_t unit = static_cast<uint16_t>(bytes_[at] |
                                                  (bytes_[at + 1] << 8));
      value->push_back(static_cast<wchar_t>(unit));
    }
    position_ += dataBytes;
    if (isNull) *isNull = false;
    return Skip(padded - dataBytes);
  }

  bool ReadString8(std::wstring* value, bool* isNull = nullptr) {
    int32_t length = 0;
    if (!ReadI32(&length)) return false;
    if (length == -1) {
      if (isNull) *isNull = true;
      value->clear();
      return true;
    }
    if (length < 0 || static_cast<size_t>(length) > remaining()) {
      return Fail(L"Invalid UTF-8 string length in Parcel.");
    }
    const size_t dataBytes = static_cast<size_t>(length);
    const size_t padded = Align4(dataBytes + 1);
    if (padded > remaining()) return Fail(L"Truncated UTF-8 string in Parcel.");
    std::wstring decoded;
    if (!DecodeModifiedUtf8(bytes_.data() + position_, dataBytes, &decoded)) {
      return Fail(L"Invalid modified UTF-8 string in Parcel.");
    }
    *value = decoded;
    position_ += dataBytes;
    if (isNull) *isNull = false;
    return Skip(padded - dataBytes);
  }

  bool SkipStringList(bool* hasPlainText = nullptr) {
    if (hasPlainText) *hasPlainText = false;
    int32_t count = 0;
    if (!ReadI32(&count)) return false;
    if (count == -1) return true;  // null list
    if (count < 0 || count > 4096) return Fail(L"Invalid string list in Parcel.");
    for (int32_t i = 0; i < count; ++i) {
      std::wstring value;
      if (!ReadString16(&value)) return false;
      if (hasPlainText && value == L"text/plain") *hasPlainText = true;
    }
    return true;
  }

  bool SkipBundle() {
    int32_t length = 0;
    if (!ReadI32(&length)) return false;
    if (length == -1) return true;  // null bundle
    if (length < 0 || static_cast<size_t>(length) > remaining()) {
      return Fail(L"Invalid bundle length in Parcel.");
    }
    if (length == 0) return true;
    if (length % 4 != 0) return Fail(L"Invalid bundle length in Parcel.");
    // BaseBundle stores a four-byte magic followed by `length` payload bytes.
    uint32_t magic = 0;
    if (!ReadU32(&magic)) return false;
    if (magic != 0x4c444e42 && magic != 0x4c444e44) {
      return Fail(L"Invalid bundle magic in Parcel.");
    }
    return Skip(static_cast<size_t>(length));
  }

  bool ReadCharSequence(std::wstring* value, bool utf8String,
                        bool* styled = nullptr) {
    int32_t kind = 0;
    if (!ReadI32(&kind)) return false;
    if (kind != 0 && kind != 1) return Fail(L"Unknown CharSequence kind in Parcel.");
    bool isNull = false;
    const bool ok = utf8String ? ReadString8(value, &isNull)
                               : ReadString16(value, &isNull);
    if (!ok) return false;
    if (styled) *styled = kind == 0;
    // A styled value has additional span records after its string. The caller
    // rejects it rather than attempting to skip an unknown span layout.
    if (kind == 0) return Fail(L"Styled clipboard text requires the device helper.");
    if (isNull) value->clear();
    return true;
  }

  const std::wstring& error() const { return error_; }

 private:
  static size_t Align4(size_t value) { return (value + 3) & ~size_t{3}; }

  bool Fail(const wchar_t* message) {
    if (error_.empty()) error_ = message;
    return false;
  }

  static bool DecodeModifiedUtf8(const uint8_t* data, size_t size,
                                 std::wstring* output) {
    output->clear();
    size_t at = 0;
    while (at < size) {
      const uint8_t first = data[at++];
      uint32_t unit = 0;
      if ((first & 0x80) == 0) {
        unit = first;
      } else if ((first & 0xe0) == 0xc0) {
        if (at >= size || (data[at] & 0xc0) != 0x80) return false;
        unit = (static_cast<uint32_t>(first & 0x1f) << 6) |
               static_cast<uint32_t>(data[at++] & 0x3f);
        // Modified UTF-8 uses C0 80 for U+0000; other overlong forms are invalid.
        if (unit < 0x80 && unit != 0) return false;
      } else if ((first & 0xf0) == 0xe0) {
        if (at + 1 >= size || (data[at] & 0xc0) != 0x80 ||
            (data[at + 1] & 0xc0) != 0x80) return false;
        unit = (static_cast<uint32_t>(first & 0x0f) << 12) |
               (static_cast<uint32_t>(data[at] & 0x3f) << 6) |
               static_cast<uint32_t>(data[at + 1] & 0x3f);
        at += 2;
        if (unit < 0x800) return false;
      } else {
        // Java's modified UTF-8 represents supplementary characters as a
        // surrogate pair, not as a four-byte UTF-8 sequence.
        return false;
      }
      output->push_back(static_cast<wchar_t>(unit));
    }
    return true;
  }

  const std::vector<uint8_t>& bytes_;
  size_t position_ = 0;
  std::wstring error_;
};

inline int HexDigit(char ch) {
  if (ch >= '0' && ch <= '9') return ch - '0';
  if (ch >= 'a' && ch <= 'f') return ch - 'a' + 10;
  if (ch >= 'A' && ch <= 'F') return ch - 'A' + 10;
  return -1;
}

inline bool ReadHexWord(const std::string& line, size_t* at, uint32_t* value) {
  while (*at < line.size() && (line[*at] == ' ' || line[*at] == '\t')) ++*at;
  if (*at + 8 > line.size()) return false;
  if (*at + 8 < line.size()) {
    const char delimiter = line[*at + 8];
    if (delimiter != ' ' && delimiter != '\t' && delimiter != '\r' &&
        delimiter != '\'' && delimiter != ')') return false;
  }
  uint32_t result = 0;
  for (size_t i = 0; i < 8; ++i) {
    const int digit = HexDigit(line[*at + i]);
    if (digit < 0) return false;
    result = (result << 4) | static_cast<uint32_t>(digit);
  }
  *at += 8;
  *value = result;
  return true;
}

inline void AppendServiceWord(std::vector<uint8_t>* bytes, uint32_t word) {
  // `service` prints each little-endian Parcel word as a big-endian hex number.
  bytes->push_back(static_cast<uint8_t>(word & 0xff));
  bytes->push_back(static_cast<uint8_t>((word >> 8) & 0xff));
  bytes->push_back(static_cast<uint8_t>((word >> 16) & 0xff));
  bytes->push_back(static_cast<uint8_t>((word >> 24) & 0xff));
}

inline bool DecodeServiceOutput(const std::string& output, std::vector<uint8_t>* bytes,
                                std::wstring* error) {
  bytes->clear();
  size_t start = 0;
  while (start <= output.size()) {
    const size_t end = output.find('\n', start);
    const std::string line = output.substr(
        start, end == std::string::npos ? std::string::npos : end - start);
    start = end == std::string::npos ? output.size() + 1 : end + 1;

    size_t at = std::string::npos;
    const size_t colon = line.find(':');
    const size_t offset = line.find("0x");
    if (colon != std::string::npos && offset != std::string::npos && offset < colon) {
      at = colon + 1;
    } else {
      const size_t parcel = line.find("Parcel(");
      if (parcel != std::string::npos) at = parcel + 7;
    }
    if (at == std::string::npos) continue;

    // A normal dump has four words per line. The single-line form has one or
    // more words immediately after "Parcel(". Stop at the ASCII rendering.
    for (int wordIndex = 0; wordIndex < 4; ++wordIndex) {
      size_t wordAt = at;
      uint32_t word = 0;
      if (!ReadHexWord(line, &wordAt, &word)) break;
      AppendServiceWord(bytes, word);
      if (bytes->size() > 4 * 1024 * 1024) {
        *error = L"ADB clipboard response is too large.";
        return false;
      }
      at = wordAt;
    }
  }
  if (bytes->empty()) {
    *error = L"ADB returned no readable Parcel data.";
    return false;
  }
  return true;
}

inline ReadResult ParseClipData(Reader* reader, int sdk) {
  ReadResult result;
  std::wstring ignored;
  // ClipDescription.label
  if (!reader->ReadCharSequence(&ignored, sdk >= 11)) {
    result.error = reader->error();
    return result;
  }
  // ClipDescription.mimeTypes. HTML, URIs, intents, and other clip types are
  // deliberately not interpreted as plain text.
  bool hasPlainText = false;
  if (!reader->SkipStringList(&hasPlainText)) {
    result.error = reader->error();
    return result;
  }
  if (!hasPlainText) {
    result.error = L"Clipboard does not contain plain text; use the device helper for this clip.";
    return result;
  }
  // ClipDescription.extras
  if (!reader->SkipBundle()) {
    result.error = reader->error();
    return result;
  }
  if (sdk >= 9 && !reader->Skip(8)) {  // timestamp
    result.error = reader->error();
    return result;
  }
  if (sdk >= 12) {
    // styled flag, classification status, and confidence Bundle
    if (!reader->Skip(4) || !reader->Skip(4) || !reader->SkipBundle()) {
      result.error = reader->error();
      return result;
    }
  }
  uint32_t hasIcon = 0;
  if (!reader->ReadU32(&hasIcon)) {
    result.error = reader->error();
    return result;
  }
  if (hasIcon != 0) {
    result.error = L"Clipboard contains an icon; use the device helper for this clip.";
    return result;
  }
  uint32_t itemCount = 0;
  if (!reader->ReadU32(&itemCount)) {
    result.error = reader->error();
    return result;
  }
  if (itemCount > 4096) {
    result.error = L"Invalid ClipData item count.";
    return result;
  }
  if (itemCount == 0) {
    result.success = true;
    result.empty = true;
    return result;
  }
  // Only item zero is needed. Do not parse its HTML, Intent, Uri, ActivityInfo,
  // or TextLinks fields; stopping here avoids interpreting object payloads as text.
  if (!reader->ReadCharSequence(&result.text, sdk >= 11)) {
    result.error = reader->error();
    result.text.clear();
    return result;
  }
  result.success = true;
  result.empty = result.text.empty();
  return result;
}

inline ReadResult ParseClipboardResponse(const std::vector<uint8_t>& bytes, int sdk) {
  ReadResult result;
  Reader reader(bytes);
  int32_t exception = 0;
  if (!reader.ReadI32(&exception)) {
    result.error = reader.error();
    return result;
  }
  if (exception != 0) {
    std::wstring message;
    reader.ReadString16(&message);  // Binder exception message, if present.
    result.error = L"Android clipboard service rejected the read";
    if (!message.empty()) result.error += L": " + message;
    return result;
  }
  int32_t hasClip = 0;
  if (!reader.ReadI32(&hasClip)) {
    result.error = reader.error();
    return result;
  }
  if (hasClip == 0) {
    result.success = true;
    result.empty = true;
    return result;
  }
  if (hasClip != 1) {
    result.error = L"Invalid ClipData presence marker in ADB response.";
    return result;
  }
  return ParseClipData(&reader, sdk);
}

}  // namespace adb_clip_parcel
