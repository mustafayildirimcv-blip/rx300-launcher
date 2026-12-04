package tr.rx300.launcher;
import java.io.File;
public class AdresHiz{public static void main(String[] a)throws Exception{
 Runtime rt=Runtime.getRuntime(); System.gc(); long m0=rt.totalMemory()-rt.freeMemory();
 long t0=System.nanoTime(); AddressIndex ix=new AddressIndex(new File(a[0])); long tl=(System.nanoTime()-t0)/1000000;
 System.gc(); long m1=rt.totalMemory()-rt.freeMemory();
 System.err.println("yükleme "+tl+" ms, bellek ~"+((m1-m0)>>20)+" MB");
 String[] qs={"leopold","leopoldstr 10","bayerstrase 5","marienplatz","dachau","sendlinger str 1","80802","garchin","munchner freiheit","schleisheimer","str","a","gruenwald","fussen","ludwig","haupt","bahnhof","kirch 3","sendlinger tor","ostbahnhof"};
 for(int r=0;r<3;r++){ long ts=System.nanoTime(); for(String q:qs) ix.search(q,48.25,11.55,12); if(r==2) System.err.println("20 sorgu toplam "+(System.nanoTime()-ts)/1000000+" ms");}
 for(String q:qs){ System.out.println("== "+q); for(AddressIndex.Hit h:ix.search(q,48.25,11.55,6)) System.out.println("  "+h.title+" | "+h.sub);}
}}
