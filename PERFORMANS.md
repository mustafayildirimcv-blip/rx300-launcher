# Performans kontrol listesi: durum (v128)

Kaynak: "Android Maksimum Performans Kontrol Listesi" (18 başlık).
İşaretler: ✓ sağlanıyor · ◐ kısmen · ✗ sağlanmıyor · ⏱ ünitede ölçülmeli (Performans sayfası ölçüyor) · — bu uygulamada yok/uygulanamaz.

Anlık ölçüm: **Uygulamalar → Performans**. "Raporu kaydet" ile `/sdcard/Android/data/tr.rx300.launcher/files/perf_rapor.txt`
(`.\adb pull /sdcard/Android/data/tr.rx300.launcher/files/perf_rapor.txt`).

## 1. CPU
| Madde | Durum | Not |
|---|---|---|
| Boşta/normal/yoğun CPU ölçümü | ⏱ | Performans sayfası: 10 sn'de bir CPU %, son 5 dk ortalama ve tepe |
| Ana thread bloke edilmemeli | ◐ | Harita, rota, adres, ses, karo diski arka planda. Park/benzin verisi ilk açılışta ana thread'de okunuyor (küçük). StrictMode denetimiyle doğrulanacak |
| Thread sayısı sınırlı, havuz | ✓ | v128: kısa işler `Bg` (en çok 2), klima komutları tek sıralı thread (önceden her tuş basışında yeni thread) |
| Busy-wait yok | ✓ | Döngüler Handler/bekleme ile |
| Algoritma karmaşıklığı | ✓ | Rota A* (yığın), adres araması anahtar dizisinde tek tarama, harita bbox ayıklama |
| Termal/uzun yük testi | ⏱ | Soak: Performans sayfası 1 saatlik örnek tutar |
| JNI yalnız gerekçeyle | ✓ | Yalnız Vosk (ses tanıma) |

## 2. RAM
| Madde | Durum | Not |
|---|---|---|
| Startup/idle/peak ayrı | ⏱ | PSS (dakikada bir), Java, native; tepe değerler |
| Java/native/toplam izleme | ✓ | Performans sayfası |
| Sızıntı arama | ◐ | StrictMode: Activity, kapatılmamış dosya, kayıtlı alıcı sızıntıları (isteğe bağlı). LeakCanary yok |
| Gereksiz nesne/kopya | ◐ | Harita karesinde liste yalnız eksik karoda (v127), müzik sayfası gölgelendiricileri önbellekte. Klima sayfası karede birkaç RectF üretiyor |
| GC sıklığı | ⏱ | Dakikadaki GC sayısı |
| Bitmap ekran boyutuna göre | ✓ | Karolar RGB_565, kadran yalnız kadran boyutu (v127), kapak hedef boyutta açılır (v128) |
| RAM cache üst sınırı, disk cache ayrı | ✓ | 40 karo (RAM), 30 MB karo diski (en eskisi silinir) |
| Büyük veriler gereksiz tutulmamalı | ✓ | Rota ağı ve hız limitleri bellek eşlemeli; adres anahtarları bayt (v127) |
| Lifecycle sonunda bırakma | ✓ | Benzin haritası, kadran, müzik sayfası Bluetooth bağı, GPS dinleyicisi |
| Low-memory callback | ✓ | Harita karoları, adres dizini, (uyanma kapalıysa) ses modeli |
| Object pooling yalnız kanıtla | ◐ | Karo bitmap havuzu (8); ölçülmedi |
| Diğer uygulamalara pay | ✓ | Sürekli dinleme yok (v133); ses modeli bellek azalınca bırakılır |

## 3. Açılış
| Madde | Durum | Not |
|---|---|---|
| Cold/warm/hot ayrı | ◐ | Soğuk açılış (süreç → ilk ekran) ölçülüyor; warm/hot ayrı ölçülmüyor |
| İlk Activity'de iş minimum | ◐ | Görünmeyen eski klima paneli hâlâ kuruluyor (13 görünüm) |
| Lazy başlatma | ✓ | Ses modeli ilk ekrandan 4 sn sonra, park verisi haritadan sonra, adres dizini "Nereye?"de |
| Dosya/veri ilk ekranı bloke etmemeli | ✓ | Harita, park, benzin arka planda |
| Ağ ön koşul değil | ✓ | Tamamen çevrimdışı |
| Hedef cihazda ölçüm | ⏱ | RXPERF kaydı + Performans sayfası |

## 4. UI ve çizim
| Madde | Durum | Not |
|---|---|---|
| Kare süresi ve takılma ölçümü | ✓ | v128: her ekran için kare sayısı, ortalama, takılan %, yavaş/donan kare (FrameMetrics) |
| UI thread'de I/O yok | ◐ | Bkz. 1 |
| Görünüm hiyerarşisi sığ | ✓ | Ekranların çoğu tek özel çizim görünümü |
| Overdraw/tekrar çizim | ◐ | Müzik kartı arkadayken çizilmiyor (v128); KLİMA fanı sabit (v117); müzik sayfasında zemin ve yazılar hazır katmandan, her karede yalnız dalga ve eşitleyici (v135, masaüstünde kare 9,9 → 3,0 ms, görüntü birebir aynı); klima sayfası aynı yöntemle (v137, 10,9 → 2,9 ms) |
| RecyclerView/Compose | — | Kullanılmıyor (Uygulamalar ekranı GridView, görünüm yeniden kullanır; uygulama adları bir kez okunur, sıralama ve çizimde PackageManager çağrılmaz — v135) |
| Görseller hedef boyutta | ✓ | Bkz. 2 |
| Canvas çizimi cihazda profillenmeli | ⏱ | Kare ölçümü bunu sağlar |

