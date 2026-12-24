#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
TOOLS="${ANDROID_TOOLS:-$ROOT/../tools}"
ANDROID_JAR="$TOOLS/android-35/android.jar"
RES_JAR="$TOOLS/api34/android-34/android.jar"
D8_JAR="$TOOLS/bt35/android-15/lib/d8.jar"

cd "$ROOT"
rm -rf build/classes build/dex build/base.apk build/app-unsigned.apk build/app-aligned.apk build/AutoSolver.apk
mkdir -p build/classes build/dex

mapfile -t SOURCES < <(find src -name '*.java' | sort)
javac -source 8 -target 8 \
  -bootclasspath "$ANDROID_JAR" -classpath "$ANDROID_JAR" \
  -d build/classes "${SOURCES[@]}"

mapfile -t CLASSES < <(find build/classes -name '*.class' | sort)
java -cp "$D8_JAR" com.android.tools.r8.D8 \
  --release --min-api 26 --lib "$ANDROID_JAR" \
  --output build/dex "${CLASSES[@]}"

aapt package -f -M AndroidManifest.xml -S res -I "$RES_JAR" \
  -F build/base.apk --min-sdk-version 26 --target-sdk-version 35 \
  --version-code 1 --version-name 1.0.0

cp build/base.apk build/app-unsigned.apk
(cd build/dex && zip -q ../app-unsigned.apk classes.dex)
zipalign -f -p 4 build/app-unsigned.apk build/app-aligned.apk

if [ ! -f build/autosolver.jks ]; then
  keytool -genkeypair -keystore build/autosolver.jks -alias autosolver \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "${AUTOSOLVER_STORE_PASS:?Set AUTOSOLVER_STORE_PASS}" \
    -keypass "${AUTOSOLVER_KEY_PASS:?Set AUTOSOLVER_KEY_PASS}" \
    -dname "CN=AutoSolver,O=AutoSolver,C=CN"
fi

apksigner sign --ks build/autosolver.jks \
  --ks-pass "pass:${AUTOSOLVER_STORE_PASS:?Set AUTOSOLVER_STORE_PASS}" \
  --key-pass "pass:${AUTOSOLVER_KEY_PASS:?Set AUTOSOLVER_KEY_PASS}" \
  --out build/AutoSolver.apk build/app-aligned.apk
apksigner verify --verbose build/AutoSolver.apk
echo "BUILT: $ROOT/build/AutoSolver.apk"
