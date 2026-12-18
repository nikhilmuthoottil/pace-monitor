import coach.pace.*; import java.nio.file.*; import java.util.*;
public class Interview {
  public static double LT=9, SR=0.1, MO=0.2; public static String S=Final.D+"scen3/"; public static boolean PROF=true; public static java.util.Map<String,Object> OV=new java.util.HashMap<>();
  static String seg(List<Object[]> tl,double t){ String last="gap"; for(Object[] s:tl){ if(t>=(Double)s[1]&&t<=(Double)s[2]) return (String)s[0]; if(t>(Double)s[2]&&t<=(Double)s[2]+4) last="after "+s[0]; } return last; }
  public static int[] run(String tag, boolean verbose) throws Exception {
    List<Object[]> tl=new ArrayList<>(); for(String line:Files.readAllLines(Path.of(S+tag+".tl"))){ String[] q=line.split("\\|"); tl.add(new Object[]{q[0],Double.parseDouble(q[1]),Double.parseDouble(q[2])}); }
    Final.m.clear(); Final.m.putAll(OV); Settings st=new Settings(Final.sp);
    short[] cal=Real.raw(S+tag+"_cal.raw"); Analyzer a=new Analyzer(0); a.learning=true; a.syllablesPerWord=st.syllablesPerWord(); Coach c=new Coach(Coach.Mode.CALIBRATE, st::get,0); short[] f=new short[160]; long t=0;
    for(int p=0;p+160<=cal.length;p+=160,t+=10){ System.arraycopy(cal,p,f,0,160); a.frame(f,160,t,10); if(t%250==0){ c.heartRate=72; c.tick(a,t);} }
    st.saveCalm(3.0f,c.avgPace(),72); if(PROF) Profile.save(st, a); else Profile.saved=null;   // learn your voice (no-op in the old version)
        short[] s=Real.raw(S+tag+"_sess.raw"); a=new Analyzer(0); a.syllablesPerWord=st.syllablesPerWord(); Profile.load(st,a); if(!Double.isNaN(LT)){ a.levelTol=LT; a.scoreRate=SR; } c=new Coach(Coach.Mode.LISTEN, st::get,0); if(!Double.isNaN(LT)) c.maxOther=MO; t=0;
    int falseB=0, nervHit=0, nervTot=0; Set<String> hitSegs=new HashSet<>(); StringBuilder log=new StringBuilder();
    for(int p=0;p+160<=s.length;p+=160,t+=10){ System.arraycopy(s,p,f,0,160); a.frame(f,160,t,10);
      if(t%250==0){ c.heartRate=74; Coach.Alert al=c.tick(a,t); if(al!=null){ double sec=t/1000.0; String sg=seg(tl,sec); log.append(String.format("    %5.1fs %-17s during %s%n",sec,al.text,sg));
        if(sg.contains("INTERVIEWER")) falseB++; else if(sg.contains("calm")&&!sg.startsWith("after")) falseB++;
        for(Object[] q:tl) if(((String)q[0]).contains("NERVOUS") && sec>=(Double)q[1] && sec<=(Double)q[2]+4) hitSegs.add(q[0]+"@"+q[1]); } } }
    for(Object[] q:tl) if(((String)q[0]).contains("NERVOUS")) nervTot++;
    if(verbose) System.out.printf("    profile: level %.1f dB, pitch %.0f-%.0f Hz, ignored %.0fs of other voice%n", a.ownDb, a.pLo, a.pHi, a.otherFrames/100.0);
    System.out.printf("%-14s  nervous caught %d/%d   wrong buzzes %d%n", tag, hitSegs.size(), nervTot, falseB);
    if(verbose) System.out.print(log);
    return new int[]{hitSegs.size(), nervTot, falseB};
  }
  public static String[] TAGS={"B_vs_A_-8dB","B_vs_A_-4dB","A_vs_C_-8dB","A_vs_C_-4dB","C_vs_A_-8dB","C_vs_A_-4dB","A_vs_B_-8dB","A_vs_B_-4dB","C_vs_B_-8dB","C_vs_B_-4dB","B_vs_C_-8dB","B_vs_C_-4dB"};
  public static void main(String[] x) throws Exception { if(x.length>1) PROF=false; LT=x.length>2?Double.parseDouble(x[2]):LT;
    int h=0,n=0,fb=0;
    for(String tag:TAGS){ int[] r=run(tag, x.length>0); h+=r[0]; n+=r[1]; fb+=r[2]; }
    System.out.printf("TOTAL nervous caught %d/%d, wrong buzzes %d%n", h, n, fb);
  }}
