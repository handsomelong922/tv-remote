package dev.tvremote.focused;

final class SelectionEdit {
    final String value;
    final int caret;
    private SelectionEdit(String value, int caret) { this.value = value; this.caret = caret; }

    static SelectionEdit apply(String current, int a, int b, String previous, String typed) {
        int start = Math.min(a, b), end = Math.max(a, b);
        if (current.isEmpty() && a == -1 && b == -1) { start = 0; end = 0; }
        if (start < 0 || end > current.length() || splitPair(current, start) || splitPair(current, end)) return null;
        if (!previous.isEmpty()) {
            if (start != end || previous.length() > start) return null;
            start -= previous.length();
            if (splitPair(current, start) || !current.startsWith(previous, start)) return null;
        }
        return new SelectionEdit(current.substring(0, start) + typed + current.substring(end), start + typed.length());
    }

    private static boolean splitPair(String s, int at) {
        return at > 0 && at < s.length() && Character.isHighSurrogate(s.charAt(at - 1)) && Character.isLowSurrogate(s.charAt(at));
    }
}
