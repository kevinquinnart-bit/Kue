package com.whatsapp;
import android.app.AlertDialog;
import android.content.Intent;
// What a contact's entry opens: "Start voice call?", or in some modes a chat, or nothing to ask.
public class Call extends android.app.Activity {
  protected void onCreate(android.os.Bundle b) {
    super.onCreate(b); android.util.Log.i("STANDIN", "asked to ring " + getIntent().getData() + " mode " + Far.mode);
    if (Far.mode.equals("chat")) {
      android.widget.LinearLayout l = new android.widget.LinearLayout(this); android.widget.TextView t = new android.widget.TextView(this); t.setText("a chat"); l.addView(t);
      android.widget.ImageButton c = new android.widget.ImageButton(this); c.setId(Voip.id(this, "voice_call")); c.setContentDescription("Voice call"); c.setImageResource(android.R.drawable.ic_menu_call); c.setOnClickListener(v -> begin()); l.addView(c); setContentView(l); return;
    }
    new AlertDialog.Builder(this).setTitle("Call +44 7700 900106?").setMessage("Start voice call?").setCancelable(false).setNegativeButton("Cancel", (d, w) -> finish()).setPositiveButton("Voice call", (d, w) -> {
      android.util.Log.i("STANDIN", "voice call pressed");
      if (Far.mode.equals("nonet")) new AlertDialog.Builder(this).setMessage("Couldn't place call. Make sure your phone has an Internet connection and try again.").setPositiveButton("OK", (e, x) -> finish()).show(); else begin();
    }).show();
  }
  void begin() { startForegroundService(new Intent(this, Line.class)); startActivity(new Intent(this, Voip.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish(); }
}