## 5. GPU
| Madde | Durum | Not |
|---|---|---|
| GPU yükü izleme | ✗ | Uygulama içinden ölçülmüyor (`adb shell dumpsys gfxinfo tr.rx300.launcher`) |
| Standart çizim | ✓ | Android Canvas, donanım hızlandırma açık |
| Doku boyutu | ✓ | Bkz. bitmap |
| Animasyonlar yalnız gerektiğinde | ✓ | Klima sayfası, müzik (çalarken 12 kare/sn), mikrofon kartı yalnız görünürken |
| Sadeleştirilmiş mod | ✗ | Yok |

## 6. Depolama
| Madde | Durum | Not |
|---|---|---|
| Okuma/yazma gecikmesi ölçümü | ◐ | Karo diski: diskten okuma ve çizim ortalaması (RXPERF) |
| I/O ana thread dışında | ◐ | Bkz. 1 |
| Küçük/sık yazma birleştirme | ✓ | Tercihler `apply()`; karo yazımı geçici dosya + ad değiştirme |
| Cache boyutu ve temizleme | ✓ | 30 MB, en eski silinir; harita/ölçek değişince sıfırlanır |
| Dosya tanıtıcıları kapatılmalı | ✓ | try-with-resources; StrictMode ile denetlenebilir |

## 7. Veritabanı
— SQLite kullanılmıyor (veriler özel ikili dosyalar, bellek eşlemeli).

## 8. Ağ ve çevrimdışı
| Madde | Durum | Not |
|---|---|---|
| Temel işlevler ağsız | ✓ | Harita, rota, adres, ses, klima, müzik |
| Açılış ağ beklemiyor | ✓ | |
| Diğerleri (timeout, retry, JSON) | — | Ağ isteği yok |

## 9. Enerji
| Madde | Durum | Not |
|---|---|---|
| GPS sıklığı | ✓ | Tek GPS dinleyicisi (1 sn), GPS sayfası yalnız açıkken |
| Periyodik işler seyrek | ✓ | Ölçüm 10 sn (düşük öncelik); sürekli dinleme ve görünmez hız rozetinin 0,5 sn zamanlayıcısı kaldırıldı (v134) |
| Görünmezken animasyon durmalı | ✓ | Bkz. 5 |
| Kontak/güç olayları | ✗ | Uyku/kontak kapanınca kaynak azaltma yok |

## 10. Uyumluluk
| Madde | Durum | Not |
|---|---|---|
| minSdk/targetSdk | ✓ | 21 / 29 |
| ABI | ✓ | Ünite armeabi-v7a, telefon arm64 de |
| İzinler minimum | ✓ | Konum, mikrofon, depolama, Bluetooth (CarPlay için açma), üstte gösterim |
| Lifecycle | ✓ | Alıcılar ve dinleyiciler ekranla açılıp kapanır |
| Üretici farkları | ⏱ | NWD/Hizpo CAN ve BT modülü ünitede doğrulanıyor |
| Play Services/WebView zorunlu değil | ✓ | |

## 11. Kod kalitesi
| Madde | Durum | Not |
|---|---|---|
| Modüler, test edilebilir | ◐ | MainActivity bölündü; görünmez eski klima paneli silindi, klima mantığı ClimateCtl (v134); MapView büyük |
| Reflection/DI yok | ✓ | |
| Exception akış kontrolü değil | ✓ | |
| Production logları sınırlı | ◐ | ~106 log satırı (çoğu olay başına bir kez) |
| Regresyon testleri | ✓ | 166 masaüstü testi, GitHub Actions her push'ta |
| Microbenchmark | ✗ | Yok |

## 12. Arka plan işleri
| Madde | Durum | Not |
|---|---|---|
| WorkManager/foreground service | — | Kullanılmıyor |
| Thread sayısı sınırlı | ✓ | Bkz. 1 |
| Ekran kapanınca işler iptal | ✓ | GPS sayfası, müzik sayfası, karo istekleri |

## 13. Boyut
| Madde | Durum | Not |
|---|---|---|
| Kullanılmayan kaynaklar | ✓ | Temizlik v115/v117 |
| R8 küçültme | ✗ | Eski dx kullanılıyor; R8 riskli (Vosk/JNA yansıma) |
| APK boyutu | ✓ | 3,4 MB (8,3 MB'lık libvosk.so sıkıştırılmış) |

## 14. Kararlılık
| Madde | Durum | Not |
|---|---|---|
| Crash izleme | ✓ | v128: yakalanmayan hatalar `cokmeler.txt`'ye; Performans sayfasında sayı ve son hata |
| ANR izleme | ✗ | Uygulama içinden yok (`adb shell dumpsys activity anr`) |
| Soak test | ⏱ | 1 saatlik bellek değişimi |
| Eksik dosya senaryoları | ✓ | Harita/rota/adres yoksa açık mesaj |

## 15. Güvenlik
| Madde | Durum | Not |
|---|---|---|
| Hassas veri loglanmıyor | ◐ | Ev/iş koordinatları repoda değil; loglarda konum yok |
| Test arayüzleri | ◐ | "RX CAN" deneme ekranı uygulama listesinde görünür |

## 16. Araçlar
Uygulama içinde: kare ölçümü (JankStats yerine FrameMetrics), StrictMode, bellek/CPU örnekleri, açılış süreleri.
adb ile: `dumpsys meminfo`, `dumpsys gfxinfo`, `top`. Android Studio Profiler / Perfetto / Macrobenchmark / LeakCanary / Baseline Profiles kullanılmıyor.

## 17–18. Kabul kriterleri ve sıra
Ölçüm altyapısı kuruldu (madde 18'in ilk adımı). Sonraki adım: ünitede 1 saat sürüş sonrası `perf_rapor.txt` ile en büyük darboğazı seçmek.
