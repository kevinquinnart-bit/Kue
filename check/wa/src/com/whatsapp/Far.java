package com.whatsapp;
// The far end, told what to do by the trial: answer, hangup, or "mode X".
public class Far extends android.content.BroadcastReceiver {
  static String mode = "plain";
  public void onReceive(android.content.Context c, android.content.Intent i) {
    String d = i.getStringExtra("does"); android.util.Log.i("STANDIN", "far: " + d); if (i.hasExtra("mode")) mode = i.getStringExtra("mode");
    if (d == null || Line.here == null) return;
    if (d.equals("answer")) Line.here.answered(); else if (d.equals("hangup")) Line.here.over("the far end"); else if (d.equals("near")) Line.here.over("its notification");
  }
}
