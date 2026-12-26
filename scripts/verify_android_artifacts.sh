#!/usr/bin/env bash
# Audit the packaged apps. Resources and dependencies can differ between build types.
set -euo pipefail
export LC_ALL=C

sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Set ANDROID_HOME or ANDROID_SDK_ROOT}}
tools="$sdk/build-tools/36.0.0"
analyzer="$sdk/cmdline-tools/latest/bin/apkanalyzer"
release=${1:-app/build/outputs/apk/default/release/app-default-release-unsigned.apk}
preview=${2:-app/build/outputs/apk/default/preview/app-default-preview.apk}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

fail() {
    printf 'Verification failed for %s (%s)\n' "$apk" "$*" >&2
    exit 1
}

check_absent() {
    if grep -E "$1" "$2" >&2; then
        fail "$3"
    fi
}

check_libraries() {
    local library align
    local -a libraries
    mapfile -t libraries < <(grep -E '^lib/.+\.so$' "$work/entries")
    (( ${#libraries[@]} > 0 )) || fail "No native libraries"
    for library in "${libraries[@]}"; do
        [[ "$library" == lib/arm64-v8a/* ]] || fail "Unexpected ABI in $library"
        unzip -p "$apk" "$library" > "$work/library.so"
        readelf -hW "$work/library.so" > "$work/header"
        grep -Eq 'Machine: +AArch64' "$work/header" || fail "Wrong architecture in $library"
        readelf -lW "$work/library.so" > "$work/segments"
        awk '$1 == "LOAD" {print $NF}' "$work/segments" > "$work/alignments"
        [[ -s "$work/alignments" ]] || fail "No LOAD segment in $library"
        while read -r align; do
            if [[ ! "$align" =~ ^0x[0-9a-fA-F]+$ ]] || (( align < 16384 )); then
                fail "LOAD alignment $align in $library"
            fi
        done < "$work/alignments"
    done
    printf '%d ARM64 libraries passed the 16 KiB ELF check\n' "${#libraries[@]}"
}

for apk in "$release" "$preview"; do
    [[ -s "$apk" ]] || fail "Missing or empty APK"
    unzip -tq "$apk" > /dev/null
    unzip -Z1 "$apk" > "$work/entries"
    "$tools/aapt" dump badging "$apk" > "$work/badging"
    "$tools/aapt" dump permissions "$apk" > "$work/permissions"
    "$tools/aapt" dump xmltree "$apk" AndroidManifest.xml > "$work/manifest"
    grep -F "package: name='org.foss.photoeditor'" "$work/badging" || fail "Wrong package"
    grep -F "launchable-activity: name='com.hinnka.mycamera.fossin.FossinEditorActivity'" "$work/badging" ||
        fail "Wrong launcher"
    grep -E '^(sdkVersion|targetSdkVersion|native-code):' "$work/badging"
    check_absent "^[[:space:]]*uses-feature: name='android\.hardware\.(camera|microphone)(\.|')" \
        "$work/badging" "Editing must work without camera or microphone hardware"
    check_absent '^application-debuggable' "$work/badging" "Debuggable release build"
    check_absent 'android\.permission\.(ACCESS_NETWORK_STATE|READ_PHONE_STATE|WRITE_EXTERNAL_STORAGE)' "$work/permissions" "Unexpected permission"
    check_absent 'com\.google\.android\.(apps\.photos|libraries\.photos)' "$work/manifest" "Unexpected Photos integration"
    check_absent 'billingclient|play/services|firebase|bugly|crashlytics|com/google/android/(gms|play)' "$work/entries" "Unexpected bundled files"

    # ZIP entries alone miss classes inside classes*.dex. Match defined packages only.
    "$analyzer" dex packages --defined-only "$apk" > "$work/dex"
    grep -q '^P ' "$work/dex" || fail "DEX package report missing"
    check_absent '^P .*[[:space:]]com\.(android\.billingclient|google\.(android\.(gms|play)|firebase)|tencent\.bugly|crashlytics)(\.|$)' \
        "$work/dex" "Unexpected packaged code"
    "$tools/zipalign" -c -P 16 4 "$apk"
    check_libraries
    sha256sum "$apk"
done

"$tools/apksigner" verify --verbose --print-certs "$preview"
if "$tools/apksigner" verify "$release" > /dev/null 2>&1; then
    apk="$release"
    fail "F-Droid input must be unsigned"
fi
