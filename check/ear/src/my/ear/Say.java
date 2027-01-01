package my.ear;
public class Say extends android.content.BroadcastReceiver {
  static final java.util.ArrayDeque<String> words = new java.util.ArrayDeque<>();
  public void onReceive(android.content.Context c, android.content.Intent i) { words.clear(); for (String w : i.getStringExtra("words").split("\\|")) words.add(w); android.util.Log.i("EAR", "will hear " + words); }
}
