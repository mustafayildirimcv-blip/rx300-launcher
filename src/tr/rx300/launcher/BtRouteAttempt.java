package tr.rx300.launcher;

/** Kaynak isteği doğrulanmazsa bağlantı başına bir kez üretici ekranına izin verir. */
final class BtRouteAttempt {
    private static final long VERIFY_MS = 1400;
    private static final long EXPIRE_MS = 12000;
    private boolean pending, vendorTried;
    private long askedAt;

    static boolean isBluetooth(int source) {
        return source == -125 || source == 131;
    }

    boolean request(int source, long now) {
        if (isBluetooth(source) || pending) return false;
        askedAt = now;
        pending = true;
        return true;
    }

    boolean fallback(int source, long now, boolean foreground, boolean speaking) {
        if (!pending) return false;
        if (isBluetooth(source) || now - askedAt >= EXPIRE_MS || vendorTried) {
            pending = false;
            return false;
        }
        if (now - askedAt < VERIFY_MS || !foreground || speaking) return false;
        vendorTried = true;
        pending = false;
        return true;
    }

    boolean pending() {
        return pending;
    }

    void pause() {
        pending = false;
    }

    void disconnect() {
        pause();
        vendorTried = false;
    }
}
