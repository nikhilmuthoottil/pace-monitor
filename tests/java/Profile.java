import coach.pace.*;
public class Profile {
  static double[] saved;
  // Same path as the app: build after the calm check, save to settings, apply at session start.
  static void save(Settings s, Analyzer a){ saved=null; if(a.buildProfile()){ s.saveVoice(a); saved=new double[]{1}; } }
  static void load(Settings s, Analyzer a){ s.applyVoice(a); }
}
