# RX300 Launcher – Yapılacaklar
Son güncelleme: 3 Aralık 2026 (gece) · Güncel sürüm: v71

## A. Arabada kurulum (sırayla, tek seferde)
- [ ] Fabrika menüsünden ADB'yi aç → `adb connect <IP>:5555`
- [ ] `adb install -r rx300_v62.apk` (v60–v62 değişiklikleri dahil)
- [ ] Üstte duran pencere izni: `adb shell appops set tr.rx300.launcher SYSTEM_ALERT_WINDOW allow`
- [ ] Harita pencerelerini bir kez kapat (tam boy açılsınlar):
  - `adb shell am force-stop app.organicmaps.web`
  - `adb shell am force-stop org.navitproject.navit`
- [ ] Derleme: `adb shell cmd package compile -m speed -f tr.rx300.launcher`
- [ ] Launcher'ı yeniden başlat: `adb shell am force-stop tr.rx300.launcher` → `adb shell input keyevent 3`
- [ ] Navit: F-Droid'den kur → `adb push navit_android/. /sdcard/Android/data/org.navitproject.navit/files/`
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
- [ ] "Eve git" / "işe git" rotayı kendiliğinden başlatıyor mu (Organic Maps'te AutoStart düğme eşleşmesi)
- [ ] Navit: tema ve harita çalışıyor mu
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

## G. Seyir sayfasına Navit dönüş kartı (v69 + navit_rx300_v4, telefonda denendi)
- [ ] Ünitede F-Droid Navit kuruluysa kaldır: `adb uninstall org.navitproject.navit`
- [ ] `adb install navit_rx300_v4.apk` (yamalı Navit 0.5.8: dönüş bilgisi yayını, Android 14+ çökme düzeltmesi, arka planda donmama)
- [ ] Navit'i bir kez aç/kapat, sonra: `adb push navit_android_v4/. /sdcard/Android/data/org.navitproject.navit/files/`
  - navit_android_v4: Modern tema navit.xml'in içinde, çizgi ve yazılar ünite için 1,6 kat; +/− elle zoom (otomatik zoom kapanır), konum düğmesi takibi ve otomatik zoom'u geri açar, kaydırınca 15 sn sonra araca döner
- [ ] Navit'e arka planda konum izni (seyir sayfasındayken dönüş bilgisi taze kalsın): `adb shell pm grant org.navitproject.navit android.permission.ACCESS_BACKGROUND_LOCATION`
- [ ] `adb install -r rx300_v71.apk`
- [ ] Test: rota başlat → seyir sayfası → sol üstte koyu cam kart; Navit arkadayken mesafe launcher'ın GPS'iyle geri sayar
- [ ] Ünitede çizgi kalınlıklarını son haline getir (telefonda ~2,5 kat ince görünüyordu)
- Telefon: `rx300_v71_telefon.apk` (32+64 bit). Navit APK'ları v2 imzalı, iki cihazda da kurulur
- Not: Navit'i F-Droid'den güncelleme! Yeni sürüm gerekirse yama tekrar uygulanır (navit_patch/patch_navit.sh + tools/apk_v2.py)

## H. "Nereye?" çevrimdışı adres araması (v69, telefonda denenecek)
- [ ] `adb install -r rx300_v71.apk` (telefon: `rx300_v71_telefon.apk`)
- [ ] `adb push adres_oberbayern_v2.bin /sdcard/Android/data/tr.rx300.launcher/files/` (17 MB, ~83 bin sokak/yer, ~870 bin ev numarası; v70 eski dosyayı okumaz)
- Giriş: haritanın sol üstünde her zaman duran "Nereye?" çubuğu (navigasyon sürerken gizlenir, Navit'in dönüş kartı orada) + sol şeritteki büyüteç
- [ ] Sol şeritteki büyüteç → yaz ("leopold 10", "dachau", "80802") → sonuca dokun → Navit rotayı başlatır
- Almanca harfsiz klavye: ä=ae=a, ö=oe=o, ü=ue=u, ß=ss=s aynı sayılır; straße/strasse/strase/str hepsi bulunur
- [ ] Ünitede arama hızını ölç (masaüstünde 10–70 ms; A133'te birkaç yüz ms bekleniyor)
- Sonra: yer adları (Hauptbahnhof, market, benzinlik) eklenebilir; kapsam bütün Bavyera'ya genişletilebilir
- Üretim: /home/claude/adres/extract.py + build.py (oberbayern pbf'den)

## I. Genel kontrolden çıkan riskler (4 Aralık gece)
- [ ] Otomatik müzik (açılıştan 10 sn sonra Spotify'a ÇAL): araç radyosu çalarken Android sesi kısık olduğu için "müzik çalmıyor" sanıp Spotify'ı başlatabilir ve ses kaynağını radyodan Android'e çevirebilir. Arabada dene; sorun olursa kapsüle uzun basıp kapat ya da radyo kaynağını algılayıp atlayalım
- [ ] Navit artık arka planda da çiziyor (dönüş bilgisi için): A133'te işlemci/ısı yükünü izle
- [ ] Seyir sayfasındayken rota iptal edilirse dönüş kartı 15 dk'ya kadar açık kalabilir (Navit arkada sessiz kalıyor)
- [ ] Adres dizini ilk açılışta yükleniyor (ünitede tahminen 2–4 sn) ve ~20 MB RAM tutuyor; 2 GB'ta izle
- [ ] Navit'in kendi alıcıları (dışa açık kayıt) Android 14+ çökmesi için açıldı; başka uygulamalar sahte konum yayını gönderebilir (düşük risk)
- [x] navit.xml'deki keyboard="false" hatası düzeltildi (keyboard="0"), navit_android_v4 ve navit_telefon4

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

## Navit 32-bit çökmesi (2026-12-04)
- Ünite armeabi-v7a (32-bit). Resmi Navit libnavit.so `g_private_get` → pthread_once hatası → açılışta SIGSEGV.
- Çözüm: navit_patch/fix_armv7_gprivate.py (ikili yama) → navit_rx300_v5.apk. Ünitede test edilecek.
