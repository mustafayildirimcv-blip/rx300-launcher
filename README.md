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
tools/setup.sh                                                                   # araçları kontrol et (bir kez)
tools/build.sh <sürüm>                                                           # ünite: 32 bit
ABIS="armeabi-v7a arm64-v8a" SUFFIX=_telefon tools/build.sh <sürüm>              # telefon
```
Gerekenler: JDK, Python 3 + `cryptography`; araçlar ~/.rx-tools, kütüphaneler third_party/ (bkz. tools/setup.sh).

## Test
```
tools/test.sh                                 # 164 masaüstü testi
python3 tools/test_apk.py build/rx300_vNN.apk # APK yapısı ve imzaları
```
Ayrıntı: `test/README.md`

## Veri dosyaları (repoda yok)
- `roads.bin`: hız limitleri (tools/ ile OSM'den üretilir)
- `adres_oberbayern.bin`: adres dizini (`adres/extract.py` + `adres/build.py`)
- Navit: `navit_patch/` yaması ve navit.xml

Yapılacaklar: `YAPILACAKLAR.md`
