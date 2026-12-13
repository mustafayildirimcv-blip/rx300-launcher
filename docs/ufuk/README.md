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

## v171
- Gösterge: dev hız + ince yay, zeminde hızla akan şerit çizgileri, solda sınır ve yol, sağda yolculuk
- Müzik: kapak ufkun üstünde, zeminde yansıması, ince oynatma düğmeleri
- Sesli komut: gökyüzünde söylenen söz, ufuk çizgisi sesle dalgalanır (anlaşıldı yeşil, anlaşılmadı kırmızı)
- Radar yakında ya da hız aşımında ufuk kırmızı parlar; radar mesafesi gökyüzünde
- Nereye, Benzin, Park, Radyo, Yolculuk, Adreslerim, Uygulamalar: palet renkleri, sol şerit yok; benzin haritası palet renginde
- Sesli: "gece modu", "gündüz modu", "otomatik renk", "renk kum / adaçayı (yeşil) / lavanta (mor) / grafit (gri) / buz (mavi)"
- Ortak çizim: `UfukArt.java`

## Henüz eski görünümde
GPS ve Performans (tanılama sayfaları).
