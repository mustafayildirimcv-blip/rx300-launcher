# RX300 Launcher – Yapılacaklar
Son güncelleme: 6 Aralık 2026 · Güncel sürüm: v141 · Sonraki sürüm numarası: en az 140

Ayrıntılı geçmiş `git log`'da. Bu dosya yalnız bugünkü durumu ve açık işleri tutar.

## Kurulum (her yeni sürümde)
- APK'yı kur (laptop: `.\adb install -r rx300_vNNN.apk`, telefon: Bugjaeger → Install APK)
- Derleme: `cmd package compile -m speed -f tr.rx300.launcher`
- Veri dosyaları `/sdcard/Android/data/tr.rx300.launcher/files/` içinde: `harita.bin`, `route.bin`, `roads.bin`, `adres_oberbayern_v2.bin`, `vosk-tr/`
- Geri dönüş APK'ları: `rx300_geri1_v117kod.apk` (sürüm 119), `rx300_geri2_v112kod.apk` (sürüm 120)

## Ünitede yapılmış ayarlar (bilmek gerekirse)
- `settings put system navigation_packagename tr.rx300.launcher` ve `navigation_classname tr.rx300.launcher.MainActivity` (önceki değer `none`). Amaç: konuşmanın müziğin üstüne karıştırılması.
- Google konuşma motoru fabrika ayarı kaydından sonra açılmıyordu ("Do not install APK"), elle yeniden kuruldu:
  `cp /data/app/com.google.android.tts-*/base.apk /data/local/tmp/gtts.apk` → `pm install -r /data/local/tmp/gtts.apk`.
  Yeniden başlattıktan sonra `pm list packages | grep tts` ile kontrol et; kaybolduysa aynı kurulum komutu.
- Fabrika ayarlarında değişiklikten önce her sayfanın fotoğrafı çekildi. Dokunulmaması gerekenler: Reset Factory, CAN Type Set, Panel Button, Steerwheel.

## Arabada denenecek (v134–v137)
- [ ] v136: telefon bağlanıp müzik başlayınca ünitenin BT Müzik ekranı açılmadan ses geliyor mu?
  Gelmezse: `logcat -d -s RX | grep "ses kaynağı"` → önce/sonra kaynak numaraları.
- [ ] Müzik çalarken sesli komut: konuşma müziğin üstünde duyuluyor mu, sonra müzik devam ediyor mu?
- [ ] Performans sayfası: 15–20 dk kullanımdan sonra "Ekran akıcılığı" ve yeni "takılan karede ort." satırları (müzik sayfası ve rotalı harita dahil)
- [ ] Klima: AÇ (fan 2), hava yönleri, sıcaklık/fan sesli komutları (klima mantığı v134'te ayrı dosyaya taşındı)
- [ ] Radar sesli uyarısı (rozet kaldırıldı, uyarı aynı kalmalı)
- [ ] v139: haritanın sağ üstünde tam ekran düğmesinin solunda yazısız nokta: kırmızı kapalı, yeşil açık, dokununca değişir; her açılışta ve ekran yeniden açılınca kırmızı
- [ ] Klima sayfası (v137 hazır katman): görüntü aynı olmalı; koltuk ışığı artık nabız gibi atmıyor, sabit

## Açık işler
- [ ] Haritanın tam ekran düğmesi hâlâ Organic Maps'i açıyor; bizim haritayı tam ekrana büyütecek şekilde değiştirilecek (onay bekliyor)
- [ ] Ana ekran takılmaları: yeni rapordaki dağılıma göre hedefli düzeltme
- [ ] Konuşma motoru yoksa ekranda uyarı göster (yedek motor yok: eSpeak bu ünitede boş ses üretiyor)
- [ ] Bluetooth kapak resmi: `logcat -d -s RX | grep kapak` (satır yoksa modül göndermiyor)
- [ ] Bavyera haritası: `bayern-latest.osm.pbf` ile dört dosyayı yeniden üret (tahmini ~0,5 GB; önce `df -h /sdcard`)
- [ ] Almanya: katmanlı rota + dosyadan okuyan adres dizini gerekir (ayrı proje); o zamana kadar bölge dışı için Organic Maps
- [ ] Sesle adrese gitme ("Bayerstraße 9"): Almanca küçük Vosk modeli + söylenişe göre eşleştirme; önce kayıtlarla masaüstünde doğruluk ölçümü
- [ ] Mikrofon: fabrika ayarlarında mic gain / bt mic gain denemesi (görüşmede karşı taraf zor duyuyor)

## Bilinen kısıtlar
- Harita, rota ve yol verisi Münih merkezli 50 km; adresler Yukarı Bavyera
- Sürekli dinleme yok (v133): "Lexus" ve "Kaptan" küçük Türkçe modelde güvenilir değildi; sesli komut yalnız direksiyon tuşu ya da ekrandaki mikrofonla
- Ses kaynağı: ünite aynı anda tek kaynak çalar (Android ya da Bluetooth); kaynak kuralları `nwdconfig/ApplicationList.xml`

## Bekleyen fikirler
- [ ] Araç verileri (tüketim, motor sıcaklığı): CAN kaydı ya da OBD2 adaptörü
- [ ] Sesli komutla ses seviyesi
- [ ] Kilometre ve bakım günlüğü


## v140 · ses çıkışı baştan
- Speech.java: konuşma dosyaya yazılır, kendi oynatıcımızla "navigasyon yönlendirmesi" türünde çalınır; tek sıra; her konuşma RXSES kaydında (kaynak, arm, odak, bitti/hata).
- Anonslarda BT müzik artık duraklatılmıyor.
- Ses kaynağı / nwd_arm_volume_type her değişimde kayda ve Performans → "8 · Ses çıkışı" bölümüne yazılır. Orada "Ses testi" düğmesi var.
- Tünel: çıkışta iç hava 30 sn sonra kendiliğinden kapanır (TunnelMode, TunnelTest).
- Açık: BT müzik kaynağı (ünite sadece BT uygulaması öndeyken geçiyor) → Performans sayfasındaki kaynak geçmişi ile çözülecek.

## v141 · geçiciden kalıcıya
- Haritadaki tam ekran düğmesi artık Organic Maps açmıyor: kendi haritamız tam ekran olur (sağ sütun gizlenir), aynı düğme ya da geri tuşu ile döner. NavLauncher.openNav silindi.
- Konuşma motoru açılamazsa açılışta bir kez ekranda uyarı.
