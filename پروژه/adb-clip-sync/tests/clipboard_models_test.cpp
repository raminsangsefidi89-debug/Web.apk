#include "../src/clipboard_models.h"

#include <cassert>
#include <cstdint>
#include <iostream>
#include <string>

using adb_clip_sync::ClipboardClip;
using adb_clip_sync::HelperProtocolResult;
using adb_clip_sync::ParseHelperProtocol;
using adb_clip_sync::SyncBaseline;

int main() {
  ClipboardClip empty;
  ClipboardClip text;
  text.hasText = true;
  text.textUtf8 = "line one\nline two: \xD9\x85\xD8\xB1\xD8\xAD\xD9\x85";
  ClipboardClip same = text;
  assert(empty.IsEmpty());
  assert(text.HasContent());
  assert(adb_clip_sync::SameClipboardClip(text, same));
  same.textUtf8 += "changed";
  assert(!adb_clip_sync::SameClipboardClip(text, same));

  ClipboardClip image;
  image.hasImage = true;
  image.imageEncoding = adb_clip_sync::ImageEncoding::Encoded;
  image.imageBytes = {0, 1, 2, 255, 0, 10};
  assert(image.HasContent());
  assert(!adb_clip_sync::SameClipboardClip(text, image));
  ClipboardClip both = text;
  both.hasImage = true;
  both.imageEncoding = image.imageEncoding;
  both.imageBytes = image.imageBytes;
  assert(both.HasContent());
  ClipboardClip bothSame = both;
  assert(adb_clip_sync::SameClipboardClip(both, bothSame));
  bothSame.imageBytes[2] = 9;
  assert(!adb_clip_sync::SameClipboardClip(both, bothSame));
  assert(adb_clip_sync::ClipboardHash(both) != adb_clip_sync::ClipboardHash(bothSame));

  using adb_clip_sync::SyncAction;
  adb_clip_sync::SyncBaseline baseline;
  adb_clip_sync::SyncChanges changes = adb_clip_sync::GetSyncChanges(baseline, text, image);
  assert(changes.firstSight && !changes.windows && !changes.android);
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, text, image, false, false) ==
         SyncAction::PullAndroid);
  baseline.hasAndroid = true;
  baseline.android = image;
  baseline.hasWindows = true;
  baseline.windows = text;
  changes = adb_clip_sync::GetSyncChanges(baseline, text, image);
  assert(!changes.firstSight && !changes.windows && !changes.android);
  ClipboardClip newWindows = text;
  newWindows.textUtf8 += " Windows";
  changes = adb_clip_sync::GetSyncChanges(baseline, newWindows, image);
  assert(changes.windows && !changes.android);
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, newWindows, image, false, false) ==
         SyncAction::PushWindows);
  ClipboardClip newAndroid = image;
  newAndroid.imageBytes[0] = 9;
  changes = adb_clip_sync::GetSyncChanges(baseline, text, newAndroid);
  assert(!changes.windows && changes.android);
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, text, newAndroid, false, false) ==
         SyncAction::PullAndroid);
  changes = adb_clip_sync::GetSyncChanges(baseline, newWindows, newAndroid);
  assert(changes.windows && changes.android);
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, newWindows, newAndroid, false, false) ==
         SyncAction::PushWindows);
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, newWindows, newAndroid, true, false) ==
         SyncAction::PushWindows);
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, newWindows, newAndroid, false, true) ==
         SyncAction::PullAndroid);
  baseline.retryWindows = true;
  changes = adb_clip_sync::GetSyncChanges(baseline, text, image);
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, text, image, false, false) ==
         SyncAction::PushWindows);
  baseline.retryWindows = false;
  baseline.retryAndroid = true;
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, text, image, false, false) ==
         SyncAction::PullAndroid);

  // A read-back suppression consumes one observation without creating an echo.
  baseline.retryAndroid = false;
  baseline.suppressNextAndroidChange = true;
  changes = adb_clip_sync::GetSyncChanges(baseline, text, newAndroid);
  assert(!changes.android);
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, text, newAndroid, false, false) ==
         SyncAction::None);
  baseline.suppressNextAndroidChange = false;

  // Empty clips are observed, but are never automatically written as a clear.
  ClipboardClip emptyWindows;
  baseline.hasWindows = true;
  baseline.windows = text;
  baseline.hasAndroid = true;
  baseline.android = image;
  changes = adb_clip_sync::GetSyncChanges(baseline, emptyWindows, image);
  assert(changes.windows);
  assert(adb_clip_sync::ChooseSyncAction(changes, baseline, emptyWindows, image, false, false) ==
         SyncAction::None);

  // A manual request never acknowledges another device's pending change.
  // Preserve the complete baseline, including retry/suppression state.
  SyncBaseline preserved;
  preserved.hasWindows = true;
  preserved.windows = text;
  preserved.hasAndroid = true;
  preserved.android = image;
  preserved.retryWindows = true;
  preserved.retryAndroid = true;
  preserved.suppressNextAndroidChange = true;
  SyncBaseline current = preserved;
  current.windows = newWindows;
  current.android = newAndroid;
  current.retryWindows = false;
  current.retryAndroid = false;
  current.suppressNextAndroidChange = false;
  assert(adb_clip_sync::ShouldPreserveBaselineForManualRequest(
      true, false, false, true));
  adb_clip_sync::RestoreBaselineForManualRequest(
      true, preserved, &current);
  assert(adb_clip_sync::SameClipboardClip(current.windows, preserved.windows));
  assert(adb_clip_sync::SameClipboardClip(current.android, preserved.android));
  assert(current.hasWindows == preserved.hasWindows);
  assert(current.hasAndroid == preserved.hasAndroid);
  assert(current.retryWindows == preserved.retryWindows);
  assert(current.retryAndroid == preserved.retryAndroid);
  assert(current.suppressNextAndroidChange ==
         preserved.suppressNextAndroidChange);
  assert(adb_clip_sync::ShouldPreserveBaselineForManualRequest(
      true, true, false, true));
  assert(!adb_clip_sync::ShouldPreserveBaselineForManualRequest(
      true, true, true, true));
  assert(!adb_clip_sync::ShouldPreserveBaselineForManualRequest(
      true, false, false, false));
  assert(!adb_clip_sync::ShouldPreserveBaselineForManualRequest(
      false, false, false, true));
  current = preserved;
  current.android = newAndroid;
  adb_clip_sync::RestoreBaselineForManualRequest(
      false, preserved, &current);
  assert(!adb_clip_sync::SameClipboardClip(current.android, preserved.android));

  const std::string wire =
      "ADB_CLIP_V2 TEXT 12\r\nADB_CLIP_V2 IMAGE 6\r\n";
  HelperProtocolResult parsed = ParseHelperProtocol(wire);
  assert(parsed.valid);
  assert(!parsed.hasError);
  assert(parsed.records.size() == 2);
  assert(parsed.records[0].type == adb_clip_sync::HelperRecordType::Text);
  assert(parsed.records[0].size == 12);
  assert(parsed.records[1].type == adb_clip_sync::HelperRecordType::Image);
  assert(parsed.records[1].size == 6);
  assert(adb_clip_sync::IsReadResponse(parsed));
  assert(!adb_clip_sync::IsReadResponse(ParseHelperProtocol(
      "ADB_CLIP_V2 TEXT 1\nADB_CLIP_V2 TEXT 2\n")));
  assert(!adb_clip_sync::IsReadResponse(ParseHelperProtocol(
      "ADB_CLIP_V2 EMPTY\nADB_CLIP_V2 TEXT 1\n")));
  assert(!adb_clip_sync::IsReadResponse(ParseHelperProtocol(
      "ADB_CLIP_V2 OK BOTH\nADB_CLIP_V2 TEXT 1\n")));
  assert(adb_clip_sync::IsWriteResponse(
      ParseHelperProtocol("ADB_CLIP_V2 OK BOTH\n"), "OK BOTH"));
  assert(!adb_clip_sync::IsWriteResponse(
      ParseHelperProtocol("ADB_CLIP_V2 OK TEXT\n"), "OK BOTH"));
  assert(!adb_clip_sync::IsWriteResponse(
      ParseHelperProtocol("ADB_CLIP_V2 EMPTY\n"), "OK BOTH"));

  parsed = ParseHelperProtocol("ADB_CLIP_V2 EMPTY\n");
  assert(parsed.valid && parsed.records.size() == 1);
  assert(parsed.records[0].type == adb_clip_sync::HelperRecordType::Empty);
  parsed = ParseHelperProtocol("ADB_CLIP_V2 OK IMAGE\n");
  assert(parsed.valid && parsed.records[0].type == adb_clip_sync::HelperRecordType::Ok);
  parsed = ParseHelperProtocol("ADB_CLIP_V2 OK BOTH\n");
  assert(parsed.valid && parsed.records[0].type == adb_clip_sync::HelperRecordType::Ok);
  parsed = ParseHelperProtocol("ADB_CLIP_V2 VERSION 2\n");
  assert(parsed.valid && parsed.records[0].type == adb_clip_sync::HelperRecordType::Version);

  parsed = ParseHelperProtocol("ADB_CLIP_V2 ERROR denied\n");
  assert(!parsed.valid && parsed.hasError);
  assert(parsed.error == "denied");
  assert(!ParseHelperProtocol("ordinary clipboard text\n").valid);
  assert(!ParseHelperProtocol("ADB_CLIP_V2 TEXT nope\n").valid);
  assert(!ParseHelperProtocol("ADB_CLIP_V2 IMAGE -1\n").valid);
  assert(!ParseHelperProtocol("ADB_CLIP_V2 IMAGE 18000000\n").valid);
  assert(!ParseHelperProtocol("ADB_CLIP_V2 IMAGE 999999999999999999999999\n").valid);
  assert(!ParseHelperProtocol("ADB_CLIP_V2 TEXT 1\nunknown\n").valid);

  std::cout << "clipboard model tests passed\n";
  return 0;
}
