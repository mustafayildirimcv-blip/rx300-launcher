# Denetim testi: "Android Performans Optimizasyonu Denetim Listesi" (v128)

Yöntem: kaynak kodun otomatik taraması, APK'nın açılıp incelenmesi (DEX, native kütüphaneler, kaynaklar),
rota ve adres aramasının gerçek veriyle hız ölçümü (masaüstü JVM). Ünite ölçümleri Performans sayfasından gelecek.
İşaretler: ✓ geçti · ◐ kısmen · ✗ kaldı · — uygulanamaz · ⏱ ünitede ölçülecek

## 1. Hedef metrikler
| Metrik | Hedef | Durum | Kaynak |
|---|---|---|---|
| Soğuk açılış | < 1,5 sn | ⏱ | Performans → "soğuk açılış (süreç başlangıcı → ilk ekran)" |
| Ilık / sıcak açılış | < 800 / < 300 ms | ✗ ölçülmüyor | — |
| Kare süresi | < 16,6 ms | ⏱ | Performans → ekran başına ortalama ve takılma oranı |
| Donmuş kare | < %0,1 | ⏱ | Performans → "donan" (> 700 ms) |
| ANR | < %0,10 | ✗ ölçülmüyor | `adb shell dumpsys activity anr` |
| Çökme | < %0,20 | ◐ | Çökmeler kaydediliyor, oran hesaplanmıyor |

## 2. Açılış
| Madde | Durum | Test sonucu |
|---|---|---|
| Application.onCreate temizliği | ✓ | Application sınıfı yok, üçüncü parti SDK yok |
| Gizli ContentProvider | ✓ | Manifestte 0 provider |
| Baseline / Startup Profile | ◐ | Profil yok; yerine kurulumdan sonra elle tam AOT (`cmd package compile -m speed`) |
| TTID / TTFD (`reportFullyDrawn`) | ✗ | Çağrılmıyor; ilk ekran ve harita verisi süreleri ayrı ölçülüyor |
| SplashScreen API | — | Açılış ekranı yok |
| StrictMode | ✓ | v128: Performans sayfasından açılır, ihlaller satır numarasıyla sayılır |

## 3. UI ve çizim
| Madde | Durum | Test sonucu |
|---|---|---|
| Düz görünüm hiyerarşisi | ◐ | Ekranların çoğu tek özel çizim görünümü; ana ekran 3–4 seviye LinearLayout |
| ViewStub | — | Nadiren açılan panel yok (görünmeyen eski klima paneli hariç: kaldırılmalı) |
| RecyclerView | — | Kullanılmıyor (Uygulamalar: GridView, görünüm yeniden kullanır) |
| Overdraw | ◐ | Pencere arka planı + kök arka plan + haritanın/kartların kendi zemini: çoğu piksel 2–3 kez boyanıyor (tahmin; ünitede "GPU aşırı çizim" ile doğrulanmalı) |
| Compose maddeleri | — | Compose yok |

## 4. Bellek
| Madde | Durum | Test sonucu |
|---|---|---|
| Sızıntı tespiti | ◐ | LeakCanary yok; StrictMode Activity/kapatılmamış dosya/alıcı sızıntısı (isteğe bağlı) |
| Statik Context | ✓ | 3 statik referans: `ClimateActivity.current`, `SpeedActivity.current` onDestroy'da siliniyor; `NavController.ctxRef` Application Context |
| Bitmap boyutu ve biçimi | ✓ | Karolar, kapak RGB_565 ve hedef boyutta; tek ARGB_8888 gösterge kadranı (saydamlık gerekli, yalnız kadran boyutu) |
| WebP/AVIF | ◐ | 16 PNG simge (76 KB); 10 tanesi koddan hiç kullanılmıyor (eski sol şerit) |
| Çizim döngüsünde nesne üretimi | ◐ | Çizim metotlarında `new` sayısı: MusicCard 7, HomeClimateBar 6, MicArt 6, MapView 4 (yalnız eksik karoda), ClimateArt 4, MusicArt 4, GpsArt 4, BigTile 2, Gösterge 0. Saniyede çok kez çizilenler: MicArt (25 kare/sn, dinlerken), ClimateArt (30 kare/sn, klima sayfası) |
| onTrimMemory | ✓ | Karolar, adres dizini, (uyanma kapalıyken) ses modeli |

