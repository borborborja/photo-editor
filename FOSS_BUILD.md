# Photo Editor FOSS build

The `default` flavor is the FOSS distribution intended for F-Droid.
It does not include Google Play Billing, Google Play Services, Firebase,
Bugly, or a proprietary vendor update client. It includes a manual updater for
the project's GitHub releases; `startSilentUpdate` is a no-op.

```sh
./gradlew assembleDefaultRelease
```

The generated F-Droid input APK is
`app/build/outputs/apk/default/release/app-default-release-unsigned.apk`
(`org.foss.photoeditor`). The GitHub Release also includes
`app-default-preview.apk`, a directly installable preview signed with the
persistent preview key supplied by CI; local preview builds fall back to the
project debug key when no release key is supplied. F-Droid should use the unsigned artifact.

The editor works offline with local photos, all bundled LUT presets, imported `.cube`
and `.plut` LUTs, and the PhotonCamera rendering pipeline. Network-backed AI
features from the upstream camera project remain opt-in and are not used by
the Photo Editor launch screen.

The stack editor provides Snapseed-style tools: Tune Image
(exposure, contrast, saturation, ambiance, highlights, shadows, warmth),
Details (structure and sharpening), Tonal Contrast (shadows, midtones and highlights),
interactive RGB curves, White Balance,
Crop (free and common aspect ratios), Perspective,
Expand, Selective control points, Brush, Healing, Lens Blur (radial/linear),
Vignette, Frames, HDR Scape, Drama, Vintage, Grain, Bloom,
Grunge, Black & White, Noir, Head Pose, Double Exposure (blend modes), Text,
Dehaze, Color Grading, Chromatic Aberration, Halation, RAW development and local LUT/Look presets.
Some additional presets are available in Styles. The legacy editor still contains
other panels, but they are not all exposed by the current stack tool grid. All edits are stored
as a non-destructive recipe with undo/redo, before/after comparison, high-resolution JPEG
export and a local Android share action.

The FOSS release is unsigned by design so F-Droid can apply its own reproducible
signing key. LUT URIs, curves, selective points, crop gestures and other scalar
edits survive activity recreation when the document provider grants a persistable
read permission. Rendering and LUT parsing run locally; Portrait and Head Pose
use deterministic offline image operations and never upload a photo.

Verification:

* Run `./gradlew :app:testDefaultPreviewUnitTest :app:assembleDefaultDebug` for the JVM suite and a local installable build. The suite includes Android bitmap/EXIF and editable-package regressions through Robolectric; no phone installation is needed.
* `DngPhotonPercentileTest` and `DngProfileToneCurveTest` now reflect the current upstream profile parameters and adaptive dynamic-range calculation.
* The merged manifest includes `INTERNET` and `REQUEST_INSTALL_PACKAGES` for manual updates. The CI permission audit excludes `ACCESS_NETWORK_STATE` and `READ_PHONE_STATE`; it also checks that the APK contains no Play Services, Firebase, Bugly, Crashlytics, or Play Billing classes.
* The latest audit scope, test results and remaining lint findings are recorded in [docs/audit-2026-09-07.md](docs/audit-2026-09-07.md).
