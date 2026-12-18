package android.content;
public interface SharedPreferences { int getInt(String k,int d); float getFloat(String k,float d); boolean contains(String k); Editor edit();
 default String getString(String k,String d){ return d; }
 interface Editor { Editor putInt(String k,int v); Editor putFloat(String k,float v); Editor remove(String k); void apply();
  default Editor putString(String k,String v){ return this; } } }
