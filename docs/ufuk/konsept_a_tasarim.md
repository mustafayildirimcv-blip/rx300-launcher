# Ufuk — Konsept A ("Architectural Night 2.5D") Tasarım & Uygulama Şartnamesi

Bu belge, güncel **Ufuk** tasarımının (`00e962a`, v191) perspektif haritasını **Konsept A (Architectural Night 2.5D)** seviyesine yükseltmek için hazırlanmış eksiksiz tasarım ve geliştirme kılavuzudur. Başka bir model veya geliştirici bu belgeyi okuyarak doğrudan koda geçebilir.

![Konsept A Hedef Görünüm](konsept_a_hedef.jpg)

---

## 1. Tasarım İlkeleri & Donanım Kısıtları
- **Hedef Donanım:** 1280×720 Android 10 araç ünitesi (`Canvas` 2D, OpenGL yok, 30–60 FPS bütçesi).
- **Sıfır Draw-Loop Allocation:** `onDraw()` içinde yeni `Paint`, `Path`, `LinearGradient`, `RadialGradient` veya `RectF` oluşturulmayacak; tüm shader'lar yalnızca boyut/palet değiştiğinde önbelleklenecek.
- **Mevcut Düzeni Koru:** Üst %35 gökyüzü HUD'u (`UfukHome.java`), ufuk çizgisi (`HorizonBend.java`) ve alt klima satırı düzeni aynen korunur; iyileştirmeler harita derinliği, rota/araç okunabilirliği ve alt geçiş temizliğine odaklanır.
- **Geriye Dönük Uyumluluk:** `AllTests` (`test/tr/rx300/launcher/AllTests.java`) ve mevcut `harita.bin` (v2) kırılmayacak.

---

## 2. Faz 1 — Sıfır Veri Değişikliğiyle Hemen Uygulanabilir Yükseltmeler (Kod Only)

### 2.1 Zenginleştirilmiş Gece & Gündüz Harita Paleti (`Ufuk.java`)
`harita.bin` zaten `0: su`, `1: park/çim`, `2: orman`, `3: yerleşim`, `4: nehir`, `5: demiryolu` poligonlarını içeriyor (`tools/mapgen.py:12`). Şu an `Ufuk.mapStyle(Pal p)` (`Ufuk.java:150-169`) gece modunda bu alanları zemine çok yakın tuttuğu için harita "siyah üstüne wireframe" gibi görünüyor.

**Yapılacak (`Ufuk.java:150-169`):**
- **Gece (`p.dark == true`):**
  - `s.land = 0xFF04070D` (derin gece obsidyen)
  - `s.urban = 0xFF0B111C` (belirgin ama sakin yerleşim/blok tabanı — eski `0.04f` yerine net derinlik)
  - `s.green = 0xFF091F18`, `s.forest = 0xFF071913` (koyu çam/zümrüt parklar)
  - `s.water = 0xFF0C2A48` (gece laciverti Isar nehri & göller)
  - `s.casing = 0xFF020408` (yol kenar ayrımı için koyu kılıf)
  - Yol hiyerarşisi kontrastı: `minor` daha sakin (`0.22f`), `primary/trunk/motorway` daha net (`0.78f` / `0.90f` / `1.0f`) → görsel gürültü azalır, ana arterler öne çıkar.
- **Gündüz (`p.dark == false`):**
  - `s.urban` hafif sıcak gölge (`0.08f`), `s.water` ve `s.green` daha rafine mat kontrast (`0.55f` / `0.45f`).

### 2.2 Alt Kenar Sis Geçişi Güçlendirme (`UfukHome.java`)
Mevcut `fadeShader` (`UfukHome.java:363`) `150 * u` yüksekliğinde ve `0xEB` son alfa değerinde. Sol alttaki `KAPAT` / `21,5°` ve sağ alttaki `22,5°` yazıları yol çizgileriyle hâlâ çakışabiliyor.

**Yapılacak (`UfukHome.java:363`):**
- 3 duraklı yumuşak degrade (`new int[]{alpha(g, 0), alpha(g, 0xCC), alpha(g, 0xFA)}`, `new float[]{0f, 0.55f, 1f}`), yükseklik `175 * u`.
- Kutu/çerçeve eklemeden alt klima satırının arkasındaki yol çizgilerini pürüzsüzce eritir.

### 2.3 3D Işıklı Araç İmleci + Far Huzmesi (`MapView.java` — `ufukOverlay`)
Mevcut düz beyaz üçgen yerine (`MapView.java:544+` `ufukOverlay` içinde, perspektif sonrası ekranda çizildiği için pürüzsüz ve keskin olur):

**Çizim Katmanları (alttan üste):**
1. **Far Huzmesi (Headlight Cone):** İmlecin önünden ileri doğru (`~110 dp` uzunluk, `±26°` açı) uzanan, `RadialGradient` (`0x38FFE8C2 → 0x148FE9FF → 0x00000000`) ile çizilmiş yumuşak ışık konisi (yalnızca gece modunda veya düşük opaklıkla gündüzde).
2. **Zemin Gölgesi + Hafif Nabız Halkası:** İmleç altında yumuşak koyu gölge + ince `1.2dp` yarı saydam cyan/altın konum halkası.
3. **3D Metalik-Cam Ok (Puck):** İki parçalı (sol açık gümüş `#F8FAFC`, sağ hafif gölgeli buz-gümüş `#CBD5E1`) keskin 3D katlanmış ok + ince beyaz üst kenar parlaması.

