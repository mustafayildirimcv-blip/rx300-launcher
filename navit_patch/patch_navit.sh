#!/bin/bash
# İmza şifresi: export RX_KS_PASS=... (ya da build/ks.pass dosyası)
[ -n "$RX_KS_PASS" ] || RX_KS_PASS=$(cat "$(dirname "$0")/../build/ks.pass" 2>/dev/null)
# Kullanım: patch_navit.sh <navit.apk> <çıktı.apk>
set -e
IN="$1"; OUT="$2"; D=/tmp/navit_dec; H="$(cd "$(dirname "$0")" && pwd)"
rm -rf $D $OUT.unsigned
java -jar ${RX_TOOLS:-$HOME/.rx-tools}/apktool.jar d -f -r "$IN" -o $D >/dev/null
python3 $H/patch_smali.py $D
grep -n "targetSdkVersion" $D/apktool.yml || true
java -jar ${RX_TOOLS:-$HOME/.rx-tools}/apktool.jar b $D -o $OUT.unsigned >/dev/null
N=$(unzip -l $OUT.unsigned | grep -c 'classes[0-9]*\.dex$')
NEXT=$((N+1)); mkdir -p /tmp/rxdex && cp $H/rxhook.dex /tmp/rxdex/classes$NEXT.dex
(cd /tmp/rxdex && zip -q -j $OUT.unsigned classes$NEXT.dex)
# 32-bit ünite (armeabi-v7a) açılış çökmesi düzeltmesi
mkdir -p /tmp/rxlib/lib/armeabi-v7a && unzip -p "$IN" lib/armeabi-v7a/libnavit.so > /tmp/rxlib/orig.so
python3 $H/fix_armv7_gprivate.py /tmp/rxlib/orig.so /tmp/rxlib/lib/armeabi-v7a/libnavit.so
(cd /tmp/rxlib && zip -q $OUT.unsigned lib/armeabi-v7a/libnavit.so)
zip -q -d $OUT.unsigned 'META-INF/*' 2>/dev/null || true
jarsigner -keystore "$(dirname "$0")/../build/rx.jks" -storepass "$RX_KS_PASS" -sigalg SHA256withRSA -digestalg SHA-256 $OUT.unsigned rx >/dev/null
mv $OUT.unsigned $OUT
echo "hazır: $OUT (classes$NEXT.dex eklendi)"
