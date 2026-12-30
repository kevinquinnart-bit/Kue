// v2026.12.30
package bank;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.File;
import java.util.ArrayList;

/** A made-up bank's app: it notifies what it is told to, and shares the statements put in its folder. */
public class Bank extends Activity {
    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        String names = getIntent().getStringExtra("files");
        if (names != null) {
            String action = getIntent().getStringExtra("act");
            ArrayList<Uri> uris = new ArrayList<>();
            for (String n : names.split(",")) uris.add(Uri.parse("content://" + getPackageName() + ".files/" + n));
            Intent i = new Intent(action).setPackage("art.kquinn.kuemoney").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            String type = getIntent().getStringExtra("type");
            if (action.endsWith("VIEW")) i.setDataAndType(uris.get(0), type);
            else if (action.endsWith("MULTIPLE")) i.setType(type).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            else i.setType(type).putExtra(Intent.EXTRA_STREAM, uris.get(0));
            startActivity(i);
        }
        finish();
    }

    public static class Say extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            NotificationManager m = c.getSystemService(NotificationManager.class);
            m.createNotificationChannel(new NotificationChannel("p", "Payments", NotificationManager.IMPORTANCE_LOW));
            Notification.Builder b = new Notification.Builder(c, "p")
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(i.getStringExtra("title"))
                .setContentText(i.getStringExtra("text"));
            String big = i.getStringExtra("big");
            if (big != null) b.setStyle(new Notification.BigTextStyle().bigText(big));
            String lines = i.getStringExtra("lines");
            if (lines != null) {
                Notification.InboxStyle s = new Notification.InboxStyle();
                for (String l : lines.split("\\|")) s.addLine(l);
                b.setStyle(s);
            }
            long when = i.getLongExtra("when", 0);
            if (when > 0) b.setWhen(when);
            if (i.getBooleanExtra("group", false)) b.setGroup("g");
            if (i.getBooleanExtra("sum", false)) b.setGroup("g").setGroupSummary(true);
            m.notify(i.getIntExtra("id", 1), b.build());
        }
    }

    public static class Files extends ContentProvider {
        private File file(Uri u) { return new File(getContext().getFilesDir(), u.getLastPathSegment()); }
        @Override public boolean onCreate() { return true; }
        @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws java.io.FileNotFoundException {
            return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
        }
        @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
            MatrixCursor c = new MatrixCursor(new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
            c.addRow(new Object[] {u.getLastPathSegment(), file(u).length()});
            return c;
        }
        @Override public String getType(Uri u) { return null; }
        @Override public Uri insert(Uri u, ContentValues v) { return null; }
        @Override public int delete(Uri u, String s, String[] a) { return 0; }
        @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    }
}
