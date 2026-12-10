package dev.tvremote.adbime;

import android.os.SystemClock;
import android.view.inputmethod.ExtractedText;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputConnection;
import java.util.UUID;

/** One ordered edit at a time. Confirmation is read-only and never retries an input mutation. */
final class TailSession {
    private String key;
    private GuardedTail confirmed;
    private GuardedTail pending;
    private long expires;
    private int sequence;

    void clear() {
        key = null;
        confirmed = null;
        pending = null;
        expires = 0;
        sequence = 0;
    }

    boolean hasPending() { return pending != null; }

    String execute(InputConnection c, String action, String token, String payload, String step) {
        try {
            if ("live_begin".equals(action)) {
                if (pending != null) return "pending";
                GuardedTail start = GuardedTail.begin(read(c));
                if (start == null) return "no_selection";
                clear();
                confirmed = start;
                key = UUID.randomUUID().toString();
                return "session:" + key;
            }
            if (key == null || !key.equals(token)) return "stale_field";
            if ("live_close".equals(action)) {
                if (pending != null) return "pending";
                clear();
                return "closed";
            }
            if (step == null || !step.matches("[1-9][0-9]{0,8}")) return "invalid_request";
            int requested = Integer.parseInt(step);
            if ("live_verify".equals(action)) {
                if (requested == sequence)
                    return confirmed.matches(read(c)) ? "confirmed" : "field_changed";
                if (requested != sequence + 1 || pending == null) return "stale_step";
                if (SystemClock.elapsedRealtime() > expires) return "uncertain";
                GuardedTail.Snapshot observed = read(c);
                if (pending.matches(observed)) {
                    confirmed = pending;
                    pending = null;
                    sequence++;
                    return "confirmed";
                }
                return confirmed.matches(observed) ? "waiting" : "field_changed";
            }
            if (!"live_send".equals(action)) return "invalid_request";
            // Duplicate acknowledged writes are reads only. They must never apply twice.
            if (requested == sequence) return confirmed.matches(read(c)) ? "confirmed" : "field_changed";
            if (requested != sequence + 1) return "stale_step";
            if (pending != null) return "pending";
            String target = "-".equals(payload) ? "" : FieldPolicy.decode(payload);
            if (target == null) return "invalid_text";
            GuardedTail.Snapshot before = read(c);
            if (!confirmed.matches(before)) return "field_changed";
            GuardedTail.Step change = confirmed.next(target);
            if (change.operation == GuardedTail.Operation.UNSUPPORTED) return "unsupported_edit";
            if (change.operation == GuardedTail.Operation.NONE) {
                sequence++;
                return "confirmed";
            }
            // Arm before invoking Android: even a failed Binder call isn't proof that nothing changed.
            pending = change.after;
            expires = SystemClock.elapsedRealtime() + 9000L;
            boolean queued = change.operation == GuardedTail.Operation.APPEND
                ? c.commitText(change.append, 1)
                : c.deleteSurroundingText(change.removeUtf16, 0);
            return queued ? "submitted" : "uncertain";
        } catch (RuntimeException e) {
            return pending == null ? "unavailable" : "uncertain";
        }
    }

    private static GuardedTail.Snapshot read(InputConnection c) {
        ExtractedText e = c.getExtractedText(new ExtractedTextRequest(), 0);
        return e == null ? null : new GuardedTail.Snapshot(e.text, e.startOffset, e.selectionStart, e.selectionEnd);
    }
}
