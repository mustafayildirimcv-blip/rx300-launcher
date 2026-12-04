# Masaüstü testleri (Android gerekmez)
VoiceCmd, NavTurn (Android'e bağlı kısımlar çıkarılmış kopya) ve AddressIndex için.
```
mkdir -p /tmp/t && cp src/tr/rx300/launcher/{VoiceCmd,AddressIndex}.java test/*.java /tmp/t/
# NavTurn: android importları ve init() çıkarılmış kopyası gerekir : test/NavTurnMasaustu.java.txt dosyasını NavTurn.java adıyla kopyala
javac -encoding UTF-8 -d /tmp/t/out /tmp/t/*.java && java -cp /tmp/t/out tr.rx300.launcher.MantikTesti
```
Adres testi `adres_oberbayern_v2.bin` dosyasını ister.