### 2.4 Rota Şeridi: Akan Yön Okları + Kavşak Dönüş Halkası (`MapView.java` — `ufukOverlay`)
Mevcut kehribar rota çizgisi (`ufukOverlay`) üzerine:
1. **3 Katmanlı Parlayan Şerit:**
   - Dış atmosferik parlama (`alpha 0x35`, `stroke = 24dp`)
   - Ana kehribar gövde (`pal.route`, `stroke = 10dp`)
   - İç parlak çekirdek (`pal.routeHi`, `stroke = 4dp`)
2. **Rota İçi Yön Okları (`Chevrons`):** Rota polyline boyunca her `~55 dp` aralıkta rota yönüne hizalanmış ince yarı saydam `>` okları (sadece ekran içindeki segmentlerde).
3. **Yaklaşan Dönüş İşaretçisi (Turn Beacon):** `ns.nextMan()` koordinatı `ufukM` matrisiyle ekrana yansıtılır; dönüş kavşağı ekran içindeyse ve mesafe `< 600 m` ise o noktada 2 halkalı parlayan kehribar/altın işaretçi (`RadialGradient` + ince `2dp` halka) çizilir.

---

## 3. Faz 2 — Dik & Keskin Sokak Etiketleri (`MapRender.java` + `MapView.java`)

**Sorun:** Sokak adları şu an 2D karo içine çizilip sonra `persp` matrisiyle yatırıldığı için bulanıklaşıyor ve perspektifte yamuluyor.

**Çözüm Mimarisi:**
1. `MapRender.Style` içine `boolean drawLabels = true;` bayrağı eklenir (`Ufuk` perspektif modunda `false` yapılır, böylece karolar tertemiz çizilir).
2. `MapView.ufukOverlay()` içinde yalnızca:
   - Aktif rotanın üzerindeki mevcut ve bir sonraki cadde adı (`ns.nextMan().road`),
   - Ve yakın plandaki en fazla `3–4` ana cadde / POI (`Drive.road`, park/benzin)
   `ufukM.mapPoints(...)` ile ekran koordinatına çevrilir ve **dik, yatay, 1.5dp koyu halo + keskin `13–14sp` font** ile çizilir.
3. Çakışma önleme: Basit bir `RectF` listesiyle üst üste binen etiketler atlanır (sıfır karmaşıklık).

---

## 4. Faz 3 (Opsiyonel) — Gerçek 2.5D Bina Blokları (`tools/mapgen.py` + `MapRender.java`)

Eğer yerleşim alanlarının (`s.urban`) ötesinde gerçek bina siluetleri istenirse:
- `tools/mapgen.py` içine OSM `building=*` (min alan eşiğiyle, yalnızca `DETAIL_Z` yakın zoom seviyesinde) yeni sınıf `6: bina` olarak eklenir ve yeni `harita.bin` üretilir.
- `MapRender` yakın plandaki bina poligonlarını koyu grafit dolgu (`0xFF101724`) + `2px` yukarı kaydırılmış ince üst kenar parlaması (`0x3378A8CC`) ile çizer (sahte 2.5D ekstrüzyon — OpenGL gerektirmez, karo önbelleğinde 1 kez çizilir).

---

## 5. Uygulama Sırası & Doğrulama Kontrol Listesi
Diğer model veya geliştirici şu sırayla ilerlemelidir:

1. [x] **Adım 1 (`Ufuk.java`):** `mapStyle(Pal)` gece/gündüz alan renkleri ve yol kontrast hiyerarşisini güncelle.
2. [x] **Adım 2 (`UfukHome.java`):** `fadeShader` alt sis geçişini 3 duraklı ve `180 * u` yap.
3. [x] **Adım 3 (`MapView.java`):** `ufukOverlay` içinde 3D metalik ok + taban halkası + dönüş kavşağı işaretçisi (turn beacon) ekle.
4. [x] **Adım 4 (`MapRender.java` + `MapView.java`):** Perspektif modunda karo içi yamuk yazıları kapatıp ekranda dik & kapsüllü yaklaşan cadde etiketini çiz.
5. [x] **Adım 5 (v213, `MapView.java` + `UfukLabels.java`):** eksik kalanlar tamamlandı:
   - Dik cadde etiketleri: yakın plandaki en fazla 4 ana cadde (sınıf 10–14) arka planda seçilir (`UfukLabels`, en fazla 3×3 veri karosu), çizimde yalnız izdüşüm + çakışma kontrolü; imleç, alttaki sokak adı ve dönüş etiketiyle çakışmaz, ufka doğru solar. Mevcut sokak ve sıradaki dönüş caddesi tekrar yazılmaz.
   - Rota: 24/10/4 dp üç katman + rota boyunca her ~55 dp ince yön okları (ufka doğru küçülür).
   - Far huzmesi: ileri ~110 dp, ±26°, belgedeki sıcak→soğuk degrade (yalnız gece).
   - İmleç: yumuşak taban gölgesi, nefes alan konum halkası (ek kare çizdirmez), sırt çizgisinde üst kenar parlaması.
   - Dönüş işaretçisi 600 m'de başlar.
   - `UfukArt.bottomFade` gece/gündüz değişince yenilenir.
6. [ ] **Faz 3 (opsiyonel, yapılmadı):** bina blokları `harita.bin`'in OSM `building=*` ile yeniden üretilmesini gerektirir (Oberbayern çıkarımı, dosya büyür). Ayrı karar.
7. [ ] **Doğrulama:** `AllTests` çalıştır (`0 hata`), `Demo` moduyla (`docs/ufuk/`) hem gece hem gündüz ekran görüntüsü alıp kontrol et, ünitede FPS ve okunabilirliği doğrula.
