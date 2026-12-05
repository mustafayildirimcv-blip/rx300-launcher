package tr.rx300.launcher;

import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;

/** Ana ekranın sağ yarısı: üstte Bluetooth müzik, altta 6 büyük kısayol (ev, iş, park, benzin, telefon, uygulamalar). */
final class HomeTiles {
    private final MainActivity a;
    private BigTile[] tiles;
    private long etaAt;
    private android.location.Location etaLoc;

    HomeTiles(MainActivity a) {
        this.a = a;
    }

    View build() {
        LinearLayout right = new LinearLayout(a);
        right.setOrientation(LinearLayout.VERTICAL);
        a.music = new MusicCard(a);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(-1, 0, 0.95f);
        mlp.bottomMargin = a.dp(12);
        right.addView(a.music, mlp);
        LinearLayout grid = new LinearLayout(a);
        grid.setOrientation(LinearLayout.VERTICAL);
        String[] tn = {"Eve git", "İşe git", "Park", "Benzin", "Telefon", "Uygulamalar"};
        int[] tc = {0xFF3B82F6, 0xFF8B5CF6, 0xFF10B981, 0xFFF59E0B, 0xFFEC4899, 0xFF64748B};
        tiles = new BigTile[6];
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(a);
            for (int k = 0; k < 3; k++) {
                final int idx = r * 3 + k;
                BigTile t = new BigTile(a, idx, tn[idx], tc[idx]);
                t.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        open(idx);
                    }
                });
                if (idx < 2) t.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        a.places.saveFromClipboard(idx == 0 ? "ev" : "is");
                        return true;
                    }
                });
                tiles[idx] = t;
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -1, 1f);
                if (k > 0) tp.leftMargin = a.dp(12);
                row.addView(t, tp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(-1, 0, 1f);
            if (r > 0) rlp.topMargin = a.dp(12);
            grid.addView(row, rlp);
        }
        tiles[BigTile.PARK].setSub("en yakın 3");
        tiles[BigTile.PHONE].setSub("ZLink");
        right.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1.05f));
        return right;
    }

    /** Kısayola basıldı. */
    void open(int i) {
        switch (i) {
            case BigTile.HOME: a.nav.goTo("ev"); break;
            case BigTile.WORK: a.nav.goTo("is"); break;
            case BigTile.PARK: a.startActivity(new Intent(a, ParkActivity.class)); break;
            case BigTile.FUEL: a.startActivity(new Intent(a, FuelActivity.class)); break;
            case BigTile.PHONE: a.voice.startCarPlay(); return;
            default: a.startActivity(new Intent(a, AppsActivity.class));
        }
        a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
    }

    /** Ekrana dönünce süreler yenilensin (sayfalar arasında gezerken her seferinde iki rota hesaplanmasın: en az 60 sn arayla). */
    void refreshNow(android.location.Location l) {
        if (System.currentTimeMillis() - etaAt > 60000) etaAt = 0;
        refresh(l);
    }

    /** "Eve 25 dk", "İşe 18 dk", en yakın benzinlik: konum 300 m değişince ya da 3 dakikada bir. */
    void refresh(android.location.Location l) {
        if (tiles == null || l == null) return;
        long now = System.currentTimeMillis();
        if (etaLoc != null && now - etaAt < 180000 && l.distanceTo(etaLoc) < 300) return;
        etaAt = now;
        etaLoc = l;
        nearestFuel(l);
        for (final int k : new int[]{BigTile.HOME, BigTile.WORK}) {
            String[] p = a.places.get(k == BigTile.HOME ? "ev" : "is").split(",");
            a.navCtl.eta(l, Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim()), new NavController.EtaCb() {
                @Override
                public void done(double sec, double meters) {
                    if (sec < 0) tiles[k].setSub("");
                    else if (meters < 300) tiles[k].setSub("buradasın");
                    else tiles[k].setSub(Math.max(1, Math.round(sec / 60)) + " dk · " + ParkActivity.km(meters / 1000));
                }
            });
        }
    }

    /** En yakın benzinlik: veri ilk seferde arka planda okunur. */
    private void nearestFuel(final android.location.Location l) {
        new Thread("benzin") {
            @Override
            public void run() {
                long t0 = Perf.now();
                boolean first = FuelData.all().length == 0;
                FuelActivity.ensureData(a);
                if (first) Perf.mark("benzin verisi", t0);
                final java.util.List<Object[]> f = FuelData.nearest(l.getLatitude(), l.getLongitude(), 1);
                if (f.isEmpty()) return;
                final String sub = ParkActivity.km(ParkData.dist(l.getLatitude(), l.getLongitude(), (Double) f.get(0)[4], (Double) f.get(0)[5]));
                a.handler.post(new Runnable() {
                    @Override
                    public void run() {
                        tiles[BigTile.FUEL].setSub(sub);
                    }
                });
            }
        }.start();
    }
}
