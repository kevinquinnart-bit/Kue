package com.whatsapp;
import android.app.*;
import android.content.Intent;
import android.media.*;
import android.os.*;
// The call itself: its notification, its microphone, and whether that is still being heard.
public class Line extends Service {
  static Line here; boolean muted; long since; final Handler main = new Handler(Looper.getMainLooper()); AudioManager audio; AudioRecord mic;
  public IBinder onBind(Intent i) { return null; }
  public int onStartCommand(Intent i, int f, int n) {
    here = this; audio = getSystemService(AudioManager.class); getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("voip", "Calls", NotificationManager.IMPORTANCE_LOW));
    startForeground(7, note("Calling\u2026")); audio.setMode(AudioManager.MODE_IN_COMMUNICATION); main.postDelayed(() -> { if (here == this && since == 0) { tell("Ringing\u2026"); } }, 1500);
    try { mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, 32000); mic.startRecording(); } catch (Exception e) { android.util.Log.i("STANDIN", "no mic " + e); }
    main.postDelayed(new Runnable() { public void run() { if (here != Line.this) return; try { AudioRecordingConfiguration c = mic.getActiveRecordingConfiguration(); android.util.Log.i("STANDIN", "mic silenced=" + (c == null ? "?" : c.isClientSilenced())); } catch (Exception e) { android.util.Log.i("STANDIN", "mic? " + e); } main.postDelayed(this, 2000); } }, 1000);
    return START_NOT_STICKY;
  }
  Notification note(String words) {
    PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, Voip.class), PendingIntent.FLAG_IMMUTABLE), hang = PendingIntent.getBroadcast(this, 2, new Intent(this, Far.class).putExtra("does", "near"), PendingIntent.FLAG_IMMUTABLE);
    Notification.Builder b = new Notification.Builder(this, "voip").setSmallIcon(android.R.drawable.stat_sys_phone_call).setContentTitle("Maeve").setContentText(words).setContentIntent(open).setOngoing(true).setCategory(Notification.CATEGORY_CALL);
    if (Build.VERSION.SDK_INT >= 31) b.setStyle(Notification.CallStyle.forOngoingCall(new Person.Builder().setName("Maeve").build(), hang));
    if (since > 0) b.setUsesChronometer(true).setShowWhen(true).setWhen(since);
    return b.build();
  }
  void tell(String words) { getSystemService(NotificationManager.class).notify(7, note(words)); }
  void answered() { since = System.currentTimeMillis(); tell("Ongoing voice call"); if (Voip.here != null) Voip.here.say("0:00"); }
  void over(String by) {
    android.util.Log.i("STANDIN", "call over, by " + by); here = null; try { mic.stop(); mic.release(); } catch (Exception e) {} audio.setSpeakerphoneOn(false); audio.setMode(AudioManager.MODE_NORMAL); stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
    if (Voip.here != null) Voip.here.over();
  }
}
