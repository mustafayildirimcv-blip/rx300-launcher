# RX300 Launcher – Yapılacaklar
Son güncelleme: 3 Aralık 2026 (gece) · Güncel sürüm: v71

## A. Arabada kurulum (sırayla, tek seferde)
- [ ] Fabrika menüsünden ADB'yi aç → `adb connect <IP>:5555`
- [ ] `adb install -r rx300_v62.apk` (v60–v62 değişiklikleri dahil)
- [ ] Üstte duran pencere izni: `adb shell appops set tr.rx300.launcher SYSTEM_ALERT_WINDOW allow`
- [ ] Harita pencerelerini bir kez kapat (tam boy açılsınlar):
  - `adb shell am force-stop app.organicmaps.web`
- [ ] Derleme: `adb shell cmd package compile -m speed -f tr.rx300.launcher`
- [ ] Launcher'ı yeniden başlat: `adb shell am force-stop tr.rx300.launcher` → `adb shell input keyevent 3`
- [ ] Vosk ses modelini üniteye koy (koymadıysan)
- [ ] Spotify: normal Spotify armeabi-v7a APK'sını kur (eski spotify_lite klasörü işe yaramaz, Lite Kasım 2025'te kapandı), giriş yap, Beğenilen Şarkılar → İndir, ayarlarda Canvas'ı kapat

## B. Arabada test edilecekler (hiçbiri denenmedi)
- [ ] Sol şerit: yazısız ikonlar okunuyor mu, dokunması rahat mı
- [ ] Klima aç/kapa düğmesi: harita büyüyor mu, 1 dk sonra klima kendiliğinden gizleniyor mu
- [ ] Klima açıkken Organic Maps'te konum oku panelin altında kalıyor mu
- [ ] Seçili hava yönünün kırmızı insan/koltuk ikonu
- [ ] Müzik kapsülü ⏮ ⏯ ⏭, açılışta otomatik çalma, kapsüle uzun basınca otomatik çalma aç/kapa
- [ ] Direksiyondaki ileri/geri tuşları Spotify'da şarkı değiştiriyor mu
- [ ] Sesli: "müzik çal", "sonraki", "önceki", "durdur", "müziği kapat"
- [ ] Sesli: "bağlan" (ZLink ve Bluetooth), "seyir", "radar en yakın"
- [ ] Tünelde otomatik iç hava
- [ ] KAPAT, MODE ve DUAL tuşları
- [ ] RAM ölçümü: `adb shell cat /proc/meminfo` ve Spotify çalarken `adb shell dumpsys meminfo com.spotify.music`

## C. Açık sorunlar
- [ ] Siyah (orijinal araç) radyosu ana sayfaya dönünce susuyor → `radyo_log.txt` ve `radyo_log2.txt` logları gönderilecek:
  - `adb logcat -c` → FM'e bas, 5 sn çal, ana sayfaya dön, 5 sn bekle → `adb logcat -d > radyo_log.txt`
  - Turuncu radyoyu açıp 10 sn bekle → `adb logcat -d > radyo_log2.txt`
- [ ] Siyah radyoyu küçük pencerede açma testi: FM açıkken `adb shell dumpsys activity activities | findstr mResumedActivity` çıktısını gönder
- [ ] Turuncu (ünitenin kendi) radyosunu kapat, launcher'daki Radyo düğmesini siyah radyoya yönlendir
- [ ] Organic Maps penceresinin klima paneline binme sorunu: yeni düzenle çözülmüş olmalı, kontrol et
- [ ] ZLink: direksiyondaki ileri/geri şarkı tuşları çalışmıyor
- [ ] Bluetooth müzik: şarkı adı gösterilmiyor (istersen müzik kapsülüne eklenir)
- [ ] Geri görüş kamerası: henüz bakılmadı

## D. Hafifletme
- [ ] `adb shell pm list packages -e` çıktısını gönder, kapatılacaklar işaretlenecek
- [ ] Animasyonları tamamen kapat (0):
  - `adb shell settings put global window_animation_scale 0`
  - `adb shell settings put global transition_animation_scale 0`
  - `adb shell settings put global animator_duration_scale 0`
  - Not: klima panelinin kayma animasyonu da kapanır, panel anında açılıp kapanır. Garip davranan bir uygulama olursa 0.5'e dön.
- [ ] Arka plan taramasını kapat:
  - `adb shell settings put global wifi_scan_always_enabled 0`
  - `adb shell settings put global ble_scan_always_enabled 0`
- Dokunma: com.nwd.*, com.zjinnova.zlink, systemui, bluetooth, com.google.android.tts, launcher3

