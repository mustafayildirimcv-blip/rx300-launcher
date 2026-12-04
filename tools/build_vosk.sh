#!/bin/bash
# İmza şifresi: export RX_KS_PASS=... (ya da build/ks.pass dosyası)
[ -n "$RX_KS_PASS" ] || RX_KS_PASS=$(cat build/ks.pass 2>/dev/null || cat /home/claude/rx/build/ks.pass)
# Kullanım: tools/build_vosk.sh <vosk-android.aar> <jna.aar> <sürüm>
# Vosk + JNA'yı launcher'a ekleyip imzalı APK üretir.
set -e
cd /home/claude/rx
VA=$1; JA=$2; V=$3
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
CP=/tmp/tools/sdk/android.jar:build/aar/vosk/classes.jar:build/aar/jna/classes.jar
rm -rf build/classes app/build app/classes.dex; mkdir -p build/classes
javac -source 8 -target 8 -nowarn -encoding UTF-8 -cp $CP -d build/classes src/tr/rx300/launcher/*.java
rm -rf build/voskcore && mkdir -p build/voskcore && (cd build/voskcore && unzip -q ../aar/vosk/classes.jar && rm -rf org/vosk/android META-INF)
java -jar /tmp/tools/d2j/dex-tools-v2.4/lib/dx-30.0.2.jar --dex --min-sdk-version=21 --output=app/classes.dex build/classes build/voskcore build/aar/jna/classes.jar
sed -i "s/android:versionCode=\"[0-9]*\" android:versionName=\"[0-9.]*\"/android:versionCode=\"$V\" android:versionName=\"$V.0\"/" app/AndroidManifest.xml
sed -i "s/versionCode: '[0-9]*'/versionCode: '$V'/; s/versionName: '[0-9.]*'/versionName: '$V.0'/" app/apktool.yml
java -jar /tmp/tools/apktool/apktool.jar b app -o build/u.apk
jarsigner -keystore build/rx.jks -storepass "$RX_KS_PASS" -keypass "$RX_KS_PASS" -signedjar build/rx300_v$V.apk build/u.apk rx >/dev/null
[ -f /tmp/rx.p12 ] || keytool -importkeystore -srckeystore build/rx.jks -srcstorepass "$RX_KS_PASS" -srcalias rx -destkeystore /tmp/rx.p12 -deststoretype PKCS12 -deststorepass "$RX_KS_PASS" -destkeypass "$RX_KS_PASS" >/dev/null 2>&1
OUT=rx300_v$V${SUFFIX}.apk
python3 tools/apk_v2.py build/rx300_v$V.apk build/$OUT /tmp/rx.p12 "$RX_KS_PASS" >/dev/null
cp build/$OUT /mnt/user-data/outputs/
echo "hazır: $OUT"
