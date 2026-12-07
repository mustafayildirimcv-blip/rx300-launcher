# RX300 Launcher

2004 Lexus RX300'deki NWD/Hizpo Android 10 ünite (Allwinner A133, 2 GB) için hafif, çevrimdışı launcher.

## Özellikler
- Ana ekran: solda çevrimdışı vektör harita ve ana ekranda navigasyon, sağda Bluetooth müzik ve 6 büyük kısayol, altta ince klima çubuğu
- Klima sayfası (CAN üzerinden, hava akışı animasyonlu), gösterge sayfası (Optitron kadran, hız limitleri), müzik sayfası, benzin ve park sayfaları, GPS durumu
- Çevrimdışı Türkçe sesli komut (Vosk) (direksiyondaki ses tuşu ya da ekrandaki mikrofonla; sürekli dinleme kapalı), "Nereye?" çevrimdışı adres araması
- Çizilmiş harita karoları için disk önbelleği; uygulama içi Performans sayfası (CPU, bellek, kare süreleri, açılış, çökme kaydı; ayrıntı `PERFORMANS.md`)

## Ana beta build

Bu depo ana build kaynağıdır. tools/build.sh sürüm verilmeden çalıştırıldığında v157 beta APK'sını üretir. Farklı bir sürüm için tools/build.sh <sürüm> kullanılabilir.

- Hız ve hız limiti kartı, rota ve yan panel durumundan bağımsız olarak sol altta sabit kalır.
- Sürüş Radarı daha büyük, yüksek kontrastlı ve ortalanmış satırlar kullanır.
- Tam ekran düğmesi haritadaki radar durum noktasının yanındadır.
- Klima ekranı yenilenirken eski sıcaklık rakamları temizlenir.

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
tools/test.sh                                 # masaüstü testleri
python3 tools/test_apk.py build/rx300_vNN.apk # APK yapısı ve imzaları
```
Ayrıntı: `test/README.md`

## Veri dosyaları (repoda yok)
- `harita.bin`: vektör harita (`tools/mapgen.py`)
- `route.bin`: rota ağı (`tools/routegen.py`)
- `roads.bin`: hız limitleri (`tools/osm/`)
- `adres_oberbayern_v2.bin`: adres dizini (`tools/adres/extract.py` + `tools/adres/build.py`)
- Ünitede yeri: `/sdcard/Android/data/tr.rx300.launcher/files/`

Yapılacaklar: `YAPILACAKLAR.md`

