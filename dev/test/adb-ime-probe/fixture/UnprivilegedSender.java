package dev.tvremote.probe;

import android.content.*;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

public final class UnprivilegedSender extends BroadcastReceiver {
    private static final String TAG = "TvrPermissionFixture";
    @Override public void onReceive(Context context, Intent source) {
        if (context.checkSelfPermission("android.permission.DUMP") != android.content.pm.PackageManager.PERMISSION_DENIED) {
            setResultData("unexpected_permission");
            return;
        }
        Intent send = new Intent("dev.tvremote.adbime.SHELL_COMMAND")
            .setComponent(new ComponentName("dev.tvremote.adbime", "dev.tvremote.adbime.ShellCommand"))
            .putExtra("op", "commit").putExtra("field", source.getStringExtra("field"))
            .putExtra("body", "YmxvY2tlZA");
        try {
            context.sendOrderedBroadcast(send, null, new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent intent) {
                    Log.i(TAG, "untouched".equals(getResultData()) ? "permission_blocked" : "received_unexpected");
                }
            }, new Handler(Looper.getMainLooper()), 0, "untouched", null);
        } catch (SecurityException blocked) {
            Log.i(TAG, "permission_blocked");
        }
        // Return now so Android can dispatch the inner ordered broadcast, which shares this queue.
        setResultData("queued");
    }
}
