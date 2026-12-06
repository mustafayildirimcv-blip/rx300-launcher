# Fikirler ve ünite notları
Son güncelleme: 6 Aralık 2026. Eski günlük notları git geçmişinde (bu dosyanın önceki sürümleri).

## Yapıldı
- Tünel modu: tünelde iç hava, çıkınca 30 sn sonra dış hava (DriveAlerts)
- Hız sayfası: Optitron kadran, hız sınırı, yolculuk bilgileri (SpeedActivity)
- Çevrimdışı yol dosyası roads.bin (tools/osm), harita, rota ve adres dosyaları

## Bekleyen fikirler (onay bekliyor)
- Otoyol modu (sade ekran, büyük hız ve sonraki çıkış)
- Hız sınırı aşımında bip
- Fahrtenbuch / kilometre ve bakım günlüğü
- Mola hatırlatıcısı
- Ekran parlaklığını saate/güneşe göre ayarlama
- Araç verileri (tüketim, motor sıcaklığı): CAN kaydı ya da OBD2 adaptörü
- Sesli komutla ses seviyesi

## Ünite hakkında öğrenilenler
- İşlemci 32 bit (armeabi-v7a), 2 GB RAM, /data ~25 GB
- Konuşma motoru: Google TTS (armeabi-v7a) çalışıyor; eSpeak bu ünitede boş ses üretiyor (denendi, 3 Aralık)
- Ses tanıma: Google ses tanıma servisi yok; Vosk küçük Türkçe model kullanılıyor (sözlükte "sürüş", "buğu", "fanı", "Lexus", "Kaptan" yok)
- Ses kaynağı tek kanal: Android ya da Bluetooth ya da araç radyosu (kaynak 14). Kaynak kuralları nwdconfig/ApplicationList.xml
- Radyo kaynağı açıkken Android sesi kesiliyor; uygulama konuşacakken radyoyu susturup sonra geri açıyor (VoiceController.radioDuck)
- Fabrika ayarı kaydı Google TTS'yi "yükleme" listesine alabiliyor; geri kurulum YAPILACAKLAR.md'de
