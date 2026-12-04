# Kayıtlı fikirler (sonra yapılacak)

## Tünel modu  (2026-11-29, kullanıcı: "kaydet, o fikir iyi")
- Hızla giderken (>30 km/sa) GPS sinyali aniden kesilirse -> tünel varsay.
- İç hava (RECIRC) kendiliğinden açılır; sinyal geri gelince / 3 dk sonra eski haline döner.
- Kullanıcı zaten iç havayı açtıysa dokunma. Ekranda küçük "TÜNEL" etiketi.

## Hız sayfası (sağa kaydırınca)  (2026-11-29, kullanıcı: "notlara ekle")
- Görsel: notlar/rx300_hiz_sayfasi.png, çizim betiği: notlar/hiz_sayfasi_taslak.py
- Ayrı tam ekran Activity (SpeedActivity); ana ekranda sağa kaydırınca kayarak açılır, geri kaydırınca kapanır
  (harita freeform penceresi bu sayede sorun çıkarmaz: tam ekran activity üstte kalır).
- Kadran: 0–220 km/sa, 270° yay, her 20'de rakam; dış halkada ilerleyen ışık şeridi
  (mavi → beyaz, hız sınırı üstü turuncu-kırmızı), ucunda parlayan nokta + ince beyaz ibre.
- Hız sınırı noktası kadranda kırmızı nokta; sınır üstü ölçek turuncu tonda.
- Orta: büyük ince GPS hızı, "km/sa", altında "gösterge ≈ X" (tek seferlik kalibrasyon katsayısı).
- Sol: trafik levhası biçiminde hız sınırı + yol adı (Bayern için çevrimdışı OSM maxspeed dosyası; ilk sürümde yok).
- Sağ: ortalama hız, en yüksek hız, süre, mesafe (yolculuk başına).
- Üst: gidiş yönü (KUZEYDOĞU) ve rakım. Alt: sayfa noktaları, "‹ harita".
- Yasal not: Almanya'da radar uyarısı yasak (StVO §23 1c) — eklenmeyecek.

## YAPILDI v39 — çevrimdışı yol dosyası (2026-12-02)
- tools/osm/extract.py + build.py: Geofabrik .osm.pbf -> roads.bin (RXR1). Oberbayern: 292k yol, 17.8 MB, 80 radar.
- Ünitede: /sdcard/Android/data/tr.rx300.launcher/files/roads.bin (yoksa /sdcard/roads.bin).
- Klima panelinin üst sırası: sol = hız sınırı levhası + GPS hızı (aşımda yanıp söner), sağ = yol adı + radar/ileri sınır/tünel.
- Radar: varsayılan KAPALI; yol adına basılı tutunca diyalog (StVO §23 1c uyarısıyla).
- Başka bölge: pbf'yi indir, extract.py + build.py, birden çok bölge için roads.pkl'leri birleştir.

## Yapılacaklar (2 Aralık 2026)
- Kullanıcı: v43 kur, roads.bin seç, `cmd package compile -m speed` (OM, launcher, zlink, bt.music, klavye), OM hızlandırma adımları, ilk sürüş geri bildirimi.
- Onay bekleyen: otoyol modu, tünel modu, sınır aşımı bip, Fahrtenbuch, mola, oto parlaklık, sesli komut (bas-konuş), ön kamera uyarıları (yedek telefon?).
- Açık sorunlar: ZLink direksiyon tuşları, OM TTS, geri kamera, BT müzik şarkı bilgisi, KAPAT/MODE/DUAL araç testi.
- Yeni ekran: decoder etiketi fotoğrafı (Raise?), ilan linkleri.
- Kural: yeni APK kurulum komutlarına compile satırı ekle.
- (3 Ara) v45 sesli komut: "Ses tanıma servisi yok". Ertelendi. Yapılacak: pm list packages -d; pm enable com.google.android.googlequicksearchbox; settings put secure voice_recognition_service com.google.android.googlequicksearchbox/com.google.android.voicesearch.serviceapi.GoogleRecognitionService; cmd package query-services -a android.speech.RecognitionService.
- (3 Ara) Organic Maps sesi çözüldü: Google TTS 22.10 armeabi-v7a APK kuruldu (eSpeak bu ünitede boş ses üretiyor). Radyo kaynağı (14) açıkken Android sesi kesiliyor.
- (3 Ara) Ünite: armeabi-v7a, /data 25G %19 dolu. Harita penceresi klima üst sırasını örttü (rota başlatınca?) — X ile kapat + ana ekran; kalıcı çözüm bekliyor.
- (3 Ara 14:26) Vosk çevrimdışı ses: kod hazır (OfflineVoice.java, stubs/ ile derleniyor). Kullanıcı 3 dosyayı indirdi (vosk-model-small-tr-0.3.zip, vosk-android-0.3.47.aar, jna-5.13.0.aar) — PC köprüsü kapalıydı. Sonraki adım: dosyaları platform-tools'tan stage et → tools/build_vosk.sh <vosk.aar> <jna.aar> 46 → commit. Kurulum: adb install -r rx300_v46.apk; adb push vosk-model-small-tr-0.3.zip /sdcard/Download/ ; compile -m speed. Uygulama zip'i ilk mikrofon basışta files/vosk-tr'ye açar.
- (3 Ara 14:31) v46 üretildi (Vosk + JNA, kendi AudioRecord döngüsü; org.vosk.android dex'ten çıkarıldı çünkü lambda). Telefonla gönderildi. Kurulum Bugjaeger ile; model zip /sdcard/Download'a. Henüz denenmedi.
- (3 Ara 15:35) v52: vosk-model-small-tr-0.3 sözlüğünde sürüş/buğu/fanı/serinlet/navigasyon/mod YOK. Komutlar: 'seyir modu', 'buhar', 'fan üç'. Model düz klasör (final.mdl), am/ değil — her seferde yeniden açma hatası düzeltildi. v51: om://map + AutoStart (Rota→Başlat), OM 'only from current location' sorunu için.
- (3 Ara 18:05) v57: şerit B (ZLink, Müzik, Telefon, Uygulama / Ev, İş, Seyir), 116dp, mikrofon kaldırıldı (direksiyon tuşu 89). Navit modern tema Android'e uyarlandı: platform-tools/navit_android (navit.xml, layout, icons, bayern_yollar.bin) → /sdcard/Android/data/org.navitproject.navit/files/. Navit henüz kurulmadı/denenmedi.
