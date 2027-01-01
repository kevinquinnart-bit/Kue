package my.ear;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;
import java.util.ArrayList;
import java.util.Arrays;
public class Ear extends RecognitionService {
  private final Handler main = new Handler(Looper.getMainLooper());
  interface Does { void go() throws Exception; }
  private void in(int ms, Does d) { main.postDelayed(() -> { try { d.go(); } catch (Exception e) { android.util.Log.i("EAR", "no: " + e); } }, ms); }
  private static Bundle said(String w) { Bundle b = new Bundle(); b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, new ArrayList<>(Arrays.asList(w))); return b; }
  protected void onStartListening(android.content.Intent i, Callback c) {
    main.removeCallbacksAndMessages(null);
    String w = Say.words.peek(); android.util.Log.i("EAR", "listening, next is " + w);
    in(150, () -> c.readyForSpeech(new Bundle()));
    if (w == null || w.equals("-")) { Say.words.poll(); in(4500, () -> c.error(SpeechRecognizer.ERROR_SPEECH_TIMEOUT)); return; }
    in(3500, () -> { Say.words.poll(); android.util.Log.i("EAR", "hears " + w); c.beginningOfSpeech(); c.rmsChanged(8f); c.partialResults(said(w.split(" ")[0])); });
    in(5000, () -> c.partialResults(said(w)));
    in(6000, () -> { c.endOfSpeech(); c.results(said(w)); });
  }
  protected void onCancel(Callback c) { main.removeCallbacksAndMessages(null); }
  protected void onStopListening(Callback c) { main.removeCallbacksAndMessages(null); in(50, () -> c.results(said(""))); }
}
