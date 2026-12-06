package tr.rx300.launcher;

/**
 * Tünel modu kararı (Android'siz, test edilebilir): tünele girince iç havaya geç, tünelden çıktıktan
 * 30 sn sonra dış havaya dön; yalnız iç havayı biz açtıysak.
 *
 * v140 düzeltmesi: klima iç hava durumunu bildirmiyorsa (ya da geç bildiriyorsa) eski kod 4 sn sonra
 * "sürücü elle kapattı" sanıp dönüşü iptal ediyordu, iç hava açık kalıyordu. Artık elle kapatma yalnız
 * klima önce "açık" deyip sonra "kapalı" derse kabul edilir; dönüşte bildirim hiç gelmediyse iç havanın
 * bizim açtığımız gibi açık olduğu varsayılır.
 */
final class TunnelMode {
    static final long BACK_MS = 30000, SETTLE_MS = 4000;

    boolean auto;          // iç havayı biz açtık
    boolean sawOn;         // klima "iç hava açık" bildirdi
    boolean manualOff;     // sürücü bu tünelde elle dış havaya aldı: tünel bitene kadar dokunma
    long lastIn, sentAt = Long.MIN_VALUE / 2;
    String last = "";      // son karar (kayıt için)

    /** @return true: iç hava tuşuna (RECIRC) bir kez basılmalı */
    boolean step(long now, boolean inTunnel, boolean power, boolean recirc) {
        if (!power) {
            auto = false;
            return false;
        }
        if (auto) {
            if (recirc) sawOn = true;
            else if (sawOn && now - sentAt > SETTLE_MS) {
                auto = false;
                manualOff = true;
                last = "elle kapatıldı, dönüş iptal";
                return false;
            }
        }
        if (inTunnel) {
            lastIn = now;
            if (!auto && !manualOff && !recirc && now - sentAt > SETTLE_MS) {
                auto = true;
                sawOn = false;
                sentAt = now;
                last = "iç hava açıldı";
                return true;
            }
            return false;
        }
        manualOff = false;
        if (auto && now - lastIn > BACK_MS) {
            boolean on = sawOn ? recirc : true;
            auto = false;
            sentAt = now;
            last = "dış havaya dönüldü (klima bildirimi " + (sawOn ? "var" : "yok") + ")";
            return on;
        }
        return false;
    }
}
