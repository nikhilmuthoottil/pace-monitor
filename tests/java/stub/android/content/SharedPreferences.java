package android.content;
public interface SharedPreferences { int getInt(String k,int d); float getFloat(String k,float d); boolean contains(String k); Editor edit();
 interface Editor { Editor putInt(String k,int v); Editor putFloat(String k,float v); Editor remove(String k); void apply(); } }
