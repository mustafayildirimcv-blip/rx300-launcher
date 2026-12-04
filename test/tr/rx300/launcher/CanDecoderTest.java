package tr.rx300.launcher;

import java.util.Map;

/** Arabadan alınmış gerçek klima paketleri (can_dump.txt, 26 Kasım). */
final class CanDecoderTest {
    static byte[] hx(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return b;
    }

    static void run() {
        Check.section("CAN çözücü (gerçek paketler)");
        Map<String, String> m = CanDecoder.decode(hx("6e010fc50025000000002c24000000fefe007000"));
        Check.ok("çözüldü", m != null);
        Check.eq("klima açık", m.get("Klima/Klima açık"), "AÇIK");
        Check.eq("A/C", m.get("Klima/A/C"), "AÇIK");
        Check.eq("AUTO", m.get("Klima/AUTO"), "AÇIK");
        Check.eq("DUAL", m.get("Klima/DUAL"), "AÇIK");
        Check.eq("iç hava", m.get("Klima/İç hava (resirkülasyon)"), "kapalı");
        Check.eq("fan", m.get("Klima/Fan seviyesi"), "5");
        Check.eq("ayak", m.get("Klima/Hava: ayak"), "AÇIK");
        Check.eq("sürücü 22°", m.get("Klima/Sıcaklık 1 (sürücü)"), "22 °");
        Check.eq("yolcu 18°", m.get("Klima/Sıcaklık 2 (yolcu)"), "18 °");
        Map<String, String> off = CanDecoder.decode(hx("6e010f000020000000002222000000fefe007000"));
        Check.eq("kapalı paket", off.get("Klima/Klima açık"), "kapalı");
        Check.eq("17°", off.get("Klima/Sıcaklık 1 (sürücü)"), "17 °");
        Map<String, String> half = CanDecoder.decode(hx("6e010fc50025000000002d24000000fefe007000"));
        Check.eq("22,5°", half.get("Klima/Sıcaklık 1 (sürücü)"), "22.5 °");
        Map<String, String> lo = CanDecoder.decode(hx("6e010fc50025000000000024000000fefe007000"));
        Check.eq("LO", lo.get("Klima/Sıcaklık 1 (sürücü)"), "LO");
        Check.section("CAN çözücü: hatalı girdiler");
        Check.eq("null", CanDecoder.decode(null), null);
        Check.eq("kısa", CanDecoder.decode(new byte[]{0x6e, 1}), null);
        Check.eq("yanlış başlık", CanDecoder.decode(hx("7f010fc5")), null);
        Map<String, String> cut = CanDecoder.decode(hx("6e010fc5"));
        Check.ok("yarım paket çökmez", cut != null && "AÇIK".equals(cut.get("Klima/Klima açık")) && cut.get("Klima/Sıcaklık 1 (sürücü)") == null);
        Check.eq("bilinmeyen tip", CanDecoder.decode(hx("6e630300")).keySet().iterator().next(), "Diğer/tip 99");
        Check.eq("hex", CanDecoder.hex(hx("6e010fc500"), 0, 5), "6e010fc5 00");
    }
}
