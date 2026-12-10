package dev.tvremote.adbime;

import android.inputmethodservice.InputMethodService;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.os.SystemClock;
import java.util.UUID;

/** Explicitly selected Android input method; no accessibility, clipboard or network access. */
public final class BridgeIme extends InputMethodService {
    static BridgeIme active;
    private String fieldToken;
    private Receipt receipt;
    private final TailSession tail = new TailSession();
    private static final class Receipt {
        final String token, text;
        final int caret;
        final long expires;
        Receipt(String token, String text, int caret) {
            this.token = token;
            this.text = text;
            this.caret = caret;
            expires = SystemClock.elapsedRealtime() + 9000L;
        }
    }
    private boolean sensitive;
    private boolean editable;

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        active = this;
        // Restart can mean the editor replaced its connection. Invalidate outstanding sends.
        fieldToken = UUID.randomUUID().toString();
        receipt = null;
        tail.clear();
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
        receipt = null;
        tail.clear();
        editable = false;
        sensitive = false;
    }

    String execute(String action, String token, String payload, String step) {
        InputConnection connection = getCurrentInputConnection();
        if (fieldToken == null || connection == null || !editable || sensitive) return "no_field";
        if ("probe".equals(action)) return "field:" + fieldToken;
        if (action != null && action.startsWith("live_")) {
            if (receipt != null && SystemClock.elapsedRealtime() <= receipt.expires) return "pending";
            return tail.execute(connection, action, token, payload, step);
        }
        try {
            if ("verify".equals(action)) return verify(connection, token);
            if (!"commit".equals(action)) return "invalid_request";
            if (tail.hasPending()) return "pending";
            if (!fieldToken.equals(token)) return "stale_field";
            String value = FieldPolicy.decode(payload);
            if (value == null) return "invalid_text";
            ExtractedText before = connection.getExtractedText(new ExtractedTextRequest(), 0);
            if (caret(before) < 0) return "no_selection";
            // Issue once; only a later read of the same editor may report success to the phone.
            fieldToken = UUID.randomUUID().toString();
            receipt = null;
            tail.clear();
            final int expected = caret(before) + value.length();
            if (!connection.commitText(value, 1)) return "not_confirmed";
            receipt = new Receipt(token, value, expected);
            return "submitted";
        } catch (RuntimeException failure) {
            return "not_confirmed";
        }
    }

    private static int caret(ExtractedText snapshot) {
        if (snapshot == null || snapshot.startOffset < 0 || snapshot.selectionStart < 0 || snapshot.selectionEnd < 0)
            return -1;
        return snapshot.startOffset + Math.min(snapshot.selectionStart, snapshot.selectionEnd);
    }

    private String verify(InputConnection connection, String token) {
        Receipt pending = receipt;
        if (pending == null || !pending.token.equals(token) || SystemClock.elapsedRealtime() > pending.expires)
            return "not_confirmed";
        receipt = null;
        ExtractedText after = connection.getExtractedText(new ExtractedTextRequest(), 0);
        if (caret(after) != pending.caret || after.selectionStart != after.selectionEnd || after.text == null)
            return "not_confirmed";
        int end = after.selectionStart;
        int start = end - pending.text.length();
        return start >= 0 && end <= after.text.length() && pending.text.contentEquals(after.text.subSequence(start, end))
            ? "confirmed" : "not_confirmed";
    }
}
