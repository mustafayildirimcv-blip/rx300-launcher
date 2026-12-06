package tr.rx300.launcher;

import static tr.rx300.launcher.SpeechQueue.Stage;

final class AudioFlowTest {
    public static void main(String[] args) {
        run();
        System.out.println("Ses testleri: " + Check.pass + " geçti, " + Check.fail + " hata");
        if (Check.fail != 0) System.exit(1);
    }

    private static void run() {
        Check.section("Ses sırası");
        SpeechQueue queue = new SpeechQueue();
        SpeechQueue.Job nav = queue.submit("Sağa dön", true, 0);
        Check.eq("Navigasyon tekrarı eklenmez", queue.submit("Sağa dön", true, 1), null);
        queue.setListening(true);
        SpeechQueue.Job answer = queue.submit("Tamam", false, 10);
        Check.eq("Mikrofon açıkken oynatma yok", queue.take(), null);
        queue.setListening(false);
        Check.eq("Komut cevabı öncelikli", queue.take().id, answer.id);
        Check.eq("Aynı anda ikinci oynatma yok", queue.take(), null);
        Check.ok("Hazırlık atlanamaz", !queue.advance(answer.id, Stage.ENGINE, Stage.PLAYING));
        Check.ok("TTS başladı", queue.advance(answer.id, Stage.ENGINE, Stage.SYNTHESIS));
        Check.ok("Eski TTS sonucu yoksayılır", !queue.advance(nav.id, Stage.SYNTHESIS, Stage.PREPARING));
        Check.ok("TTS tamamlandı", queue.advance(answer.id, Stage.SYNTHESIS, Stage.PREPARING));
        Check.ok("Çift callback yoksayılır", !queue.advance(answer.id, Stage.SYNTHESIS, Stage.PREPARING));
        Check.ok("Oynatma başladı", queue.advance(answer.id, Stage.PREPARING, Stage.PLAYING));
        Check.ok("İş bitti", queue.finish(answer.id));
        Check.eq("Rota korunur", queue.take().id, nav.id);
        Check.ok("Önceki oynatıcının geç hatası rotayı kesmez", !queue.finish(answer.id));
        Check.ok("Beklemiş anons atlanır", SpeechQueue.expired(nav, 15000));
        Check.ok("Yeni anons geçerli", !SpeechQueue.expired(nav, 14999));
        Check.ok("Rota sonlandırıldı", queue.finish(nav.id));
        Check.ok("Sıra boş", !queue.busy());
        for (int i = 0; i < 8; ++i) queue.submit("yön " + i, true, 500);
        Check.eq("Bekleme kuyruğu sınırlı", queue.submit("taşma", true, 500), null);

        Check.section("NWD Bluetooth kaynak geçişi");
        BtRouteAttempt route = new BtRouteAttempt();
        Check.ok("BT kaynak kodu işaretli veya işaretsiz", BtRouteAttempt.isBluetooth(-125) && BtRouteAttempt.isBluetooth(131));
        Check.ok("Zaten BT ise istek yok", !route.request(131, 0));
        Check.ok("İlk oynatma kaynağı ister", route.request(14, 0));
        Check.ok("Çift oynatma olayı tek istek", !route.request(14, 500));
        Check.ok("Kaynak gözlem süresinden önce pencere açılmaz", !route.fallback(14, 1000, true, false));
        Check.ok("BT doğrulanırsa pencere açılmaz", !route.fallback(-125, 1500, true, false));
        Check.ok("Doğrulama beklemesi bitti", !route.pending());
        Check.ok("Telefon yeniden oynatınca istek olabilir", route.request(14, 2000));
        Check.ok("Arka planda pencere açılmaz", !route.fallback(14, 3500, false, false));
        Check.ok("Anons sırasında kaynak penceresi açılmaz", !route.fallback(14, 4000, true, true));
        Check.ok("Geçiş doğrulanmadı, üretici ekranı bir kez açılır", route.fallback(14, 4500, true, false));
        route.request(14, 5000);
        Check.ok("Aynı bağlantıda pencere tekrarlanmaz", !route.fallback(14, 6500, true, false));
        route.disconnect();
        route.request(14, 7000);
        route.pause();
        Check.ok("Duraklatma bekleyen açılışı iptal eder", !route.fallback(14, 8500, true, false));
        route.request(14, 9000);
        Check.ok("Eski istek sonradan ekranı açmaz", !route.fallback(14, 21000, true, false));
        route.request(14, 22000);
        Check.ok("Yeni bağlantının kendi deneme hakkı var", route.fallback(14, 23500, true, false));
    }
}
