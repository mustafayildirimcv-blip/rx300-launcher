# RX300 Launcher

2004 model Lexus RX300'deki NWD / Hizpo Android 10 araç ünitesi (**Allwinner A133, 2 GB RAM, 1280×720, `armeabi-v7a`**) için sıfırdan saf Java ve Android SDK ile geliştirilmiş hafif, hızlı ve araç kokpitine özel launcher.

> Harici ağır UI kütüphanesi (Jetpack Compose, Material3, WebView harita vb.) yoktur; tüm arayüz ve vektör harita doğrudan Android `Canvas` ve hafif `View` bileşenleriyle çizilir.

---

## Ürün Özellikleri

### 1. Ana Kokpit & Liquid Glass Arayüz (`MainActivity`, `Theme`, `LeftBar`)
- **Sabit Sol Bar (`LeftBar`):** Her ekrandan tek dokunuşla Ana Ekran, Klima, Müzik, Uygulamalar ve Hızlı Kısayollara geçiş.
- **Bölünmüş / Tam Ekran Harita (`Layout` İkonu):** Sağ üstteki tek dokunuşluk düzen ikonu ile `%100 Tam Harita` ↔ `3/4 Harita + Medya` (`MusicCard`) arasında animasyonlu geçiş; altta simetrik Liquid Glass CAN klima çubuğu (`HomeClimateBar`: kompakt `⏻` güç ikonu, yazısız fan butonu, sürücü/yolcu sıcaklık kapsülleri).
- **Online Radyo & Bluetooth Medya Kartı (`MusicCard`):** İnternet radyosu çalarken yeşil **`ONLINE RADYO`** rozetiyle istasyon adını ve Play/Pause kontrolünü gösterir; Bluetooth aktifken **`BLUETOOTH`** moduna döner.
- **Gündüz / Gece Modu (`Sun`, `Theme`):** Harita ve kartlar için tek dokunuşla gündüz/karanlık mod geçişi.
- **Hız & Hız Limiti Kartı:** Konumdan bağımsız sol altta sabit hız göstergesi ve `roads.bin` üzerinden anlık yol hız limiti.
- **Recenter Butonu:** Harita kaydırıldığında tek dokunuşla mevcut konuma ve gidiş yönüne dönüş.

### 2. Çevrimdışı Vektör Harita & Navigasyon (`MapView`, `MapData`, `RouteGraph`)
- **Özel Vektör Harita (`harita_munih_v1.bin`):** `tools/mapgen.py` ile OSM verisinden üretilen ikili format; çizilen karolar `TileDisk` üzerinden diskte önbelleklenir ve ilk açılışta dahili flash belleğe alınır.
- **Çevrimdışı Rota Motoru (`route.bin`):** İnternetsiz rota hesaplama (`RouteGraph`, `RoutePlan`), sapma halinde otomatik yeniden rota (`NavController`, `NavSession`).
- **Büyük Dönüş Kartı & ETA Çubuğu:** `540×148` boyutunda Liquid Glass dönüş kartı (büyük manevra oku, mesafe ve kalın sokak adı) + altta varış saati (ETA), kalan süre, mesafe ve durdurma butonu.
- **Sesli Yönlendirme (`Speech`, `SpeechQueue`):** Android TTS üzerinden dönüş anonsları.
- **Gizli Rehber / Audio Tour (`AudioTour`, `DriveAlerts`):** Varsayılan olarak kapalıdır; sağ alttaki **`Rehber: Kapalı/Açık`** butonuyla açılıp kapatılır. Münih, Oberbayern ve Alp güzergahlarındaki göl, şato, manastır ve dağ geçitlerinin (Andechs, Tegernsee, Starnberger See, Zugspitze/Eibsee, Neuschwanstein, Walchensee, Sylvenstein vb.) 500–900 m yakınından geçerken çalan radyoyu (`RadioService.duck`) kısarak gidiş yönüne göre (*"Sağınızda 12. yüzyıldan kalma Andechs Manastırı var."*) 1 cümlelik sesli bilgi verir.