## 5. Eşzamanlılık
| Madde | Durum | Test sonucu |
|---|---|---|
| Doğru iş parçacığı | ✓ | Harita, rota, adres, klima (tek sıralı), kısa işler (2'lik havuz), ölçüm (düşük öncelik) ayrı |
| Yaşam döngüsüne bağlı işler | ✓ | GPS sayfası, müzik sayfası, karo istekleri, alıcılar ekranla açılıp kapanıyor |
| Kilit çekişmesi | ✓ | Ana iş parçacığı yalnız ölçüm sayaçlarını (mikrosaniyeler) kilitliyor; rota kilidi yalnız rota iş parçacığında |

## 6. Ağ ve veri
— Ağ isteği ve veritabanı yok. Veriler özel ikili dosyalar, büyükleri bellek eşlemeli (rota 30 MB, hız limitleri 17 MB heap dışında).

## 7. Enerji
| Madde | Durum | Test sonucu |
|---|---|---|
| WorkManager | — | Arka plan görevi yok |
| WakeLock / ekran açık bayrağı | ✓ | Kodda 0 kullanım |
| Konum | ✓ | Tek GPS dinleyicisi, 1 sn (navigasyon için gerekli); GPS sayfası yalnız açıkken |
| Doze | — | Araç ünitesi |

## 8. Boyut ve derleme
| Madde | Durum | Test sonucu |
|---|---|---|
| R8 tam mod | ✗ | Eski dx; R8 riskli (Vosk/JNA yansıma kullanıyor) |
| AAB | — | Mağaza dağıtımı yok |
| Native semboller | ◐ | libvosk.so (8,1 MB) sembolsüz ✓; libjnidispatch.so (119 KB) sembol tablosu içeriyor |
| 16 KB sayfa uyumu | — | Kütüphaneler 4 KB hizalı; yalnız Android 15+ 64 bit için gerekli, ünite Android 10 32 bit |
| APK analizi | ✓ | APK 3,4 MB · 1 DEX 574 KB · 393 sınıf · 3.711 metot (64K sınırının %6'sı) · native kütüphaneler APK'da sıkıştırılmış (kurulumda 8 MB diske açılıyor) |

## 9. Araçlar
| Araç | Durum |
|---|---|
| Android Studio Profiler / Perfetto | ✗ (Gradle/Studio yok) — yerine uygulama içi ölçüm |
| Macro/Microbenchmark | ◐ CI'da 166 test; hız ölçümü aşağıda elle |
| Firebase Performance | — (çevrimdışı, veri dışarı gönderilmiyor) |

## Hız ölçümü (masaüstü JVM, gerçek route.bin ve adres dosyası)
| Rota | Mesafe | Arama | Süre |
|---|---|---|---|
| Marienplatz → Olimpiyat Parkı | 7,2 km | 8.665 düğüm | 14 ms |
| Havalimanı → Pasing | 44,9 km | 35.568 düğüm | 19 ms |
| Pasing → Perlach | 19,8 km | 46.166 düğüm | 19 ms |
| Garching → Marienplatz | 17,9 km | 29.100 düğüm | 13 ms |
| Perlach → Havalimanı | 42,5 km | 48.403 düğüm | 18 ms |
| Olimpiyat Parkı → Garching | — | başlamadı | Test noktası parkın içinde, 250 m içinde araç yolu yok (beklenen davranış; uygulama "yola yakın değilsin" der) |

Adres araması: ortalama 2,7 ms. Ünite (Cortex-A53) masaüstünden kabaca 5–10 kat yavaş varsayılırsa rota 70–200 ms, adres 15–30 ms: hedeflerin içinde. Gerçek değer ünitede RXPERF "rota hesabı" satırında.
