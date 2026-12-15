#!/bin/bash
cd "$(dirname "$0")/.."
# İmza şifresi: export RX_KS_PASS=... (ya da build/ks.pass dosyası)
[ -n "$RX_KS_PASS" ] || RX_KS_PASS=$(cat build/ks.pass 2>/dev/null)
[ -n "$RX_KS_PASS" ] || { echo "İmza şifresi yok: export RX_KS_PASS=... ya da build/ks.pass"; exit 1; }
# Kullanım: tools/build.sh [sürüm]            (varsayılan: 157 beta)
#          tools/build.sh <vosk.aar> <jna.aar> <sürüm>   (eski kullanım)
T=${RX_TOOLS:-$HOME/.rx-tools}
DEFAULT_VERSION=157
if [ $# -eq 0 ]; then
  set -- third_party/vosk-android-0.3.47.aar third_party/jna-5.13.0.aar "$DEFAULT_VERSION"
elif [ $# -eq 1 ]; then
  set -- third_party/vosk-android-0.3.47.aar third_party/jna-5.13.0.aar "$1"
fi
OUTDIR=${RX_OUT:-/mnt/user-data/outputs}
# Vosk + JNA'yı launcher'a ekleyip imzalı APK üretir.
set -e
VA=$1; JA=$2; V=$3
VERSION_NAME="${RX_VERSION_NAME:-${V}.0-beta}"
rm -rf build/aar && mkdir -p build/aar/vosk build/aar/jna
unzip -q -o "$VA" -d build/aar/vosk; unzip -q -o "$JA" -d build/aar/jna
# ABIS="armeabi-v7a arm64-v8a" verilirse telefon için 64 bit kütüphaneler de eklenir
ABIS=${ABIS:-armeabi-v7a}
rm -rf app/lib
for A in $ABIS; do
  mkdir -p app/lib/$A
  cp build/aar/vosk/jni/$A/*.so app/lib/$A/
  cp build/aar/jna/jni/$A/*.so app/lib/$A/
done
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
CP=$T/android.jar:build/aar/vosk/classes.jar:build/aar/jna/classes.jar
rm -rf build/classes app/build app/classes.dex; mkdir -p build/classes
# java.* siniflari unitenin Android surumune gore derlensin (JDK 21'deki yeni yontemler unitede yok)
javac -source 8 -target 8 -bootclasspath $T/android.jar -nowarn -encoding UTF-8 -cp $CP -d build/classes ${SRC:-src}/tr/rx300/launcher/*.java
rm -rf build/voskcore && mkdir -p build/voskcore && (cd build/voskcore && unzip -q ../aar/vosk/classes.jar && rm -rf org/vosk/android META-INF)
java -jar $T/dx-30.0.2.jar --dex --min-sdk-version=21 --output=app/classes.dex build/classes build/voskcore build/aar/jna/classes.jar
sed -i "s/android:versionCode=\"[0-9]*\" android:versionName=\"[^\"]*\"/android:versionCode=\"$V\" android:versionName=\"$VERSION_NAME\"/" app/AndroidManifest.xml
sed -i "s/versionCode: '[0-9]*'/versionCode: '$V'/; s/versionName: '[^']*'/versionName: '$VERSION_NAME'/" app/apktool.yml
java -jar $T/apktool.jar b app -o build/u.apk
# İmza anahtarı (isteğe bağlı başka anahtar: RX_KS_FILE, RX_KS_ALIAS ve RX_KS_PASS; ör. ünitedeki sürüm
# Android Studio'nun debug anahtarıyla kurulduysa: RX_KS_FILE=~/.android/debug.keystore RX_KS_ALIAS=androiddebugkey RX_KS_PASS=android)
KS=${RX_KS_FILE:-build/rx.jks}; KA=${RX_KS_ALIAS:-rx}
P12=build/$(basename "$KS").p12
jarsigner -keystore "$KS" -storepass "$RX_KS_PASS" -keypass "$RX_KS_PASS" -signedjar build/v1_imzali.apk build/u.apk "$KA" >/dev/null
[ -f "$P12" ] || keytool -importkeystore -srckeystore "$KS" -srcstorepass "$RX_KS_PASS" -srcalias "$KA" -destkeystore "$P12" -deststoretype PKCS12 -deststorepass "$RX_KS_PASS" -destkeypass "$RX_KS_PASS" >/dev/null 2>&1
OUT=${RX_APK_NAME:-rx300_v${V}_beta${SUFFIX}.apk}
python3 tools/apk_v2.py build/v1_imzali.apk build/$OUT "$P12" "$RX_KS_PASS" >/dev/null
mkdir -p "$OUTDIR" && cp build/$OUT "$OUTDIR/"
echo "hazır: $OUT"

