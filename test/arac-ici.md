# RX300 araç içi kabul testi

Aracı park et, Android ünitenin ekranını açık tut ve ADB ile bilgisayara bağla.
Telefonun Bluetooth müziği bağlıyken test etmek, ses yolu sorunlarını yakalamaya yardımcı olur.
Test için v157 veya daha yeni bir APK gerekir. Kurulum isteğe bağlıdır.

```powershell
python tools/test_unit.py --parked --listen
python tools/test_unit.py --parked --listen --apk rx300_v157.apk
```

ADB PATH üzerinde değilse `--adb C:\yol\adb.exe` ver. Birden fazla Android cihazı bağlıysa `--serial` kullan.
Ev hedefi mevcut konuma çok yakınsa veya veri bölgesinin dışındaysa, farklı bir hedefi `--route 48.13,11.58` biçiminde ver.
Test ses adımını atlamak için `--skip-audio` kullan.

Test, uygulamayı açar ve panel düğmesine, GPS ayrıntılarına, adres arama, park ve benzin ekranlarına dokunur.
GPS fix'i varsa test rotası başlatır, radarın görünür olduğunu doğrular ve test rotasını kapatır.
Performans ekranından 12 adımlı ses testini çalıştırır ve yeni performans raporunu kaydeder.
`--listen` kullanıldığında anonsların duyulması ve müziğin kesilmesi hakkındaki gözlemi sorar.
Rapor klasörü ekran görüntülerini, sonuçları, çökme kayıtlarını, kare sürelerini ve bellek bilgisini içerir.

Çıkış kodu 0 tüm kontrollerin geçtiğini, 1 hata bulunduğunu, 2 bazı kontrollerin yapılamadığını gösterir.
GPS bağlantısı yoksa rota adımı atlanır. Tünelden geçiş, direksiyon tuşu ve klima tepkisi ayrıca gözlenir.
