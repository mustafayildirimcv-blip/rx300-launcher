# Testler

```
tools/test.sh                                   # Android gerektirmeyen bütün testler (~1 sn)
python3 tools/test_apk.py build/rx300_vNN.apk   # derlenmiş APK'nın yapısı ve imzaları
python3 tools/test_apk.py build/rx300_vNN_telefon.apk --telefon
```

| Dosya | Ne test ediliyor |
|---|---|
| VoiceCmdTest | Türkçe sesli komut çözümleme (klima, sıcaklık/fan sayıları, gezinme, radar, müzik, çakışmalar) |
| NavTurnTest | Navit dönüş türü (EN/DE/TR), mesafe okuma, yayın sonrası geri sayım ve kapanma |
| CanDecoderTest | Arabadan alınmış gerçek klima CAN paketleri, hatalı/yarım paketler |
| AddressIndexTest | Almanca harfsiz yazım, arama sonuçları, sıralama, sınırlar, hız |
| RoadIndexTest | Koşullu hız sınırları (gün/saat), gerçek koordinatlarda yol ve sınır eşleme, tünel, hız |

Büyük veri dosyaları repoda yok: `RX_DATA` klasörüne (varsayılan `~/rx-data`) `roads.bin` ve
`adres_oberbayern_v2.bin` koyulursa ilgili testler çalışır, yoksa atlanır.
Arabaya bağlı kısımlar (klima servisi, pencereler, ses, Navit) burada test edilemez; YAPILACAKLAR.md'deki araç testleri onlar için.
