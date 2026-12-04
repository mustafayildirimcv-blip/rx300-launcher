package tr.rx300.launcher;

final class NavTurnTest {
    static long now = 1000;
    static double odo = 0;

    static void c(String text, String kind, boolean left) {
        NavTurn.classify(text.toLowerCase(new java.util.Locale("tr", "TR")));
        Check.eq("\"" + text + "\"", NavTurn.kind + (NavTurn.kind == NavTurn.Kind.STRAIGHT || NavTurn.kind == NavTurn.Kind.DEST || NavTurn.kind == NavTurn.Kind.ROUNDABOUT ? "" : (NavTurn.left ? " sol" : " sağ")),
                kind + (kind.equals("STRAIGHT") || kind.equals("DEST") || kind.equals("ROUNDABOUT") ? "" : (left ? " sol" : " sağ")));
    }

    static void run() {
        NavTurn.clock = new NavTurn.Clock() {
            public long ms() {
                return now;
            }
        };
        NavTurn.odometer = new NavTurn.Odometer() {
            public double meters() {
                return odo;
            }
        };
        Check.section("Navit dönüş türü (EN / DE / TR)");
        c("Turn left in 300 m", "TURN", true);
        c("Turn right", "TURN", false);
        c("Turn slight left", "SLIGHT", true);
        c("Turn sharp right", "SHARP", false);
        c("Keep right", "KEEP", false);
        c("Keep left", "KEEP", true);
        c("Take the exit", "EXIT", false);
        c("Make a U-turn", "UTURN", true);
        c("Enter the roundabout", "ROUNDABOUT", false);
        c("You have reached your destination", "DEST", false);
        c("Follow the road for the next 5 km", "STRAIGHT", false);
        c("In 300 m links abbiegen", "TURN", true);
        c("Rechts halten", "KEEP", false);
        c("Kreisverkehr", "ROUNDABOUT", false);
        c("Sola dönün", "TURN", true);
        c("Hafif sağa", "SLIGHT", false);
        c("Turn left in 300 m, then turn right", "TURN", true);   // birleşik: ilk manevra
        Check.section("Mesafe okuma");
        Check.near("1.4 km", NavTurn.meters("1.4 km"), 1400, 0.01);
        Check.near("1,2 km", NavTurn.meters("1,2 km"), 1200, 0.01);
        Check.near("300m", NavTurn.meters("300m"), 300, 0.01);
        Check.near("in 50 m", NavTurn.meters("in 50 m"), 50, 0.01);
        Check.ok("boş → NaN", Double.isNaN(NavTurn.meters("")));
        Check.section("Yayın, geri sayım, kapanma");
        now = 1000;
        odo = 0;
        NavTurn.parse("RXNAV|Turn left|1.4 km|Leopoldstraße");
        Check.eq("ok", NavTurn.kind + " " + NavTurn.left, "TURN true");
        Check.eq("sokak", NavTurn.street, "Leopoldstraße");
        Check.ok("hemen aktif", NavTurn.active());
        Check.eq("ilk mesafe", NavTurn.distText(), "1.4 km");
        now += 60000;
        odo = 400;
        Check.ok("Navit sustu ama yol bitmedi → açık", NavTurn.active());
        Check.eq("geri sayım 1400-400", NavTurn.distText(), "1.0 km");
        odo = 1330;
        Check.eq("70 m kaldı", NavTurn.distText(), "70 m");
        odo = 1500;
        Check.ok("dönüşten 100 m sonra kapanır", !NavTurn.active());
        NavTurn.parse("RXNAV|Turn right|200 m|");
        odo = 1500;
        now += 16 * 60000;
        Check.ok("15 dk'dan eski bilgi kapanır", !NavTurn.active());
        NavTurn.parse("RXNAV|||");
        Check.ok("boş bilgi aktif sayılmaz", !NavTurn.active());
    }
}
