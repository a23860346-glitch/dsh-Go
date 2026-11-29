# Android 10 note images: findings and verification boundary

Baseline: `android10-note-photo`, commit `292308aa3330d2ea81e96b86b10ebbaf708dc2ca`. Target: MIX 2S / Android 10. No physical device was connected during this work.

The old `legacyNotePhoto` validated `target(cap)` before hiding the controls. Its hide receipt was unused, and `TreeCapture` inferred overlay ownership from root package names; an unavailable root caused refusal. The 1 px keep-awake window was missing from control identity and paired hiding. The latter is corrected, including creation while hidden. These findings do not establish which specific window caused each historical error; there is no original window snapshot proving that attribution.

More fundamentally, Android 10 AOSP `AccessibilityController.WindowsForAccessibilityObserver.windowMattersToAccessibility` excludes `FLAG_NOT_TOUCHABLE` windows except the dock divider. `computeWindowBoundsInScreen` reports touchable-region bounds, not the complete visible surface bounds. Consequently an accessibility enumeration cannot attest every display pixel, and a known overlay whose touchable bounds miss the photo may still draw over it. A local hidden-View ID receipt does not attest the compositor or other applications' layers.

Sources: [Android 10 AOSP](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android10-release/services/core/java/com/android/server/wm/AccessibilityController.java), [MediaProjection documentation](https://developer.android.com/media/grow/media-projection). Android 10 has no Android 14 single-app projection capability. No root, Shizuku, connector or privilege changes are introduced.

The API 29 MCP path therefore no longer calls display projection. `takeOne` is deprecated at error level to prevent accidental remote reuse. Existing OS consent, foreground service, notification stop, screen-off revocation and timeout remain; settings identify consent as diagnostic only. Granting consent does not attest unknown layers.

The replacement is an explicit single-image share: gallery system share → DSH native preview → local confirmation → memory-only single-use JPEG → next explicit `screen(image=true)` while on a readable, permitted Xiaohongshu note. The preview shows the exact re-encoded bytes that will be sent. It uses a secure window and rejects obscured and partially obscured confirmation touches. No screenshot is taken, no coordinate witness is created, and the file is explicitly not asserted to belong to the current note.

Only `ACTION_SEND` with one `content://` image is accepted. JPEG/PNG/WebP input is limited to 12 MB and 32 million pixels, sampled to a maximum edge of 1600; JPEG output is limited to 4 MB. Metadata, including EXIF rotation, is not forwarded; the actual preview is authoritative. There is no gallery scan, network URL, persisted URI or stored image. Confirmation authorizes one use for 90 seconds. Replacement, expiry, consumption, task stop, phone-control shutdown, service abort and screen-off revoke it. An application-level screen-off receiver covers accessibility being disabled and is unregistered after 90 seconds. Pause/lock/protected-page/read-policy checks remain. The MCP protocol, independent package, permanent signing and long-text reading remain unchanged.

Validation performed:

- 19 host JVM tests passed: actual padded RGBA crop and buffer bounds, paired visibility holds, concurrent single-use share, expiry/replacement/revocation, actual MCP JSON-RPC/Base64 byte round-trip and existing caller attribution. Kotlin 2.2.0 and JUnit 4.13.2 compiled the relevant real pure-Kotlin sources; the unchanged `FocusObservation` declaration was extracted from its mixed contract file to avoid unrelated interfaces.
- New share activity, original projection service, decoder and native language helper compiled against Android 10 types (`android-all:10-robolectric-5803371`), with temporary resource-ID declarations. This is a type check, not emulator execution or a full APK build.
- Localization preflight, manifest/bilingual XML parsing and whitespace checks passed.
- Private Actions must run the real Gradle phone tests before compiling the original permanently signed independent package. The actual run is authoritative.

Not verified: MIUI share chooser, preview rendering, physical obscured-touch flags, device decoding/memory, screen-off/stop on device, update installation, or ordinary ChatGPT connector image rendering. Host tests cannot substitute for these.

One-install device acceptance:

1. Update the test APK; keep the original app and connector. Do not grant MediaProjection for image reading.
2. Keep daily overlays. Share a non-sensitive gallery image to “DSH · Single image for MCP”, inspect the preview and confirm. If touch-obscuration protection refuses confirmation, temporarily remove the obscuring overlay for confirmation only.
3. Return to the Xiaohongshu note and explicitly request an image in ordinary ChatGPT. It must be labeled as a user-shared file. A second request must not replay it.
4. Share again, confirm, then turn the screen off and unlock. Reading must refuse; also check task stop and 90-second expiry.
5. Without a shared file, image requests must explain the share alternative and never send display-projection pixels.

The original goal of automatically browsing notes and acquiring all images is **not achieved**. This safe alternative accepts one explicitly selected and confirmed image per request.
