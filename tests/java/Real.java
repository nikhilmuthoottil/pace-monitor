import coach.pace.*; import java.nio.*; import java.nio.file.*; import java.util.*;
public class Real {
  static short[] raw(String f) throws Exception { byte[] b=Files.readAllBytes(Path.of(f)); ShortBuffer sb=ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); short[] a=new short[sb.remaining()]; sb.get(a); return a; }
  // label for time t
  static String seg(List<Object[]> tl,double t){ for(Object[] s:tl) if(t>=(Double)s[1]&&t<=(Double)s[2]+1.5) return (String)s[0]; return "gap"; }
  public static void main(String[] x) throws Exception {
    String S=Final.D+"scen/";
    String v=x[0], cond=x[1]; boolean verbose=x.length>2;
    List<Object[]> tl=new ArrayList<>();
    for(String line:Files.readAllLines(Path.of(S+v+".tl"))){ String[] q=line.split("\\|"); tl.add(new Object[]{q[0],Double.parseDouble(q[1]),Double.parseDouble(q[2])}); }
    Final.m.clear(); Settings st=new Settings(Final.sp);
    // calm check, exactly like the service
    short[] cal=raw(S+v+"_"+cond+"_cal.raw");
    Analyzer a=new Analyzer(0); a.syllablesPerWord=st.syllablesPerWord(); a.pauseMinMs=st.get("pauseMin")*100L;
    Coach c=new Coach(Coach.Mode.CALIBRATE, st::get, 0); short[] f=new short[160]; long t=0;
    for(int p=0;p+160<=cal.length;p+=160,t+=10){ System.arraycopy(cal,p,f,0,160); a.frame(f,160,t,10); if(t%250==0){c.heartRate=72; c.tick(a,t);} }
    double spw=Math.max(0.8,Math.min(12.0,a.peaksTotal/100.0)); int calm=(int)Math.round(c.avgPace()*a.syllablesPerWord/spw);
    boolean saved=a.peaksTotal>20 && a.speechMsTotal>20000;
    if(saved) st.saveCalm(spw,calm,72);
    System.out.printf("%s %-5s calm check: heard %.0fs of %.0fs, saved=%s, calm=%d, buzz above %d%n", v, cond, a.speechMsTotal/1000.0, cal.length/16000.0, saved, st.calmWpm(), st.get("fast"));
    // interview session; heart 74 normally, rises to 92 during the second nervous part only
    short[] s=raw(S+v+"_"+cond+"_sess.raw");
    a=new Analyzer(0); a.syllablesPerWord=st.syllablesPerWord(); a.pauseMinMs=st.get("pauseMin")*100L;
    c=new Coach(Coach.Mode.LISTEN, st::get, 0); t=0;
    Map<String,double[]> peak=new LinkedHashMap<>(); StringBuilder buzz=new StringBuilder();
    for(int p=0;p+160<=s.length;p+=160,t+=10){ System.arraycopy(s,p,f,0,160); a.frame(f,160,t,10);
      if(t%250==0){ double sec=t/1000.0; String sg=seg(tl,sec); c.heartRate = sg.contains("1.45")? 92 : 74;
        Coach.Alert al=c.tick(a,t);
        if(c.speakingWpm>0 && !sg.equals("gap")){ double[] q=peak.computeIfAbsent(sg,k->new double[2]); q[0]+=c.speakingWpm; q[1]++; }
        if(al!=null) buzz.append(String.format("    %5.1fs BUZZ %-17s during: %s%n", sec, al.text, sg));
        if(verbose && t%2000==0) System.out.printf("      %5.1fs %-20s pace %3d run %4.1f%n", sec, sg, c.speakingWpm, a.runSeconds(t)); } }
    System.out.print(buzz); StringBuilder o=new StringBuilder("    average pace per part:"); for(var e:peak.entrySet()) o.append(String.format(" %s=%.0f", e.getKey(), e.getValue()[0]/e.getValue()[1])); System.out.println(o);
  }}
