# Quality gates

## Editing and export

The interactive preview uses a long edge of up to 1,728 px for simple stacks, 1,440 px for moderate stacks and 1,280 px for RAW or costly stacks. The renderer reuses unchanged prefixes within a 32 MiB cache, with at most eight recent frames. The source, visible bitmap, masks and GPU buffers have separate lifetimes. Style thumbnails load on demand and share a queue with the editor.

Exports start from the project’s local copy of the original. A size limit applies to the finished image, taking rotation, cropping, frames and expansion into account. Without a size limit the renderer keeps the resulting pixel dimensions. A missing source, LUT or overlay fails the export before opening the destination stream. Keep a ZIP if you need to move the edits to another device.

## Local checks

Use the checked-in wrapper and the Android SDK components in [FOSS_BUILD.md](FOSS_BUILD.md). From the repository root, run

```sh
./gradlew :app:testDefaultDebugUnitTest :app:testDefaultPreviewUnitTest
./gradlew :app:assembleDefaultDebug :app:assembleDefaultDebugAndroidTest :app:lintDefaultPreview
./gradlew :app:assembleDefaultRelease :app:assembleDefaultPreview
bash scripts/verify_android_artifacts.sh
uv run --no-project scripts/find_missing_strings.py
```

The JVM tests cover rendering, EXIF, project migration, RAW settings, editing history, localization, camera calculations and shader contracts. Keep the NDK installed so the shader validator can run. Test and lint reports are written under `app/build/reports/`.

## Emulator checks

Use a disposable emulator with ARM64 support or ARM64 translation. Keep physical phones disconnected. Select the emulator explicitly and verify its serial with `adb devices`.

```sh
export ANDROID_SERIAL=emulator-5554
adb install -r -t app/build/outputs/apk/default/debug/app-default-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/default/debug/app-default-debug-androidTest.apk
adb shell am instrument -w -r org.foss.photoeditor.debug.test/androidx.test.runner.AndroidJUnitRunner
```

The device suite renders reference pixels, decodes a sensor-only DNG, exports a rotated 12 MP JPEG, migrates old project payloads, and drives the real editor through activity recreation. It also checks camera shaders, burst selection, media intents, resources and widget layout. The video regression test feeds colored frames through the encoder, pauses and resumes recording, checks the timeline and decodes the first and last frames. It runs without a microphone and removes the test files. Check the per-test status codes in the raw output. Two compute tests require GLES 3.1 and the Ultra HDR test requires API 34. Include both a GLES 3.0 and a GLES 3.1 environment.

## Continuous integration

The [Android workflow](.github/workflows/android-build.yml) runs the full debug JVM suite, compiles the instrumented test APK, runs preview lint, builds both distribution APKs and audits their package, launcher, permissions, DEX packages, native alignment and signing. The device suite and the preview JVM suite are additional local checks. A tagged preview requires a persistent signing key. Pull requests build without the publishing credentials.

See [the December audit](docs/auditoria-2026-12-26.md) for the tested configurations, manual checks and limitations.
