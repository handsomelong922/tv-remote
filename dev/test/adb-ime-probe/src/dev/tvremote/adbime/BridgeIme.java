package dev.tvremote.adbime;

import android.inputmethodservice.InputMethodService;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import java.util.UUID;

/** Explicitly selected Android input method; no accessibility, clipboard or network access. */
public final class BridgeIme extends InputMethodService {
    static BridgeIme active;
    private String fieldToken;
    private boolean sensitive;
    private boolean editable;

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        active = this;
        // Restart can mean the editor replaced its connection. Invalidate outstanding sends.
        fieldToken = UUID.randomUUID().toString();
        editable = FieldPolicy.editable(info.inputType);
        sensitive = FieldPolicy.sensitive(info.inputType, info.imeOptions);
    }

    @Override public void onFinishInput() {
        clear();
        super.onFinishInput();
    }

    @Override public void onDestroy() {
        clear();
        super.onDestroy();
    }

    private void clear() {
        if (active == this) active = null;
        fieldToken = null;
        editable = false;
        sensitive = false;
    }

    String execute(String action, String token, String payload) {
        InputConnection connection = getCurrentInputConnection();
        if (fieldToken == null || connection == null || !editable || sensitive) return "no_field";
        if ("probe".equals(action)) return "field:" + fieldToken;
        if (!"commit".equals(action)) return "invalid_request";
        if (!fieldToken.equals(token)) return "stale_field";
        String value = FieldPolicy.decode(payload);
        if (value == null) return "invalid_text";
        // Replays are refused even if the sender loses the result. Do not retry blindly.
        fieldToken = UUID.randomUUID().toString();
        try {
            return connection.commitText(value, 1) ? "submitted" : "not_confirmed";
        } catch (RuntimeException failure) {
            return "not_confirmed";
        }
    }
}
