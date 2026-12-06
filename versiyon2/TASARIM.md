# Tasarım 2 · kokpit

Konum: `versiyon2/` (ana uygulama: kökteki `src/`, v141).

## UI altyapısı (tespit)
XML düzen ya da Compose yok. Bütün ekranlar kod ile kurulan LinearLayout/FrameLayout + Canvas'a doğrudan
çizen özel View'lar (MapView, MusicCard, BigTile, HomeClimateBar, ClimateArt, GpsArt, PerfActivity...).
Bu yüzden tasarım sistemi `Theme.java` içinde token + çizim yardımcıları olarak tutuluyor.

## Theme.java
- Zemin: BG0 #0B0E14, BG1 #11151E
- Cam: GLASS (%85 koyu), STROKE (1dp açık kenar), SHADOW; `Theme.glass()` kart çizer
- Yazı: TXT1 / TXT2 / TXT3 / OFF opaklık sırası; `Theme.tabular()` sayılarda sabit genişlikli rakam
- Vurgu: ACC, COOL, WARM, RED, GREEN, AMBER; köşeler R_CARD 20, R_PILL 28, R_BTN 14
- DARK_MAP: harita gündüz de koyu

## Aşamalar
1. ✅ Ana ekran (v150, düğme sürücü tarafına v151): tam ekran harita sahnesi, sağda yüzen müzik + kısayol sütunu, yüzen klima dock'u,
   cam dönüş kartı ve alt bilgi çubuğu, hız + hız sınırı + yol numarası rozeti, kayan tam ekran (v150)
2. Klima sayfası
3. Gösterge sayfası
4. Park & Benzin (harita üstünde yüzen çekmece)
5. Müzik sayfası
6. Uygulamalar
7. GPS ve Performans / Ses çıkışı kartları
