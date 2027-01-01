package com.whatsapp;
public class Call extends android.app.Activity { protected void onCreate(android.os.Bundle b) { super.onCreate(b); android.util.Log.i("STANDIN", "asked to ring " + getIntent().getData()); android.widget.TextView t = new android.widget.TextView(this); t.setText("stand-in ringing"); setContentView(t); } }
