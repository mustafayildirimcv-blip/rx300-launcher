# RX300 Launcher

2004 Lexus RX300'deki NWD/Hizpo Android 10 ünite (Allwinner A133, 2 GB) için hafif, çevrimdışı launcher.

## Özellikler
- Lexus tarzı sol şerit, CAN üzerinden klima paneli (ekrandan ve direksiyon sesli komut tuşundan)
- Gömülü harita (Navit ya da Organic Maps, serbest pencere), harita/klima aç-kapa
- Seyir sayfası: hız göstergesi, çevrimdışı hız limitleri, tünelde otomatik iç hava, Navit dönüş kartı
- Çevrimdışı Türkçe sesli komut (Vosk), "Nereye?" çevrimdışı adres araması, müzik kapsülü

## Derleme
```
cp src/tr/rx300/launcher/Places.java.example src/tr/rx300/launcher/Places.java   # adresleri doldur
export RX_KS_PASS=...                                                            # build/rx.jks şifresi
tools/build_vosk.sh <vosk-android.aar> <jna.aar> <sürüm>                         # ünite: 32 bit
ABIS="armeabi-v7a arm64-v8a" SUFFIX=_telefon tools/build_vosk.sh ...             # telefon
```
Gerekenler: JDK, `android.jar` (API 29), `dx`, `apktool` (/tmp/tools), Python 3 + `cryptography` (v2 imza).

## Veri dosyaları (repoda yok)
- `roads.bin`: hız limitleri (tools/ ile OSM'den üretilir)
- `adres_oberbayern.bin`: adres dizini (`adres/extract.py` + `adres/build.py`)
- Navit: `navit_patch/` yaması ve navit.xml

Yapılacaklar: `YAPILACAKLAR.md`
