import coach.pace.*;
/** The exact calm check save logic from CoachService.finish, on recordings of the 100 word passage. */
public class CalTest { public static void main(String[] x) throws Exception {
  for(String f:new String[]{"espeak75_loud","espeak120_loud","espeak140_loud","espeak160_loud","espeak140_soft","jfk_loud","jfk_soft"}){
   for(float oldSpw:new float[]{3.0f}){
    Final.m.clear(); if(oldSpw!=3.0f) Final.m.put("spw",oldSpw); Settings st=new Settings(Final.sp); short[] fr=new short[160];
    Analyzer a=new Analyzer(0); a.learning=true; a.syllablesPerWord=st.syllablesPerWord(); a.pauseMinMs=st.get("pauseMin")*100L; a.realPauseMs=st.get("realPause")*100L;
    Coach c=new Coach(Coach.Mode.CALIBRATE, st::get,0); short[] r=Real.raw(Final.D+"scen5/"+f+".raw"); long t=0;
    for(int p=0;p+160<=r.length;p+=160,t+=10){ System.arraycopy(r,p,fr,0,160); a.frame(fr,160,t,10); if(t%250==0){ c.heartRate=80; c.tick(a,t);} }
    int words=100; String res;
    if (a.peaksTotal > 20 && a.speechMsTotal > 20000) {
      double spw = Math.max(0.8, Math.min(12.0, (double) a.peaksTotal / words));
      int calm = (int) Math.round(c.avgPace() * a.syllablesPerWord / spw);
      if (calm < 60) calm = (int) Math.round(words / (Math.max(15000, a.speechMsTotal) / 60000.0));
      st.saveCalm(spw,calm,80); res=String.format("SAVED calm %d, slow down buzz above %d, spw %.2f", calm, st.get("fast"), spw);
    } else res="NOT SAVED";
    System.out.printf("%-16s oldSpw %.1f  len %.0fs  beats %d  voiced %.1fs  avgPace %d  -> %s%n", f, oldSpw, t/1000.0, a.peaksTotal, a.speechMsTotal/1000.0, c.avgPace(), res);
  }}
}}