### 3. Akıllı Adres & Mekan Arama (`NereyeActivity`, `AddressIndex`, `OnlineSearch`)
- **Çevrimdışı `RXA2` İndeksi (`adres_oberbayern_v2.bin`):** Oberbayern bölgesi için 80.000+ sokak ve kapı numarası (`< 5 ms` arama, `ISO-8859-1` bayt dizisi + ikili arama).
- **Almanca/Türkçe Normalizasyon:** `ä/ae→a`, `ö/oe→o`, `ü/ue→u`, `ß/ss→s`, `straße/strasse→str`, tire (`-`) ve noktalama temizliği.
- **Ara Yazım & Önce Numara Desteği:**
  - `Senefelderstra` / `Senefelderstrass` gibi yarım bırakılan `-straße` eklerinde sonuç kaybolmaz (`trimPartialStr`).
  - **Önce numara, sonra sokak** yazılabilir (`7 senef` → `Senefelderstraße 7`, `15 franz` → `Franz-Joseph-Strauß-Ring 15`).
- **2 Sütunlu Ekran & Akıllı Klavye:** Solda arama sonuçları / Ev & İş / Son Gidilenler, sağda Yıldızlı Yerler (`★`). Her satırda konuma uzaklık (`m` / `km`) ve sokağı kutuya aktaran **`↘`** butonu bulunur. Klavyede rakam/harf ton ayrımı, dokunsal geri bildirim ve eşleşen olası sonraki harfleri **`bold` camgöbeği (`#67E8F9`)** renkle aydınlatma vardır.
- **Online POI Yedeği (`OnlineSearch`):** Çevrimdışı indekste sonuç 4'ten azsa arka planda ücretsiz **Photon (OSM)** API'sinden konum öncelikli işletme/mekân araması yapılır; seçilen nokta yine çevrimdışı rota motoruyla açılır.

