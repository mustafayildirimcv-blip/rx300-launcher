#!/bin/bash
# Derleme araçlarını hazırlar ve doğrular. Bir kez çalıştır: tools/setup.sh
# Araçlar: $RX_TOOLS (varsayılan ~/.rx-tools): android.jar (API 29), apktool.jar, dx-30.0.2.jar
# Kütüphaneler: third_party/vosk-android-0.3.47.aar, third_party/jna-5.13.0.aar
# İkisi de git'e girmez; yedekleri bilgisayardaki platform-tools/rx_derleme klasöründe.
set -e
cd "$(dirname "$0")/.."
T=${RX_TOOLS:-$HOME/.rx-tools}
mkdir -p "$T" third_party
# eski yerlerden toparla (varsa)
for f in /tmp/tools/sdk/android.jar /tmp/tools/apktool/apktool.jar /tmp/tools/d2j/dex-tools-v2.4/lib/dx-30.0.2.jar; do
  [ -f "$T/$(basename $f)" ] || { [ -f "$f" ] && cp "$f" "$T/"; } || true
done
eksik=0
for f in "$T/android.jar" "$T/apktool.jar" "$T/dx-30.0.2.jar" third_party/vosk-android-0.3.47.aar third_party/jna-5.13.0.aar; do
  if [ -f "$f" ]; then echo "tamam  $f"; else echo "EKSİK  $f"; eksik=1; fi
done
command -v javac >/dev/null || { echo "EKSİK  javac (JDK 11+)"; eksik=1; }
python3 -c "import cryptography" 2>/dev/null || { echo "EKSİK  python3 cryptography (pip install cryptography)"; eksik=1; }
if [ $eksik = 1 ]; then
  cat <<'TXT'
Kaynaklar:
  android.jar      : Android SDK platforms/android-29/android.jar
  apktool.jar      : https://github.com/iBotPeaches/Apktool/releases
  dx-30.0.2.jar    : dex2jar 2.4 dağıtımı (lib/dx-30.0.2.jar) https://github.com/pxb1988/dex2jar/releases
  vosk-android.aar : com.alphacephei:vosk-android:0.3.47 (Maven Central)
  jna.aar          : net.java.dev.jna:jna:5.13.0 (aar, Maven Central)
TXT
  exit 1
fi
# sağlama (dosyalar değişmiş mi)
while read -r h n; do
  f="$T/$n"; [ -f "$f" ] || f="third_party/$n"
  [ "$(sha256sum "$f" | cut -d' ' -f1)" = "$h" ] || { echo "SAĞLAMA HATASI: $n"; exit 1; }
done < tools/araclar.sha256
echo "sağlama: tamam"
