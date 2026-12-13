package tr.rx300.launcher;

/** Bütün masaüstü testleri: tools/test.sh */
public class AllTests {
    public static void main(String[] a) throws Exception {
        long t0 = System.currentTimeMillis();
        VoiceCmdTest.run();
        CanDecoderTest.run();
        TunnelTest.run();
        AddressIndexTest.run();
        RoadIndexTest.run();
        ParkDataTest.run();
        MapDataTest.run();
        RouteTest.run();
        FuelDataTest.run();
        AudioTourTest.run();
        HorizonBendTest.run();
        System.out.println();
        System.out.println(String.format("SONUÇ: %d geçti, %d hata, %d atlandı (%d ms)", Check.pass, Check.fail, Check.skip, System.currentTimeMillis() - t0));
        System.exit(Check.fail == 0 ? 0 : 1);
    }
}
