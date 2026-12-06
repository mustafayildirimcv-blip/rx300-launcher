package tr.rx300.launcher;

public final class TunnelProgressTest {
    public static void main(String[] args) {
        Check.section("Tünelde tahmini ilerleme");
        Check.ok("GPS güncelken tahmin yok", Double.isNaN(TunnelProgress.estimate(100, 500, 15, 9999)));
        Check.near("Son hızla tahmin", TunnelProgress.estimate(100, 500, 15, 10000), 250, 0.1);
        Check.ok("Bilinmeyen çıkış", Double.isNaN(TunnelProgress.estimate(100, Double.NaN, 15, 11000)));
        Check.ok("Çıkışı geçmiş gibi gösterme", Double.isNaN(TunnelProgress.estimate(100, 250, 15, 10000)));
        Check.ok("Tahmin süresi doldu", Double.isNaN(TunnelProgress.estimate(100, 500, 15, 20001)));
        Check.ok("Hız bilgisi yoksa tahmin yok", Double.isNaN(TunnelProgress.estimate(100, 500, 0, 10000)));
        if (Check.fail != 0) throw new AssertionError(Check.fail + " test başarısız");
        System.out.println(Check.pass + " test geçti");
    }
}
