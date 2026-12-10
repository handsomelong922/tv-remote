package dev.tvremote.adbime;

/** Owns only the suffix sent from this phone session, not the surrounding TV text. */
final class GuardedTail {
    private static final int CONTEXT = 16;
    final int anchor;
    final String prefix;
    final String suffix;
    final String owned;

    enum Operation { APPEND, DELETE, NONE, UNSUPPORTED }
    static final class Step {
        final Operation operation;
        final String append;
        final int removeUtf16;
        final GuardedTail after;
        Step(Operation operation, String append, int removeUtf16, GuardedTail after) {
            this.operation = operation;
            this.append = append;
            this.removeUtf16 = removeUtf16;
            this.after = after;
        }
    }

    static final class Snapshot {
        final String text;
        final int offset, start, end;
        Snapshot(CharSequence text, int offset, int start, int end) {
            this.text = text == null ? null : text.toString();
            this.offset = offset;
            this.start = start;
            this.end = end;
        }
        boolean usable() {
            return text != null && offset >= 0 && start >= 0 && end == start && end <= text.length()
                && offset <= Integer.MAX_VALUE - text.length() && boundary(text, start);
        }
    }

    static GuardedTail begin(Snapshot s) {
        if (s == null || !s.usable()) return null;
        // Retain a small amount of context only inside the TV process. No field text leaves the TV.
        return new GuardedTail(s.offset + s.start,
            s.text.substring(Math.max(0, s.start - CONTEXT), s.start),
            s.text.substring(s.start, Math.min(s.text.length(), s.start + CONTEXT)), "");
    }

    private GuardedTail(int anchor, String prefix, String suffix, String owned) {
        this.anchor = anchor;
        this.prefix = prefix;
        this.suffix = suffix;
        this.owned = owned;
    }

    boolean matches(Snapshot s) {
        if (s == null || !s.usable() || anchor > Integer.MAX_VALUE - owned.length()
            || s.offset + s.end != anchor + owned.length()) return false;
        int ownedStart = s.start - owned.length();
        if (ownedStart < prefix.length() || s.end > s.text.length() - suffix.length()) return false;
        return s.text.regionMatches(ownedStart - prefix.length(), prefix, 0, prefix.length())
            && s.text.regionMatches(ownedStart, owned, 0, owned.length())
            && s.text.regionMatches(s.end, suffix, 0, suffix.length());
    }

    Step next(String desired) {
        GuardedTail after = new GuardedTail(anchor, prefix, suffix, desired);
        if (desired.equals(owned)) return new Step(Operation.NONE, "", 0, this);
        if (desired.startsWith(owned) && boundary(desired, owned.length()))
            return new Step(Operation.APPEND, desired.substring(owned.length()), 0, after);
        if (owned.startsWith(desired) && boundary(owned, desired.length()))
            return new Step(Operation.DELETE, "", owned.length() - desired.length(), after);
        return new Step(Operation.UNSUPPORTED, "", 0, this);
    }

    private static boolean boundary(String text, int at) {
        return at == 0 || at == text.length() ||
            !Character.isHighSurrogate(text.charAt(at - 1)) || !Character.isLowSurrogate(text.charAt(at));
    }
}
