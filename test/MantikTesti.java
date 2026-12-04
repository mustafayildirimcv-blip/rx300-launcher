package tr.rx300.launcher;
import java.io.File;
public class MantikTesti{static int fail=0; static void eq(String n,Object a,Object b){if(!String.valueOf(a).equals(String.valueOf(b))){fail++;System.out.println("HATA "+n+": "+a+" != "+b);}}
public static void main(String[] x)throws Exception{
 String[][] v={{"klimayı aç","CLIMATE_ON"},{"klimayı kapat","CLIMATE_OFF"},{"yirmi iki derece","TEMP_SET"},{"fan üç","FAN_SET"},{"eve git","GO_HOME"},{"işe git","GO_WORK"},{"seyir","SPEED_PAGE"},{"harita","MAP_PAGE"},{"radar en yakın","RADAR_NEAR"},{"bağlan","CARPLAY"},{"müzik çal","MUSIC_PLAY"},{"sonraki","MUSIC_NEXT"},{"önceki","MUSIC_PREV"},{"durdur","MUSIC_PAUSE"},{"iç havaya geç","RECIRC_ON"},{"buğu","DEFOG"},{"üşüdüm","TEMP_UP"}};
 for(String[] c:v){VoiceCmd r=VoiceCmd.parse(c[0]); eq("ses '"+c[0]+"'", r==null?null:r.kind, c[1]);}
 String[][] n={{"Turn left in 300 m","TURN","true"},{"Keep right in 1 km","KEEP","false"},{"Enter the roundabout","ROUNDABOUT","false"},{"Make a U-turn","UTURN","true"},{"You have reached your destination","DEST","false"},{"Turn sharp right","SHARP","false"},{"Turn slight left","SLIGHT","true"}};
 for(String[] c:n){NavTurn.classify(c[0].toLowerCase()); eq("navit '"+c[0]+"'", NavTurn.kind, c[1]); eq("yön '"+c[0]+"'", NavTurn.left, c[2]);}
 eq("metre 1.4 km",NavTurn.meters("1.4 km"),1400.0); eq("metre 300m",NavTurn.meters("300m"),300.0); eq("metre 1,2 km",NavTurn.meters("1,2 km"),1200.0);
 AddressIndex ix=new AddressIndex(new File("/home/claude/adres/adres_oberbayern_v2.bin"));
 String[][] a={{"bayerstrase 5","Bayerstraße 5"},{"leopoldstr 10","Leopoldstraße 10"},{"munchner freiheit","Münchner Freiheit"},{"schleisheimer","Schleißheimer"},{"dachau","Dachau"},{"gruenwald","Grünwald"}};
 for(String[] c:a){java.util.List<AddressIndex.Hit> r=ix.search(c[0],48.25,11.55,5); eq("adres '"+c[0]+"'", !r.isEmpty() && r.get(0).title.startsWith(c[1]), true);}
 eq("boş sorgu", ix.search("",48.25,11.55,5).size(), 0);
 System.out.println(fail==0?"TÜM TESTLER GEÇTİ":"HATA SAYISI "+fail);
}}
