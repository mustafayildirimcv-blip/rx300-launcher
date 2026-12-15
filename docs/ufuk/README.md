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

## v172–v189
- Rota ufuk perspektifinde ekran uzayında çizilir; tasarım 1280×720, `u = min(w/1280, h/720)` ile ölçeklenir
- MENÜ halkası (alt orta), yeni radyo ve adres sayfaları, belirgin geri düğmeleri, Park sayfası Ufuk görünümünde
- Solda (sürücü tarafı) çalan şarkı / radyo, önceki · oynat · sonraki
- Rota kartı ve varış saati kalın, okunaklı; rota varken radar anında manevra kartı yerine büyük "Radar" (v185)
- Ufuk çizgisi yaklaşan virajla kıvrılır (`HorizonBend.java`, testli) (v186)
- Tanıtım modu (`Demo.java`): `am start -n tr.rx300.launcher/.MainActivity --ez demo true [--es demo_from "adres"] [--es demo_to "adres"]`; ≈140 sn: radyodan kanal · klima aç · Nereye klavyesiyle adres · rota ve sürüş · Telegram · rehber · tünel ve otomatik iç hava · sesli gece/gündüz · sesli park bul (ücretli) · gösterge · benzin · park bulucu. Açılış ve palet gösterilmez; sonunda ayarlar geri yüklenir
- Açılış: `res/raw/ufuk_intro_video.mp4` (6 sn, Google Flow ile üretildi, yüzde etiketleri temizlendi) `UfukVideoIntro` ile donanım çözücüde oynar, sonda ana ekrana erir, dokununca geçilir; video yoksa fotoğraflı `UfukIntro` (v188–v189). mp4 APK'da sıkıştırılmadan paketlenir (`apktool.yml` → `doNotCompress: mp4`)

## v190–v203
- Kod/performans denetimi düzeltmeleri (v190); harita görselleri: hedef işareti, dönüş okları, kavşak büyüteci, geçilen yol, dik pinler, sokak adı, gece farları, hıza göre eğim (v191); geçilen rotadaki "hayalet çizgi" yakın düzlem kırpmasıyla giderildi (v192)
- Tanıtım modu yeniden yazıldı; Alman radyosu, İngilizce yönlendirme ve açıklamalar (`Lang.java`) (v193–v194)
- Ünitedeki imzayla uyum: ünite APK'ları Android Studio debug anahtarıyla imzalanır (`RX_KS_FILE=build/debug.keystore RX_KS_ALIAS=androiddebugkey RX_KS_PASS=android tools/build.sh <sürüm>`) (v196)
- Sesli yönlendirme aç/kapa: navigasyonda sağdaki hoparlör halkası ya da "yönlendirmeyi kapat/aç" (v198)
- Direksiyon: MODE Harita → Klima → Radyo (v200–v202); radyo çalarken ileri/geri (tuş 5/6, 16/17 ve medya düğmesi) favori istasyonlar arasında geçer (v203)

## Direksiyondaki MODE tuşu (v200–v202)

MODE (tuş kodu 23) Ufuk'ta Harita → Klima → Radyo arasında geçer. Ünitenin çekirdek servisi
(`com.nwd.kernel`) aynı tuşta DVD/SD/USB/Radyo/AUX/BT/TV kaynaklarını döndürüp kendi ekranlarını açıyor
ve AUX'ta kalırsa Android sesini ~30 sn sonra kesiyordu. Kural `KeyRuleConfig.xml`'den okunuyor;
ünite önce `$(getprop ro.nwd.config.path)/app/KeyRuleConfig.xml` dosyasına bakıyor (bizde
`/data/nwdappconfig`, adb ile yazılabiliyor), yoksa APK içindeki varsayılanı kullanıyor. Kural olmayan tuşu
ünite yalnız yayınlıyor. Ünite AUX gibi Android dışı bir kaynaktayken Android sesini navigasyon anonsu
gibi geçici karıştırıyor ve ~30 sn sonra kesiyor; radyo "çalıyor" görünür ama ses gelmez. MODE kuralı
çıkarılmış kopya `tools/unite/KeyRuleConfig.xml`:

    adb push tools/unite/KeyRuleConfig.xml /data/nwdappconfig/app/KeyRuleConfig.xml
    adb shell chmod 644 /data/nwdappconfig/app/KeyRuleConfig.xml
    adb reboot

Geri almak: dosyayı silip yeniden başlatmak.

## Premium 1 (v211): Android izleri ve yazı tipi
- Yazı tipi Inter (değişken, `app/assets/fonts/Inter.ttf`, Latin/Türkçe/Almanca alt kümesi, OFL: `Inter-OFL.txt`). `UfukFont` kalınlıkları üretir; bütün sayılar eşit genişlikte (tnum).
- `UfukToast`: Android Toast yerine Ufuk bildirimi (ana ekranda ufuk şeridi, diğer sayfalarda altta hap). `UfukDialog`: diyaloglar Ufuk panelinde.
- `UfukWindow` + `@style/Ufuk`: sayfa zemini paletten, açılış penceresi yok, 200 ms yumuşak geçiş, listelerde kenar parlaması/kaydırma çubuğu yok, imleç/seçim Ufuk mavisi.
