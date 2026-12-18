import coach.pace.*; import android.content.SharedPreferences;
import java.nio.*; import java.nio.file.*; import java.util.*;
public class Final {
  static Map<String,Object> m=new HashMap<>();
  /** Folder with the test recordings (see tests/README.md). */
  public static final String D = System.getenv().getOrDefault("PACE_DATA", "testdata") + "/";
  static SharedPreferences sp=new SharedPreferences(){ public int getInt(String k,int d){return m.containsKey(k)?(Integer)m.get(k):d;} public float getFloat(String k,float d){return m.containsKey(k)?(Float)m.get(k):d;} public boolean contains(String k){return m.containsKey(k);}
    public Editor edit(){ return new Editor(){ public Editor putInt(String k,int v){m.put(k,v);return this;} public Editor putFloat(String k,float v){m.put(k,v);return this;} public Editor remove(String k){m.remove(k);return this;} public void apply(){} };}};
  static short[] load(String f) throws Exception { byte[] b=Files.readAllBytes(Path.of(f)); ShortBuffer sb=ByteBuffer.wrap(b,44,b.length-44).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); short[] a=new short[sb.remaining()]; sb.get(a); int n=(int)((long)a.length*16000/22050); short[] s=new short[n]; for(int i=0;i<n;i++) s[i]=a[(int)((long)i*22050/16000)]; return s; }
  static Random r=new Random(1);
  static Coach run(Settings st, Coach.Mode mode, short[] s, boolean log){
    Analyzer a=new Analyzer(0); a.syllablesPerWord=st.syllablesPerWord(); a.pauseMinMs=st.get("pauseMin")*100L;
    Coach c=new Coach(mode, st::get, 0); short[] f=new short[160]; long t=0;
    for(int pos=0;pos+160<=s.length;pos+=160,t+=10){ for(int i=0;i<160;i++) f[i]=(short)(s[pos+i]+r.nextGaussian()*30); a.frame(f,160,t,10);
      if(t%250==0){ c.heartRate=70; Coach.Alert al=c.tick(a,t); if(log&&(t%3000==0||al!=null)) System.out.printf("  %5.1fs %s pace=%3d buzzAbove=%d noPause=%4.1fs %s%n",t/1000.0,new String[]{"green","amber","RED"}[c.level],c.speakingWpm,st.get("fast"),a.runSeconds(t),al==null?"":"<< BUZZ: "+al.text);} }
    if(mode==Coach.Mode.CALIBRATE){ double spw=Math.max(0.8,Math.min(12.0,a.peaksTotal/100.0)); int calm=(int)Math.round(c.avgPace()*a.syllablesPerWord/spw); st.saveCalm(spw,calm,70);
      System.out.printf("Calm check: %.1fs audio, true pace %.0f wpm overall -> calm pace %d (speaking time), buzz above %d%n", s.length/16000.0, 100/(s.length/16000.0/60), calm, st.get("fast")); }
    return c;
  }
  static short[] cat(short[]... p){int n=0;for(short[] x:p)n+=x.length;short[] o=new short[n];int k=0;for(short[] x:p){System.arraycopy(x,0,o,k,x.length);k+=x.length;}return o;}
  public static void main(String[] x) throws Exception {
    Settings st=new Settings(sp);
    run(st, Coach.Mode.CALIBRATE, cat(new short[16000*2], load("cal.wav"), new short[16000]), false);
    System.out.println("Interview answer: calm start, then nervous fast part, then calm again:");
    Coach c=run(st, Coach.Mode.LISTEN, cat(new short[16000*2], load("seg1.wav"), new short[12000], load("seg2.wav"), new short[12000], load("seg3.wav"), new short[16000*2]), true);
    System.out.printf("Summary: avg %d, fastest %d, slow down buzzes %d, breathe buzzes %d, score %d%n", c.avgPace(), c.fastest, c.slowDowns, c.breathes+c.heartBuzzes, c.score());
  }}
