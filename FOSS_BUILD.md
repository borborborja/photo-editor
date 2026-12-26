# Photo Editor FOSS build

The `default` flavor targets Android 11 (API 30) and newer on ARM64. The app builds against Android 36. It excludes Google Play Billing, Google Play Services, Firebase, Bugly and proprietary vendor updaters. The GitHub release checker runs on request and `startSilentUpdate` is a no-op. Editing local photos works offline. Optional network-backed camera features are separate from the editor.

## Build locally

Use a JDK 17 launcher, the Gradle wrapper, and a configured Android SDK (`ANDROID_HOME` or `sdk.dir` in an untracked `local.properties`). The Gradle daemon criteria select Java 21. The first build may download a matching JDK.

```sh
sdkmanager --install 'platforms;android-36' 'build-tools;36.0.0' 'ndk;29.0.14206865' 'cmake;3.22.1'
./gradlew :app:assembleDefaultDebug
./gradlew :app:assembleDefaultRelease :app:assembleDefaultPreview
bash scripts/verify_android_artifacts.sh
```

With no release credentials, the outputs under `app/build/outputs/apk/default/` are

| Artifact | Package | Signing and intended use |
| --- | --- | --- |
| `debug/app-default-debug.apk` | `org.foss.photoeditor.debug` | Development build. Can coexist with the distribution app. |
| `preview/app-default-preview.apk` | `org.foss.photoeditor` | Minified, signed with the repository’s test key for local evaluation. |
| `release/app-default-release-unsigned.apk` | `org.foss.photoeditor` | Unsigned F-Droid input. Requires signing before installation. |

Tagged CI builds use the persistent preview credentials. A locally signed preview cannot update a copy signed by a different key. Use the separate debug package to preserve an existing installation. Export editable project ZIPs before moving to another installation. The public test key is unsuitable for distribution.

The verification script needs Bash, GNU binutils, unzip, sha256sum and the Android command-line tools under `cmdline-tools/latest`. It inspects the final APKs, including defined DEX packages, ELF load segments, ZIP alignment and signing. The merged manifest retains Internet and package-install permissions for the manual updater. It excludes network-state, phone-state and legacy external-write permissions. The verification script also checks that the package does not require camera or microphone hardware.

## Editor data

Photo Editor stores a private copy of the source for each project. Edits are ordered operations with masks, undo and redo. The library offers recent projects, a sample image, the camera and document import. Search the tool grid, pin favorites or save reusable adjustments as a style. Projects with masks, external LUTs or overlays can travel as editable ZIPs. A package includes the original, so treat it as private even if a separate JPEG was exported without location metadata.

The current project format is version 6. The reader accepts versions 2 through 5 and rewrites them when saved. Keep a copy of an earlier ZIP if an older app still needs to read it. The portable manifest uses typed JSON to avoid Android-version dependencies in the old Parcel format.

JPEG, PNG and Android sharing render from the stored source. JPEG offers quality and metadata policies. PNG supports transparency. The normal export keeps the project. Removing a local project after JPEG export requires a separate confirmation.

See [RAW compatibility](RAW_COMPATIBILITY.md), [quality gates](QUALITY.md) and [the December audit](docs/auditoria-2026-12-26.md).
