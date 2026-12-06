# Versiyon 2 · kokpit tasarımı

Ana (master/final) uygulama reponun kökündeki `src/` klasörü: **v141**, tasarım 1. Ona dokunulmaz.
Versiyon 2'nin bütün kodu bu klasörde, ayrı tutulur.

| | Ana (master/final) | Versiyon 2 |
|---|---|---|
| Kod | `src/` | `versiyon2/src/` |
| Sürüm | v141 | v150 → (v151 son) |
| Görseller | `docs/tema-final/` | `versiyon2/gorseller/` |
| APK | — | `versiyon2/apk/` |

## Derleme ve test
```
SRC=versiyon2/src tools/test.sh
SRC=versiyon2/src tools/build.sh 152
```
Ana uygulama için `SRC` verilmez (varsayılan `src`).

Paket adı aynı (`tr.rx300.launcher`): ünitede ya ana ya versiyon 2 kurulu olur, kurulan öbürünün yerine geçer.
Harita ve veri dosyaları ortak (`/sdcard/Android/data/tr.rx300.launcher/files/`).

Tasarım kuralları ve aşamalar: `TASARIM.md`.
