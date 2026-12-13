package tr.rx300.launcher;

final class AudioTourTest {
    static void run() {
        System.out.println("AudioTour");
        AudioTour t = new AudioTour();

        // Andechs Manastırı (47.9744, 11.1822) batısında kuzeye (0°) giderken -> sağımızda olmalı
        String msgRight = t.check(100_000L, 47.9744, 11.1780, 0f, true, 60.0);
        Check.ok("andechs sağda", msgRight != null && msgRight.startsWith("Sağınızda ") && msgRight.contains("Andechs Manastırı"));

        // Aynı noktada bekleme süresi dolmadan tekrar etmemeli
        Check.eq("andechs tekrar yok", null, t.check(160_000L, 47.9744, 11.1780, 0f, true, 60.0));

        // 8 km/h altında (park/duraklama) anons yapmamalı
        AudioTour tSlow = new AudioTour();
        Check.eq("düşük hızda sessiz", null, tSlow.check(100_000L, 47.9744, 11.1780, 0f, true, 3.0));

        // Güneye (180°) giderken doğudaki Andechs solumuzda olmalı
        Check.ok("andechs solda", "Solunuzda".equals(
                AudioTour.directionPhrase(47.9744, 11.1780, 47.9744, 11.1822, 180f, true)));

        // Doğrudan doğuya (90°) giderken önümüzde olmalı
        Check.ok("andechs önde", "Önünüzde".equals(
                AudioTour.directionPhrase(47.9744, 11.1780, 47.9744, 11.1822, 90f, true)));

        // Geçip gittiğimiz nokta (batıya 270° giderken doğudaki yer arkamızda) anons edilmemeli
        Check.eq("arkadaki nokta atlanır", null,
                AudioTour.directionPhrase(47.9744, 11.1780, 47.9744, 11.1822, 270f, true));
    }
}
