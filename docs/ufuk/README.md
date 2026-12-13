# Ufuk tasarımı (dal: ufuk-tasarim)

Üstte gökyüzü (yazılar), ortada ufuk çizgisi, altta perspektifli zemin (harita). Kutu yok; dokunulacak yerler ince çizgi, halka ya da altı çizili yazı.

## Kod
- `Ufuk.java`: paletler (gündüz 5: Buz, Kum, Adaçayı, Lavanta, Grafit · gece 1), mod (otomatik / gündüz / gece), harita renkleri
- `UfukHome.java`: ana ekranın bütün yazı ve düğmeleri, menü sayfası, palet seçici
- `UfukClimate.java`: araçlı klima sayfası (ClimateActivity içinde)
- `MapView`: `setUfuk(true, ufuk)` ile harita perspektifli zemine yatırılır, sis, palet renkli rota
- Kapatmak için: `settings` yok, tercih `rx/ufuk=false` (eski ana ekran döner)

## Kullanım
- Sağ üst halka: dokun → otomatik / gündüz / gece; basılı tut → palet seçici
- Alt orta "menü": Benzin, Park, Gösterge, Müzik, Radyo, Klima, Uygulamalar, Yolculuk, Adreslerim, Performans
- Sıcaklık ya da fana dokun → klima sayfası

## Sırada
Nereye, Müzik, Gösterge, Benzin & Park, sesli komut ve radar uyarısı sayfalarının ufuk sürümü (taslaklar `docs/ufuk/`).
