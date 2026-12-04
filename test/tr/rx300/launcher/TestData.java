package tr.rx300.launcher;

import java.io.File;

/** Büyük veri dosyaları repoda yok: RX_DATA klasöründen (varsayılan ~/rx-data) okunur, yoksa testler atlanır. */
final class TestData {
    static File file(String name) {
        String d = System.getenv("RX_DATA");
        File f = new File(d != null ? d : System.getProperty("user.home") + "/rx-data", name);
        return f.canRead() ? f : null;
    }
}
