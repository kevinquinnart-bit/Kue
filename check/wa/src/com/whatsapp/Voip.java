package com.whatsapp;
import android.widget.*;
// Its call page, with the ids the real one's buttons go by.
public class Voip extends android.app.Activity {
  static Voip here; TextView words;
  static int id(android.content.Context c, String n) { return c.getResources().getIdentifier(n, "id", c.getPackageName()); }
  protected void onCreate(android.os.Bundle b) {
    super.onCreate(b); here = this; LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setBackgroundColor(0xff0b6156); l.setPadding(40, 200, 40, 40);
    TextView t = new TextView(this); t.setId(id(this, "title")); t.setText("THE STAND-IN'S OWN PAGE"); t.setTextSize(26); l.addView(t); words = new TextView(this); words.setText("Ringing\u2026"); l.addView(words);
    Button s = button(l, "audio_route_button", "Speaker"); s.setOnClickListener(v -> { android.media.AudioManager a = getSystemService(android.media.AudioManager.class); boolean on = !a.isSpeakerphoneOn(); a.setSpeakerphoneOn(on); android.util.Log.i("STANDIN", "speaker " + on); });
    Button m = button(l, "mute_button", "Mute"); m.setOnClickListener(v -> { if (Line.here == null) return; boolean on = Line.here.muted = !Line.here.muted; m.setSelected(on); m.setContentDescription(on ? "Unmute" : "Mute"); android.util.Log.i("STANDIN", "muted " + on); });
    button(l, "end_call_button", "End call").setOnClickListener(v -> { if (Line.here != null) Line.here.over("its own button"); }); setContentView(l);
  }
  Button button(LinearLayout l, String n, String w) { Button b = new Button(this); b.setId(id(this, n)); b.setContentDescription(w); b.setText(w); l.addView(b); return b; }
  void say(String w) { words.setText(w); }
  void over() { words.setText("Call ended"); new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> { if (!Far.mode.equals("stays")) finish(); }, 1500); }
  protected void onDestroy() { here = null; super.onDestroy(); }
}