## E. Sağlamlaştırma (puanı 6'dan 8'e çıkarmak için)
- [ ] Bir hafta yeni özellik yok: sadece test ve hata düzeltme
- [ ] ADB'nin her açılışta kapanması ve IP'nin değişmesi için kalıcı çözüm
- [x] Kodu git'e al (yerel repo, 4 commit; yedek: rx300_kod.bundle)
- [ ] GitHub'a gönder: claude.ai Ayarlar → Connectors'tan GitHub'ı bağla + boş özel repo aç (ör. rx300-launcher)
- [x] MainActivity 2206 → ~1100 satır: HomeOverlays, VoiceController, NavLauncher, DriveAlerts, ExpandBtn, VoltBar, Dims (v71)
- [ ] v71 arabada ilk testte v70 ile aynı davranıyor mu? (parçalama sadece taşıma, ama arabada denenmedi; sorun olursa v70'e dön)
- [x] Boş catch blokları loglanıyor: `adb logcat -s RX`
- [x] Derleme: tools/setup.sh + tools/build.sh; araç ve anahtar yedeği bilgisayarda platform-tools/rx_derleme
- [x] Testler: tools/test.sh (164 test), tools/test_apk.py
- [x] Ev/iş adresleri kodun içinden çıktı (Places.java, git'e girmez); imza şifresi betiklerden çıktı (build/ks.pass)
- [ ] Hız limiti / radar verisi için güncelleme yolu (şu an sadece Bavyera, tek seferlik veri)

## H. "Nereye?" çevrimdışı adres araması (v69, telefonda denenecek)
- [ ] `adb install -r rx300_v71.apk` (telefon: `rx300_v71_telefon.apk`)
- [ ] `adb push adres_oberbayern_v2.bin /sdcard/Android/data/tr.rx300.launcher/files/` (17 MB, ~83 bin sokak/yer, ~870 bin ev numarası; v70 eski dosyayı okumaz)
- Giriş: haritanın sol üstünde her zaman duran "Nereye?" çubuğu + sol şeritteki büyüteç
- [ ] Sol şeritteki büyüteç → yaz ("leopold 10", "dachau", "80802") → sonuca dokun → Organic Maps rotayı başlatır
- Almanca harfsiz klavye: ä=ae=a, ö=oe=o, ü=ue=u, ß=ss=s aynı sayılır; straße/strasse/strase/str hepsi bulunur
- [ ] Ünitede arama hızını ölç (masaüstünde 10–70 ms; A133'te birkaç yüz ms bekleniyor)
- Sonra: yer adları (Hauptbahnhof, market, benzinlik) eklenebilir; kapsam bütün Bavyera'ya genişletilebilir
- Üretim: tools/adres/extract.py + build.py (oberbayern pbf'den)

## I. Genel kontrolden çıkan riskler (4 Aralık gece)
- [ ] Otomatik müzik (açılıştan 10 sn sonra Spotify'a ÇAL): araç radyosu çalarken Android sesi kısık olduğu için "müzik çalmıyor" sanıp Spotify'ı başlatabilir ve ses kaynağını radyodan Android'e çevirebilir. Arabada dene; sorun olursa kapsüle uzun basıp kapat ya da radyo kaynağını algılayıp atlayalım
- [ ] Adres dizini ilk açılışta yükleniyor (ünitede tahminen 2–4 sn) ve ~20 MB RAM tutuyor; 2 GB'ta izle

## F. Bekleyen fikirler (dondurulmuş)
- [ ] Araç verileri: CarInfo'da trip sayfası var mı bak → yoksa CAN kaydı → ya da OBD2 (ELM327) adaptörü (tüketim, menzil, motor sıcaklığı, devir, voltaj)
- [ ] Otoyol modu
- [ ] Sesli komutla ses seviyesi
- [ ] Kilometre ve bakım günlüğü
- [ ] Donanım yükseltmesi değerlendirmesi (8 GB RAM / güçlü işlemcili ünite)

## Yarın için önerilen sıra
1. A'yı bitir
2. B'yi gezerek dene (özellikle "eve git", klima düğmesi, müzik, radyo)
3. Radyo loglarını ve paket listesini gönder



## Navit kaldırıldı (4 Ara 2026)
- Ünitede okunaklı/kullanışlı bulunmadı; Organic Maps'e dönüldü (v77). Navit kodu, yamaları ve seyir sayfasındaki dönüş kartı silindi (git geçmişinde duruyor: b705b5a…ab144c9).
## Radyo sesi ana ekranda kesiliyordu — ÇÖZÜLDÜ (4 Ara 2026)
- Sebep: ünite Organic Maps'i "navigasyon uygulaması" sayıyordu (settings system navigation_packagename). Organic Maps öne gelince CAN servisi araç radyosuna kaynak=32 (navigasyon) gönderip radyoyu susturuyordu. Launcher kaynak değiştirmiyor.
- Çözüm (ünitede): `settings put system navigation_packagename none`, `navigation_classname none`, `arm_auto_start_navi_when_acc_on 0`
- [ ] İzle: radyo çalarken Organic Maps'in sesli yönlendirmesi duyuluyor mu? Duyulmuyorsa geri al: navigation_packagename=app.organicmaps.web, navigation_classname=app.organicmaps.DownloadResourcesActivity

## Park sayfası + radyo geri açma (4 Ara 2026, v85)
- Sol şeritte "P": 152 park yeri (kullanıcının listesi; koordinat/ücret kuralları doğrulanmadı), GPS'e göre sıralı, dokununca Organic Maps rota. Sesli: "park yeri", "en yakın otopark".
- Organic Maps yer imi: park_munih.kml
- Radyo geri açma: bu araç tipinde CAN servisi kaynak 14'ü araca iletmiyor (toyota_crown_12/xinchi onCanSourceChange 14 → boş). Radyo ekranı kısa açılıp ana ekrana dönülüyor.
- [ ] Ünite varsayılan ses %75 — ayar anahtarı bekleniyor
- v88: OSM'den 1043 ücretsiz herkese açık otopark eklendi (res/raw/park_osm.txt; 200'ünde süre etiketi var, 843'ünde levhaya bak). Öncelikte ücretsiz marketlerle aynı kademe. Kaynak: oberbayern-261201.osm.pbf, Münih 40 km. Adlar en yakın önemli yerden türetildi ("P · Schloss Dachau").
- v89: Kullanıcının park dosyası güvenilmez çıktı (merkez Lidl'da otopark yok; 56 marketin 21'i OSM'de konumunda yok). Hepsi OSM'den yeniden kuruldu: 546 market müşteri otoparkı (access=customers, mağazaya ≤80 m), 500 ücretsiz herkese açık (şarj/engelli/yol kenarı/<5 araç/bisiklet vb. hariç), 209 P+R, 38 OSM ile doğrulanmış ücretli. Kesinlik yerinde levhada.
- v90 (temizlik/hafifletme): Console.java ve eski ana ekran parçaları (NavCard, ModeKey, MapFrame, makeTile, placeButton, destRow, musicPanel, modeButton…) silindi: −996 satır, dex 431→409 KB. GPS tek kayıt (ana ekran Drive'ı dinliyor; önceden iki ayrı 1 sn'lik kayıt). Ağ konum sağlayıcısı yalnızca varsa (logdaki "provider doesn't exist: network" hatası gitti). Park ilk-3 sıralaması 1,82→0,55 ms.

## v91 (4 Aralık akşam): yerleşik harita
- Organic Maps artık ana ekran kutusunda değil. Kutuda uygulamanın kendi çizdiği harita var (MapView/MapRender/MapData, tools/mapgen.py).
- Veri: harita.bin (Münih 50 km, OSM, 18,5 MB) → /sdcard/Android/data/tr.rx300.launcher/files/harita.bin
- Organic Maps sadece navigasyonda ve köşe düğmesinde, tam ekran.
- Serbest pencere gereksiz: settings put global enable_freeform_support 0
- Geri dönüş: rx300_v90_omkutu.apk (git etiketi v90).
- Ünitede denenmedi: karo çizim hızı (bilgisayarda ~20–30 ms/karo), dokunma hareketleri, gündüz/gece geçişi.

## v95 (4 Aralık gece): ana ekranda tam navigasyon
- route.bin (tools/routegen.py, Münih 50 km, 30 MB): kavşak ağı, tek yön, hız, 4556 dönüş yasağı, ızgara dizini.
- RouteGraph (A*, dosya belleğe eşlenir), RoutePlan (çizgi + Türkçe manevralar), NavSession (ilerleme, sesli uyarı, yoldan çıkma), NavController (Android).
- Harita: rota çizgisi, yön-yukarı, dönüş kartı, varış/süre/mesafe çubuğu, ✕ ile bitir. Organic Maps: köşe düğmesi ve bölge dışı hedefler.
- Ünitede denenmedi: TTS sesi (ünitede ses sorunu açık), gerçek GPS ile yoldan çıkma eşiği (45 m, 3 sn).

- Not: geri dönüş APK'ları 119 (v117 kodu) ve 120 (v112 kodu) sürüm numarasıyla dağıtıldı; bundan sonraki sürümler en az 121 olmalı.

## Müzik kapağı (Bluetooth'tan)
- [ ] Bluetooth modülü kapak resmi gönderiyor mu? v125 gelen kapak yolunu kaydediyor. Spotify çalarken: `.\adb logcat -d -s RX | findstr kapak`
  - Satır varsa: kapak müzik sayfasında kendiliğinden görünür (yol biçimine göre yükleme gerekebilir: dosya / content://).
  - Boşsa: modül göndermiyor. Seçenek: şarkı adı + sanatçıyla internetten kapak arama (iTunes ya da Deezer, ünitede önbellek; internet gerekir, şarkı adı servise gider).

