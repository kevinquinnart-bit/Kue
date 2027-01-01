package my.eye;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.graphics.Rect;
import android.view.accessibility.*;
public class Eye extends Instrumentation {
  final StringBuilder out = new StringBuilder("\n");
  public void onCreate(android.os.Bundle b) { super.onCreate(b); start(); }
  public void onStart() {
    UiAutomation u = getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES); AccessibilityServiceInfo i = u.getServiceInfo(); i.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS; u.setServiceInfo(i);
    for (int n = 0; n < 10 && u.getWindows().isEmpty(); n++) android.os.SystemClock.sleep(100);
    for (AccessibilityWindowInfo w : u.getWindows()) { AccessibilityNodeInfo r = w.getRoot(); if (r != null && !"com.android.systemui".contentEquals(r.getPackageName())) { out.append("WINDOW ").append(r.getPackageName()).append(" type ").append(w.getType()).append(" layer ").append(w.getLayer()).append(w.isFocused() ? " focused" : "").append('\n'); walk(r); } }
    android.os.Bundle b = new android.os.Bundle(); b.putString("stream", out.toString()); finish(Activity.RESULT_OK, b);
  }
  void walk(AccessibilityNodeInfo n) {
    CharSequence t = n.getText() != null && n.getText().length() > 0 ? n.getText() : n.getContentDescription(); Rect r = new Rect(); n.getBoundsInScreen(r);
    if (t != null && t.length() > 0 && n.isVisibleToUser()) out.append("N ").append(r.left).append(' ').append(r.top).append(' ').append(r.right).append(' ').append(r.bottom).append(' ').append(t.toString().replace('\n', ' ')).append('\n');
    for (int i = 0; i < n.getChildCount(); i++) { AccessibilityNodeInfo c = n.getChild(i); if (c != null) walk(c); }
  }
}
