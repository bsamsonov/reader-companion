#!/usr/bin/env bash
# Builds build/app.apk with plain SDK tools (no Gradle).
#   ./build.sh           build
#   ./build.sh test      run every test/**/*Test.java (plain Java, main() with exit code)
#   ./build.sh api29     check app sources against Android 10 APIs
#   ./build.sh install   build + adb install -r (package com.bvs.readercompanion.dev, debuggable)
#   ./build.sh release   non-debuggable APK of the Play package com.bvs.readercompanion (build/app-release.apk), debug key, for checks only
#   ./build.sh aab       Play bundle (build/app.aab), not debuggable, signed with the upload key (see upload.properties)
set -euo pipefail
if [[ -n "${APP_EXTENSION:-}" && "$APP_EXTENSION" != /* ]]; then
    APP_EXTENSION="$PWD/$APP_EXTENSION"
fi
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
BT="$SDK/build-tools/${BUILD_TOOLS_VERSION:-36.0.0}"
PLATFORM="$SDK/platforms/android-36/android.jar"
MIN_SDK=29
TARGET_SDK=36
VERSION_CODE=21
VERSION_NAME=0.20.1
# listen-read-kit, a submodule: the word card, dictionaries, Anki and the parts they share.
KIT=../kit
KIT_SOURCES=("$KIT/core/src" "$KIT/text/src" "$KIT/anki/src" "$KIT/ui/src")
KIT_PACKAGE=(--extra-packages io.github.bsamsonov.listenreadkit.ui)
[ -f "$KIT/test.sh" ] || { echo "The kit is missing. Run: git submodule update --init" >&2; exit 1; }
# An extension with a translation source of your own: APP_EXTENSION=<folder> ./build.sh sources its extension.sh, which may
# replace SEAM_SRC (the folder of Translators.java) and add EXTENSION_SOURCES and EXTENSION_RES. No manifest of its own.
SEAM_SRC=src-public
EXTENSION_SOURCES=()
EXTENSION_RES=()
EXTENSION_MANIFEST=
if [ -n "${APP_EXTENSION:-}" ]; then
    source "$APP_EXTENSION/extension.sh"
fi
[ -z "$EXTENSION_MANIFEST" ] || { echo "An extension of this app cannot add to the manifest" >&2; exit 1; }
APP_SOURCES=(src "$SEAM_SRC" ${EXTENSION_SOURCES[@]+"${EXTENSION_SOURCES[@]}"})
SOURCES=("${APP_SOURCES[@]}" "${KIT_SOURCES[@]}")
# Compiles the resources of the extension into the folder $1; EXTENSION_ZIPS are the results, for aapt2 link.
compile_extension_res() {
    EXTENSION_ZIPS=()
    local resource
    for resource in ${EXTENSION_RES[@]+"${EXTENSION_RES[@]}"}; do
        local archive="$1/extension-res-${#EXTENSION_ZIPS[@]}.zip"
        "$BT/aapt2" compile --dir "$resource" -o "$archive"
        EXTENSION_ZIPS+=("$archive")
    done
}
MODE="${1:-}"
case "$MODE" in
    ""|test|api29|install|release|aab) ;;
    *) echo "Unknown mode: $MODE (use test, api29, install, release or aab; api30 became api29)" >&2; exit 2 ;;
esac

if [ "$MODE" = "test" ] || [ "$MODE" = "api29" ]; then
    CHECK_DIR="build/$MODE"
    rm -rf "$CHECK_DIR" && mkdir -p "$CHECK_DIR/gen"
    "$BT/aapt2" compile --dir res -o "$CHECK_DIR/res.zip"
    "$BT/aapt2" compile --dir "$KIT/ui/res" -o "$CHECK_DIR/kit-res.zip"
    compile_extension_res "$CHECK_DIR"
    "$BT/aapt2" link -o "$CHECK_DIR/r.apk" -I "$PLATFORM" --min-sdk-version "$MIN_SDK" --manifest AndroidManifest.xml \
        --java "$CHECK_DIR/gen" "${KIT_PACKAGE[@]}" "$CHECK_DIR/kit-res.zip" "$CHECK_DIR/res.zip" \
        ${EXTENSION_ZIPS[@]+"${EXTENSION_ZIPS[@]}"}
    if [ "$MODE" = "api29" ]; then
        API29="$SDK/platforms/android-29"
        API30="$SDK/platforms/android-30"
        if [ ! -f "$API29/android.jar" ] || [ ! -f "$API30/android.jar" ] || [ ! -f "$API30/core-for-system-modules.jar" ]; then
            echo "Android SDK Platforms 29 and 30 are required: $API29, $API30" >&2
            exit 1
        fi
        # The adapters for newer APIs are called only on those versions: Api30 on 30+ (checked against Android 11),
        # PredictiveBack on 33+.
        javac -source 17 -target 17 -Xlint:-options -encoding UTF-8 -classpath "$API30/android.jar" \
            --limit-modules java.base --patch-module "java.base=$API30/core-for-system-modules.jar" -d "$CHECK_DIR/app" \
            src/com/bvs/readercompanion/Api30.java
        javac --release 17 -encoding UTF-8 -classpath "$PLATFORM" -d "$CHECK_DIR/app" src/com/bvs/readercompanion/PredictiveBack.java
        # The kit and the extension are checked below, by their dex: they use methods which D8 backports and platform 30 has no stubs for.
        mkdir -p "$CHECK_DIR/app" "$CHECK_DIR/kit" "$CHECK_DIR/dex"
        javac --release 17 -Xlint:-options -encoding UTF-8 -classpath "$PLATFORM" -d "$CHECK_DIR/kit" \
            $(find "${KIT_SOURCES[@]}" ${EXTENSION_SOURCES[@]+"${EXTENSION_SOURCES[@]}"} "$CHECK_DIR/gen/io" -name '*.java')
        # Android APIs of Android 10. Platform 29 has no core Java stubs, so java.base comes from Android 11's: D8 backports
        # what Android 11 added there (List.of, Set.of, Map.of) for --min-api 29. JDK-only classes are caught below.
        javac -source 17 -target 17 -Xlint:-options -encoding UTF-8 -classpath "$API29/android.jar:$CHECK_DIR/app:$CHECK_DIR/kit" \
            --limit-modules java.base --patch-module "java.base=$API30/core-for-system-modules.jar" -d "$CHECK_DIR/app" \
            $(find src "$SEAM_SRC" "$CHECK_DIR/gen/com" -name '*.java' ! -name Api30.java ! -name PredictiveBack.java)
        # Every java.* class the app references must exist in Android 10 (D8 desugars records and invokedynamic helpers).
        unzip -Z1 "$API29/android.jar" | sed -n 's/^\(java\/.*\)\.class$/\1/p' | sort -u > "$CHECK_DIR/android-java.txt"
        find "$CHECK_DIR/app" -name '*.class' -print0 | xargs -0 javap -v 2>/dev/null \
            | grep -o 'java/[A-Za-z0-9_/$]*' | sed 's/\$.*//' | sort -u \
            | grep -v -E '^java/lang/(Record|invoke/.*|runtime/.*)$' > "$CHECK_DIR/used-java.txt"
        MISSING=$(comm -23 "$CHECK_DIR/used-java.txt" "$CHECK_DIR/android-java.txt")
        if [ -n "$MISSING" ]; then
            echo "Java classes missing on Android 10:" >&2
            echo "$MISSING" >&2
            exit 1
        fi
        "$BT/d8" --min-api "$MIN_SDK" --lib "$PLATFORM" --output "$CHECK_DIR/dex" \
            $(find "$CHECK_DIR/app" "$CHECK_DIR/kit" -name '*.class')
        "$BT/dexdump" -d "$CHECK_DIR/dex/classes.dex" | python3 -B "$KIT/tools/check_api.py" "$API29/android.jar" \
            --allow 'Lcom/bvs/readercompanion/Api30' --allow 'Lcom/bvs/readercompanion/PredictiveBack' \
            --allow 'Lio/github/bsamsonov/listenreadkit/ui/Compat;'
        echo "API 29: OK"
        exit 0
    fi
    # Everything compiles against android.jar, the tests run without it: only plain-Java classes can be tested.
    javac --release 17 -Xlint:-options -encoding UTF-8 -classpath "$PLATFORM" -d "$CHECK_DIR" \
        $(find "${SOURCES[@]}" test "$CHECK_DIR/gen" -name '*.java')
    for t in $(cd test && find . -name '*Test.java' | sort); do
        t="${t#./}"; t="${t%.java}"
        java -cp "$CHECK_DIR" "${t//\//.}"
    done
    exit 0
fi

rm -rf build && mkdir -p build/gen build/classes build/dex
# WikDict en-ru, not in git
DICT=../dict/en-ru.sqlite3
if [ ! -f assets/dict.tsv ] || [ "$DICT" -nt assets/dict.tsv ] || [ "$KIT/tools/build_dict.py" -nt assets/dict.tsv ]; then
    [ -f "$DICT" ] || ../tools/get_dict.sh
    mkdir -p assets && python3 "$KIT/tools/build_dict.py" "$DICT" assets/dict.tsv
fi
# Two applicationIds, so the Play app and the GitHub/development app can stand side by side:
#   aab, release: com.bvs.readercompanion (the Play package), not debuggable (Play rejects debuggable packages);
#   default, install: com.bvs.readercompanion.dev, label "Reader Companion dev", debuggable (`adb shell run-as` works).
# The Java package stays com.bvs.readercompanion: aapt2 only renames the manifest package.
if [ "$MODE" = "release" ] || [ "$MODE" = "aab" ]; then
    DEBUG_FLAG=(); D8_MODE=--release; RES_ZIPS=(build/kit-res.zip build/res.zip); DEV_FLAG=()
else
    DEBUG_FLAG=(--debug-mode); D8_MODE=--debug
    "$BT/aapt2" compile --dir res-dev -o build/res-dev.zip
    RES_ZIPS=(build/kit-res.zip build/res.zip); DEV_FLAG=(--rename-manifest-package com.bvs.readercompanion.dev --auto-add-overlay -R build/res-dev.zip)
fi
LINK=("$BT/aapt2" link -I "$PLATFORM" --manifest AndroidManifest.xml --java build/gen "${KIT_PACKAGE[@]}" -A assets -A notices -A "$KIT/dicts" -A "$KIT/notices"
    --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"
    ${DEBUG_FLAG[@]+"${DEBUG_FLAG[@]}"} ${DEV_FLAG[@]+"${DEV_FLAG[@]}"})
# The user guide (source in guide/) becomes assets/guide.epub
python3 ../tools/build_guide.py guide assets/guide.epub
"$BT/aapt2" compile --dir res -o build/res.zip
"$BT/aapt2" compile --dir "$KIT/ui/res" -o build/kit-res.zip
compile_extension_res build
RES_ZIPS+=(${EXTENSION_ZIPS[@]+"${EXTENSION_ZIPS[@]}"})
"${LINK[@]}" -o build/base.apk "${RES_ZIPS[@]}"
javac --release 17 -Xlint:-options -encoding UTF-8 -classpath "$PLATFORM" -d build/classes \
    $(find "${SOURCES[@]}" build/gen -name '*.java')
"$BT/d8" "$D8_MODE" --min-api "$MIN_SDK" --lib "$PLATFORM" --output build/dex $(find build/classes -name '*.class')

if [ "$MODE" = "aab" ]; then
    # Bundle of one module, "base": aapt2 --proto-format, the layout bundletool expects, jarsigner with the upload key.
    BUNDLETOOL="${BUNDLETOOL:-$(ls "$HOME"/tools/bundletool/bundletool-all-*.jar 2>/dev/null | sort -V | tail -1 || true)}"
    [ -f "$BUNDLETOOL" ] || { echo "bundletool jar not found: set BUNDLETOOL (see README, Play bundle)" >&2; exit 1; }
    [ -f upload.properties ] || { echo "upload.properties not found (see README, Play bundle)" >&2; exit 1; }
    prop() { sed -n "s/^$1=//p" upload.properties | head -1; }
    KEYSTORE="$(prop keystore)"; ALIAS="$(prop alias)"; STORE_PASS="${UPLOAD_STORE_PASS:-$(prop storePassword)}"
    KEYSTORE="${KEYSTORE:-upload.jks}"; ALIAS="${ALIAS:-upload}"
    [ -n "$STORE_PASS" ] || { echo "no password: set UPLOAD_STORE_PASS or storePassword in upload.properties" >&2; exit 1; }
    [ -f "$KEYSTORE" ] || { echo "upload key not found: $KEYSTORE" >&2; exit 1; }
    mkdir -p build/aab/module
    "${LINK[@]}" --proto-format -o build/aab/base-proto.apk "${RES_ZIPS[@]}"
    (cd build/aab/module && unzip -q ../base-proto.apk && mkdir manifest dex \
        && mv AndroidManifest.xml manifest/ && cp ../../dex/classes.dex dex/ \
        && zip -q -r ../base.zip manifest dex res resources.pb assets)
    for asset in guide.epub dicts.tsv; do
        unzip -l build/aab/base.zip | grep -q " assets/$asset$" || { echo "$asset is missing from the bundle" >&2; exit 1; }
    done
    # The dictionary is copied out of assets as a stream (WordCard.prepare), compression costs only the first copy; but it is
    # already the largest file, so it is stored as is: Play compresses downloads itself.
    cat > build/aab/BundleConfig.json <<'JSON'
{"compression": {"uncompressedGlob": ["assets/dict.tsv"]}}
JSON
    # Built and signed under another name: build/app.aab appears only after a successful signature.
    rm -f build/app.aab build/aab/unsigned.aab
    java -jar "$BUNDLETOOL" build-bundle --modules=build/aab/base.zip --config=build/aab/BundleConfig.json \
        --output=build/aab/unsigned.aab
    if ! SIGN_LOG="$(UPLOAD_PASS_ENV="$STORE_PASS" jarsigner -keystore "$KEYSTORE" -storepass:env UPLOAD_PASS_ENV \
            -sigalg SHA256withRSA -digestalg SHA-256 build/aab/unsigned.aab "$ALIAS" 2>&1)"; then
        echo "$SIGN_LOG" >&2
        echo "jarsigner failed: no AAB was produced" >&2
        exit 1
    fi
    mv build/aab/unsigned.aab build/app.aab
    echo "AAB: $(pwd)/build/app.aab"
    exit 0
fi

cp build/base.apk build/unsigned.apk
(cd build/dex && zip -q ../unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 build/unsigned.apk build/aligned.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
    -alias debug -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Reader Companion Debug" >/dev/null 2>&1
OUT=build/app.apk; [ "$MODE" != "release" ] || OUT=build/app-release.apk
"$BT/apksigner" sign --ks debug.keystore --ks-pass pass:android --ks-key-alias debug --out "$OUT" build/aligned.apk
for asset in guide.epub dicts.tsv; do
    unzip -l "$OUT" | grep -q " assets/$asset$" || { echo "$asset is missing from $OUT" >&2; exit 1; }
done
echo "APK: $(pwd)/$OUT"
[ "$MODE" != "install" ] || "$SDK/platform-tools/adb" install -r "$OUT"
