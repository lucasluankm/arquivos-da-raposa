#!/usr/bin/env bash
# Build do APK "Arquivos da Raposa" sem Gradle:
#   aapt2 -> javac -> d8 -> zipalign -> apksigner
# Pré-requisitos: JDK 17 e Android SDK em ~/workspace/tools.
# Chave própria em arquivos-da-raposa.keystore + keystore.properties (NÃO publicar).
set -euo pipefail
cd "$(dirname "$0")"

JAVA_HOME="${JAVA_HOME:-$HOME/workspace/tools/jdk}"
ANDROID_SDK="${ANDROID_SDK:-$HOME/workspace/tools/android-sdk}"
BT="$ANDROID_SDK/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_SDK/platforms/android-34/android.jar"
OUT_DIR="${OUT_DIR:-$HOME/workspace/your_files/arquivos-da-raposa}"
APK="$OUT_DIR/ArquivosDaRaposa-v0.15.apk"

export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

[ -f arquivos-da-raposa.keystore ] || { echo "ERRO: falta arquivos-da-raposa.keystore"; exit 1; }
# shellcheck disable=SC1091
source keystore.properties

rm -rf build
mkdir -p build/compiled build/classes build/dex build/gen "$OUT_DIR"

echo "== aapt2 compile/link =="
"$BT/aapt2" compile --dir res -o build/compiled/res.zip
"$BT/aapt2" link \
  -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 19 --version-name 0.15 \
  --java build/gen \
  -o build/unsigned.apk \
  build/compiled/res.zip

echo "== javac =="
find src build/gen -name '*.java' > build/sources.txt
javac -source 8 -target 8 -encoding UTF-8 \
  -cp "$ANDROID_JAR" \
  -d build/classes @build/sources.txt

echo "== d8 =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 \
  --output build/dex \
  $(find build/classes -name '*.class')

echo "== empacotar + zipalign =="
cp build/unsigned.apk build/with-dex.apk
(cd build/dex && zip -q ../with-dex.apk classes*.dex)
"$BT/zipalign" -f 4 build/with-dex.apk build/aligned.apk
"$BT/zipalign" -c 4 build/aligned.apk && echo "zipalign OK"

echo "== apksigner (chave própria) =="
"$BT/apksigner" sign \
  --ks arquivos-da-raposa.keystore \
  --ks-pass "pass:$storePassword" \
  --key-pass "pass:$keyPassword" \
  --ks-key-alias "$keyAlias" \
  --out "$APK" \
  build/aligned.apk

echo "== verificação =="
"$BT/apksigner" verify --verbose --print-certs "$APK" | sed -n '1,12p'
"$BT/aapt2" dump badging "$APK" | sed -n '1,6p'
echo "-- permissões (esperado: MANAGE_EXTERNAL_STORAGE + USE_BIOMETRIC + INTERNET + FOREGROUND_SERVICE + FOREGROUND_SERVICE_DATA_SYNC + POST_NOTIFICATIONS + REQUEST_INSTALL_PACKAGES) --"
"$BT/aapt2" dump permissions "$APK" || true
ls -lh "$APK"
sha256sum "$APK"
echo "OK: $APK"
