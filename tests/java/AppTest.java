import coach.pace.*; import java.nio.file.*; import java.util.*;
/** Pass or fail checks on the real app logic (Analyzer, Coach, Settings), app default settings. */
public class AppTest {
  static int pass=0, fail=0; static List<String> info=new ArrayList<>(); static List<String> report=new ArrayList<>();
  static void check(String name, boolean ok, String detail){ (ok?report:report).add((ok?"PASS  ":"FAIL  ")+name+"  ("+detail+")"); if(ok) pass++; else fail++; }
  static String S4=Final.D+"scen4/";
  /** Calm check then a session, exactly as the app does it. Returns cues as {time s, alert ordinal}. */
  static boolean SLOW=false; static double WORDS=88;
  static List<double[]> session(String cal, String sess, int hr, Settings[] out) throws Exception {
    if(SLOW) cal=cal.replace("_cal.raw","_slowcal.raw");
    Final.m.clear(); Settings st=new Settings(Final.sp); short[] f=new short[160];
    Analyzer a=new Analyzer(0); a.learning=true; a.syllablesPerWord=st.syllablesPerWord(); a.pauseMinMs=st.get("pauseMin")*100L; a.realPauseMs=st.get("realPause")*100L;
    Coach c=new Coach(Coach.Mode.CALIBRATE, st::get,0); short[] x=Real.raw(cal); long t=0;
    for(int p=0;p+160<=x.length;p+=160,t+=10){ System.arraycopy(x,p,f,0,160); a.frame(f,160,t,10); if(t%250==0){ c.heartRate=70; c.tick(a,t);} }
    double spw=Math.max(0.8,Math.min(12.0,a.peaksTotal/WORDS)); int calm=(int)Math.round(c.avgPace()*a.syllablesPerWord/spw); st.saveCalm(spw,calm,70); if(a.buildProfile()) st.saveVoice(a);
    a=new Analyzer(0); a.syllablesPerWord=st.syllablesPerWord(); a.pauseMinMs=st.get("pauseMin")*100L; a.realPauseMs=st.get("realPause")*100L; st.applyVoice(a);
    c=new Coach(Coach.Mode.LISTEN, st::get,0); x=Real.raw(sess); t=0; List<double[]> cues=new ArrayList<>();
    for(int p=0;p+160<=x.length;p+=160,t+=10){ System.arraycopy(x,p,f,0,160); a.frame(f,160,t,10);
      if(t%250==0){ c.heartRate=hr; Coach.Alert al=c.tick(a,t); if(al!=null) cues.add(new double[]{t/1000.0, al.ordinal()}); } }
    if(out!=null) out[0]=st; return cues;
  }
  static long count(List<double[]> q, Coach.Alert al){ return q.stream().filter(v->v[1]==al.ordinal()).count(); }
  static String show(List<double[]> q){ StringBuilder b=new StringBuilder(); for(double[] v:q) b.append(String.format("%.0fs %s; ",v[0],Coach.Alert.values()[(int)v[1]].text)); return q.isEmpty()?"no cues":b.toString(); }
  static double minGap(List<double[]> q){ double m=1e9; for(int i=1;i<q.size();i++) m=Math.min(m,q.get(i)[0]-q.get(i-1)[0]); return m; }

