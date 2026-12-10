package dev.tvremote.probe;

import android.content.*;
import android.os.Handler;
import android.os.Looper;

public final class UnprivilegedSender extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent source) {
        PendingResult shellRequest = goAsync();
        if (context.checkSelfPermission("android.permission.DUMP") != android.content.pm.PackageManager.PERMISSION_DENIED) {
            shellRequest.setResultData("unexpected_permission");
            shellRequest.finish();
            return;
        }
        Intent send = new Intent("dev.tvremote.adbime.SHELL_COMMAND")
            .setComponent(new ComponentName("dev.tvremote.adbime", "dev.tvremote.adbime.ShellCommand"))
            .putExtra("op", "commit").putExtra("field", source.getStringExtra("field"))
            .putExtra("body", "YmxvY2tlZA");
        try {
            context.sendOrderedBroadcast(send, null, new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent intent) {
                    String result = getResultData();
                    shellRequest.setResultData("untouched".equals(result) ? "blocked" : "received_unexpected");
                    shellRequest.finish();
                }
            }, new Handler(Looper.getMainLooper()), 0, "untouched", null);
        } catch (SecurityException blocked) {
            shellRequest.setResultData("blocked");
            shellRequest.finish();
        }
    }
}
