package tr.rx300.launcher;

final class TunnelTest {
    static void run() {
        // 1) klima iç hava bitini hiç bildirmiyor (hatanın sebebi): yine de çıkışta geri basılmalı
        TunnelMode t = new TunnelMode();
        Check.ok("tünel: girişte iç hava", t.step(10_000, true, true, false));
        boolean any = false;
        for (long s = 11_000; s <= 60_000; s += 1000) any |= t.step(s, s < 20_000, true, false);
        Check.ok("tünel: bildirim yokken çıkıştan 30 sn sonra dış hava", any);
        Check.ok("tünel: dönüşten sonra bekleme", !t.auto);

        // 2) klima doğru bildiriyor: girişte basılır, açık görülür, çıkışta açıkken bir kez basılır
        t = new TunnelMode();
        Check.ok("tünel(bildirimli): giriş", t.step(0, true, true, false));
        int presses = 0;
        for (long s = 1000; s <= 60_000; s += 1000) if (t.step(s, s < 10_000, true, s > 1500)) presses++;
        Check.eq("tünel(bildirimli): çıkışta tek basış", presses, 1);

        // 3) sürücü tünelde elle dış havaya aldı: dönüş iptal (yeniden basılmaz)
        t = new TunnelMode();
        t.step(0, true, true, false);
        t.step(2000, true, true, true);           // klima açık dedi
        boolean pressed = false;
        for (long s = 6000; s <= 60_000; s += 1000) pressed |= t.step(s, s < 10_000, true, false);
        Check.ok("tünel: elle kapatılınca dönüş yok", !pressed && t.last.contains("elle"));
        Check.ok("tünel: sonraki tünelde yine çalışır", t.step(70_000, true, true, false));

        // 4) zaten iç havadaysa dokunulmaz
        t = new TunnelMode();
        Check.ok("tünel: iç hava zaten açıksa basılmaz", !t.step(0, true, true, true));
    }
}
