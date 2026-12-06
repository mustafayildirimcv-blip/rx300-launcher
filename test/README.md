# Testler

```
tools/test.sh                                   # Android gerektirmeyen bütün testler (~1 sn)
python3 tools/test_apk.py build/rx300_vNN.apk   # derlenmiş APK'nın yapısı ve imzaları
python3 tools/test_apk.py build/rx300_vNN_telefon.apk --telefon
bash tools/test_audio.sh                        # ses sırası ve BT kaynak geçişi
```

| Dosya | Ne test ediliyor |
|---|---|
| VoiceCmdTest | Türkçe sesli komut çözümleme (klima, sıcaklık/fan sayıları, gezinme, radar, müzik, çakışmalar) |
| CanDecoderTest | Arabadan alınmış gerçek klima CAN paketleri, hatalı/yarım paketler |
| AddressIndexTest | Almanca harfsiz yazım, arama sonuçları, sıralama, sınırlar, hız |
| RoadIndexTest | Koşullu hız sınırları (gün/saat), gerçek koordinatlarda yol ve sınır eşleme, tünel, hız |

Büyük veri dosyaları repoda yok: `RX_DATA` klasörüne (varsayılan `~/rx-data`) `roads.bin` ve
`adres_oberbayern_v2.bin` koyulursa ilgili testler çalışır, yoksa atlanır.
NWD kaynak geçişini ve hoparlörden gelen sesi araçta dene. **Uygulamalar → Performans → Ses testi ×12** komut cevabı ve rota anonsunu sırayla çalar. Önce telefon Bluetooth üzerinden müzik çalarken **Ses: Navigasyon** ile dene. Ardından **Ses: Medya** ile aynı testi tekrarla. Bu seçim kaydedilir ve normal anonsları da etkiler.

Her iki denemede anonsların duyulup duyulmadığını ve müziğin durup durmadığını not et. **Raporu kaydet** ile son ses olayları performans raporuna yazılır. Oynatıcının tamamlaması hoparlörde ses duyulduğunu göstermez. Test, Performans ekranından çıkınca yeni anons göndermeyi durdurur.