  public static void main(String[] args) throws Exception { SLOW=args.length>0; System.out.println(SLOW?"CALM CHECK READ SLOWLY (0.6x)":"CALM CHECK AT NORMAL SPEED");
    double gapMin=1e9;
    for(String v:new String[]{"A","B","C"}){
      String cal=S4+v+"_cal.raw";
      var q=session(cal,S4+v+"_quiet.raw",72,null); check("Voice "+v+": 2 minutes of room noise gives no cues", q.isEmpty(), show(q));
      q=session(cal,S4+v+"_interviewer.raw",72,null); check("Voice "+v+": interviewer alone on laptop (6 dB quieter than you at the wrist) gives no cues", q.isEmpty(), show(q));
      q=session(cal,S4+v+"_long.raw",72,null); gapMin=Math.min(gapMin,minGap(q));
      boolean landOk=false; for(double[] c:q) if(c[1]==Coach.Alert.LAND.ordinal() && c[0]>=45 && c[0]<=60) landOk=true;
      check("Voice "+v+": one long answer with no real pause gets 'land your point' at about 45 s", landOk, show(q));
      q=session(cal,S4+v+"_short.raw",72,null); check("Voice "+v+": same speech with real pauses between points gets no 'land your point'", count(q,Coach.Alert.LAND)==0, show(q));
      check("Voice "+v+": calm speech gets no 'slow down'", count(q,Coach.Alert.SLOW_DOWN)==0, show(q));
      q=session(cal,S4+v+"_nobreath.raw",72,null); check("Voice "+v+": talking with no breath at all gets a cue (breathe or slow down)", count(q,Coach.Alert.BREATHE)+count(q,Coach.Alert.SLOW_DOWN)>0, show(q));
      q=session(cal,S4+v+"_short.raw",72+25,null); check("Voice "+v+": heart 25 above calm while speaking gets 'take a breath', but not more than once in 3 minutes", count(q,Coach.Alert.BREATHE)==1, show(q));
      q=session(cal,S4+v+"_interviewer.raw",72+25,null); check("Voice "+v+": high heart while only the interviewer talks gives no cue", q.isEmpty(), show(q));
      q=session(cal,S4+v+"_interviewerloud.raw",72+25,null); info.add("Voice "+v+", laptop about as loud as you, high heart: "+show(q));
    }
    // Realistic interviews: interviewer on laptop, your answers, nervous bursts.
    int caught=0,total=0,wrongSlow=0,duringInt=0; String S3=Interview.S;
    for(String tag:Interview.TAGS){
      List<Object[]> tl=new ArrayList<>(); for(String line:Files.readAllLines(Path.of(S3+tag+".tl"))){ String[] z=line.split("\\|"); tl.add(new Object[]{z[0],Double.parseDouble(z[1]),Double.parseDouble(z[2])}); }
      var q=session(S3+tag+"_cal.raw",S3+tag+"_sess.raw",74,null); gapMin=Math.min(gapMin,minGap(q));
      for(Object[] s:tl) if(((String)s[0]).contains("NERVOUS")){ total++; for(double[] c:q) if(c[1]==0 && c[0]>=(Double)s[1] && c[0]<=(Double)s[2]+4){ caught++; break; } }
      for(double[] c:q){ String seg="gap"; for(Object[] s:tl) if(c[0]>=(Double)s[1]&&c[0]<=(Double)s[2]+0.5) seg=(String)s[0];
        if(seg.startsWith("INTERVIEWER")) duringInt++;
        else if(c[1]==0){ boolean nerv=false; for(Object[] s:tl) if(((String)s[0]).contains("NERVOUS") && c[0]>=(Double)s[1] && c[0]<=(Double)s[2]+4) nerv=true; if(!nerv) wrongSlow++; } }
    }
    check("Interviews: no cue of any kind while the interviewer is talking", duringInt==0, duringInt+" cues during interviewer, 12 interviews, about 60 min");
    check("Interviews: at most 3 wrong 'slow down' in 60 minutes", wrongSlow<=3, wrongSlow+" wrong");
    check("Interviews: catches at least half of the nervous bursts", caught*2>=total, caught+" of "+total);
    check("Never more than one cue every 30 seconds", gapMin>=30, String.format("closest two cues %.0f s apart", gapMin));
    long[] s0=Coach.Alert.SLOW_DOWN.buzz, s1=Coach.Alert.LAND.buzz, s2=Coach.Alert.BREATHE.buzz;
    check("Three cues feel different: 1 buzz, 2 buzzes, 1 long buzz", s0.length==2 && s1.length==4 && s2.length==2 && s2[1]>=3*s0[1], s0[1]+" ms / 2 x "+s1[1]+" ms / "+s2[1]+" ms");
    for(String r:report) System.out.println(r);
    System.out.println("\nKnown limit (not pass or fail), laptop as loud as your voice at the wrist:"); for(String i:info) System.out.println("  "+i);
    System.out.printf("%n%d passed, %d failed%n", pass, fail);
  }}