### 4. Telefondan Arabaya Adres, Kokpit Menüsü & Yolcu Modu (`SendToCar`)
- **Telegram Bot (IP'den Bağımsız):** `Nereye → Bot` üzerinden `@BotFather` token'ı girildikten sonra long-polling (`getUpdates`) ile çalışır; ilk mesaj atan sohbet araç sahibi (`tg_chat_id`) olarak otomatik kilitlenir.
  - **Navigasyon:** Bota **adres, mekân adı, koordinat, Telegram konum pini** veya **Google Maps paylaşım linki** (`maps.app.goo.gl` kısa linkleri ve AB consent yönlendirmeleri dahil) gönderildiğinde rota anında başlar.
  - **Butonlu Kokpit Menüsü (`menu`, `/menu`, `/start`):** Simetrik 3 sütunlu inline butonlar:
    - Klima: `❄️ Klima Aç/Kapa`, `🌫 Ön Buğu`, `⚙️ AUTO`, `🌡 20°C / 22°C / 24°C`, `💨 Fan 2 / 3 / 4` (`klima` / `/klima` yazınca da doğrudan klima menüsü açılır)
    - Radyo: `📻 Radyo Seç` (ülke: `TR`, `DE`, `UA` ve kategori: `Rock`, `Chill/Road`, `Pop`, `Jazz`, `Haber` → 8 kanallı liste), `📻 Kral Pop`, `⏹ Radyo Dur` (`radyo` / `/radyo` yazınca da radyo menüsü açılır)
    - Araç: `📍 Araç Konumu`, `📊 Araç Durumu`
  - **Arka Plan Ağ Koruması (`BotService`):** Bot token kayıtlıyken hafif ön-plan servisiyle arka planda ağ bağlantısını canlı tutar.
  - **Metin Komutları:** `/klima`, `/bugu`, `/auto`, `/ic`, `/sicaklik 22` (`16–30 °C`), `/fan 3` (`1–5`), `/radyo <istasyon>` / `/radyo dur`, `/nerede`, `/durum`.
  - **Yolcu Modu (`/yolcu ac` | `/yolcu kapat`):** Varsayılan olarak kapalıdır (yalnızca araç sahibi komut verebilir). Araç sahibi `/yolcu ac` dediğinde araçtaki diğer yolcular da aynı bota `/menu`, klima, radyo ve adres gönderebilir.
- **Yerel Ağ HTTP Sunucusu:** Hotspot/Wi-Fi üzerinde `8300` portunda mini web arayüzü + `NsdManager` (`rx300`) mDNS kaydı.

### 5. CAN Bus Klima & Otomatik Tünel Modu (`Climate`, `CanDecoder`, `TunnelMode`)
- **NWD CAN Servisi (`com.nwd.can.setting`):** Çift bölgeli sol/sağ sıcaklık, A/C, AUTO, DUAL, fan kademesi, hava yönü, ön/arka cam buğu çözme okuma ve kontrol (`0x6E / 0x01` CAN paketleri).
- **Klima Makroları (`ClimateCtl`, `ClimateMacro`):** Hedef sıcaklığa veya fan kademesine adım adım otomatik geçiş.
- **Otomatik Tünel Modu (`TunnelMode`):** `roads.bin` verisinden tünele girildiği algılandığında (> 15 km/h) iç hava sirkülasyonunu otomatik açar; tünelden çıktıktan 30 sn sonra (yalnızca kendisi açtıysa) dış havaya geri döner.

### 6. Bluetooth Müzik (`nwdbt`) & Çevrimdışı Sesli Komut (`Vosk`)
- **Doğrudan BT Modül Bağlantısı (`BtMusic`, `BtSource`, `BtAnnounce`):** NWD ünitenin `com.bt.bc03` (`com.bt.BTFeature`) servisine Binder ile bağlanarak AVRCP ID3 şarkı adı/sanatçı bilgisini okur; Play/Pause/İleri/Geri ve açılışta BT ses aktifleştirme yapar.
- **Çevrimdışı Türkçe Sesli Komut (`OfflineVoice`, `VoiceController`, `VoiceCmd`):** Vosk `0.3.47` + JNA ile internet olmadan direksiyon tuşu veya ekrandaki mikrofonla adres/klima/navigasyon komutları.

### 7. Dünya Radyoları (`RadioActivity`, `RadioService`, `RadioApi`)
- **Ücretsiz `Radio-Browser` API (`api.radio-browser.info`):** Anahtarsız Türkiye (`TR`), Almanya (`DE`), Ukrayna (`UA`), `Road`, `Rock` kategorileri, isimle arama ve `♥` Favoriler.
- **Arka Plan Çalma:** `MediaPlayer` + `MediaSession` + Ön Plan Servisi (`RadioService`) ile harita/navigasyona dönüldüğünde kesintisiz çalma (~5 MB RAM).

### 8. Benzinlikler & Canlı Tankerkönig Fiyatları (`FuelActivity`, `FuelData`, `Tankerkoenig`)
- **480 İstasyon (Münih 50 km):** `app/res/raw/fuel_osm.txt` üzerinden mesafe, adres ve 24 saat / çalışma saati bilgisi.
- **Canlı Fiyatlar & Açık/Kapalı Durumu:** Üstteki `Anahtar` butonuyla ücretsiz Tankerkönig API anahtarı (`creativecommons.tankerkoenig.de`) girildikten sonra **`Fiyat Yenile`** butonuna basıldığında anlık **E10 / E5 / Diesel (`€`)** fiyatları ve **`AÇIK` / `KAPALI`** rozetleri çekilir (sürekli arka plan isteği atmaz; manuel yenileme + 3 dk önbellek).

### 9. Yol Bilgisayarı, Hız Kadranı, Park, Uygulamalar & Performans
- **Yol Bilgisayarı (`TripActivity`, `TripStats`):** **Bu Sürüş**, **Bu Ay (Ay Başından Beri)** (toplam km, süre, ort./maks. hız, tahminî yakıt), **Bugün**, **Geçen Ay** ve **Genel Toplam** (kalıcı sayaç).
- **Hız Sayfası (`SpeedActivity`):** Lexus Optitron kadran tasarımı, maksimum hız ve yol hız limiti.
- **Park (`ParkActivity`, `ParkData`):** En yakın otoparklar ve harita görünümü.
- **Uygulamalar (`AppsActivity`):** 5 sütunlu modern vektörel squircle ikonlar (`Benzin`, `GPS Durumu`, `Performans`, `Yol Bilgisayarı`, `Dünya Radyosu`) + yüklü Android uygulamaları.
- **Performans & GPS (`PerfActivity`, `PerfMonitor`, `GpsActivity`, `RescueActivity`):** Kare süresi, CPU/bellek izleme, uydu sinyali ve kurtarma modu (`PERFORMANS.md`).

---

## Teknik Mimari & Modül Özeti

| Alan | Dosyalar |
| :--- | :--- |
| **Ana Kokpit & Tema** | `MainActivity.java`, `Theme.java`, `LeftBar.java`, `Dims.java`, `Ui.java`, `HomeTiles.java`, `HomeOverlays.java` |
| **Harita & Navigasyon** | `MapView.java`, `MapData.java`, `MapRender.java`, `TileDisk.java`, `RouteGraph.java`, `RoutePlan.java`, `NavController.java`, `NavSession.java`, `NavLauncher.java` |
| **Adres & Online Arama** | `NereyeActivity.java`, `AddressIndex.java`, `OnlineSearch.java`, `SendToCar.java` |
| **CAN & Klima** | `Climate.java`, `ClimateActivity.java`, `ClimateCtl.java`, `ClimateMacro.java`, `CanDecoder.java`, `CanProbeActivity.java`, `HomeClimate.java`, `HomeClimateBar.java`, `TunnelMode.java` |
| **Konum & Yol Bilgisayarı** | `Drive.java`, `DriveAlerts.java`, `RoadIndex.java`, `SpeedActivity.java`, `TripStats.java`, `TripActivity.java`, `GpsActivity.java`, `GpsBadge.java` |
| **Ses, BT & Radyo** | `BtMusic.java`, `BtSource.java`, `BtAnnounce.java`, `MusicCard.java`, `MusicActivity.java`, `MediaListener.java`, `OfflineVoice.java`, `VoiceController.java`, `VoiceCmd.java`, `RadioApi.java`, `RadioService.java`, `RadioActivity.java` |
| **Benzin, Park & Sistem** | `FuelData.java`, `FuelActivity.java`, `Tankerkoenig.java`, `ParkData.java`, `ParkActivity.java`, `ParkPopup.java`, `AppsActivity.java`, `Apps.java`, `PerfActivity.java`, `PerfMonitor.java`, `DataFiles.java`, `RxLog.java` |

### İzinler (`app/AndroidManifest.xml`)
- `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION` (GPS, hız, yol ve mesafe hesapları)
- `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` (Tankerkönig, Photon POI, Radio-Browser, Telegram Bot, SendToCar HTTP)
- `FOREGROUND_SERVICE` (arka plan radyo servisi)
- `RECORD_AUDIO` (Vosk sesli komut), `BLUETOOTH` / `BLUETOOTH_ADMIN`, `READ_EXTERNAL_STORAGE`, `SYSTEM_ALERT_WINDOW`, `REORDER_TASKS`

---

## Derleme
```bash
cp src/tr/rx300/launcher/Places.java.example src/tr/rx300/launcher/Places.java   # Ev/İş adreslerini doldur
export RX_KS_PASS=...                                                            # build/rx.jks şifresi
tools/setup.sh                                                                   # araçları kontrol et (bir kez)
tools/build.sh <sürüm>                                                           # araç ünitesi: 32-bit (armeabi-v7a)
ABIS="armeabi-v7a arm64-v8a" SUFFIX=_telefon tools/build.sh <sürüm>              # telefon testi için
```
Gerekenler: JDK, Python 3 + `cryptography`; araçlar `~/.rx-tools`, kütüphaneler `third_party/` (bkz. `tools/setup.sh`).

## Test
```bash
tools/test.sh                                 # masaüstü birim testleri
python3 tools/test_apk.py build/rx300_vNN.apk # APK yapısı ve imzaları
```
Ayrıntı: `test/README.md`

## Çevrimdışı Veri Dosyaları
- `harita_munih_v1.bin` / `harita.bin`: vektör harita (`tools/mapgen.py`)
- `route.bin`: rota ağı (`tools/routegen.py`)
- `roads.bin`: yol adları, tüneller ve hız limitleri (`tools/osm/`)
- `adres_oberbayern_v2.bin`: adres dizini (`tools/adres/extract.py` + `tools/adres/build.py`)
- Ünitede konumu: `/sdcard/Android/data/tr.rx300.launcher/files/`

Yapılacaklar: `YAPILACAKLAR.md`
