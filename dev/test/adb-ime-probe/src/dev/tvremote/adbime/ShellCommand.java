package dev.tvremote.adbime;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public final class ShellCommand extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        // DUMP rejects ordinary app senders at the Android component boundary.
        if (!isOrderedBroadcast() || !"dev.tvremote.adbime.SHELL_COMMAND".equals(intent.getAction())) return;
        BridgeIme ime = BridgeIme.active;
        setResultData(ime == null ? "no_field" :
            ime.execute(intent.getStringExtra("op"), intent.getStringExtra("field"), intent.getStringExtra("body"), intent.getStringExtra("step")));
    }
}
