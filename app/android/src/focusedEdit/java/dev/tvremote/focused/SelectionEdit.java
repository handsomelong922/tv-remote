package dev.tvremote.focused;

import java.util.List;

final class SelectionEdit {
    final String value;
    final int caret;
    private SelectionEdit(String value, int caret) { this.value = value; this.caret = caret; }

    static SelectionEdit apply(String current, int a, int b, String previous, String typed) {
        return apply(current, a, b, previous, java.util.Collections.<String>emptyList(), typed);
    }

    /** In a reconciliation the caller orders longer, known field states before the empty-state fallback. */
    static SelectionEdit apply(String current, int a, int b, String previous, List<String> alternatives, String typed) {
        int start = Math.min(a, b), end = Math.max(a, b);
        if (current.isEmpty() && a == -1 && b == -1) { start = 0; end = 0; }
        if (start < 0 || end > current.length() || splitPair(current, start) || splitPair(current, end)) return null;
        for (int i = -1; i < alternatives.size(); i++) {
            String candidate = i < 0 ? previous : alternatives.get(i);
            if (candidate == null) continue;
            int from = start - candidate.length();
            if (from < 0 || splitPair(current, from) || !current.startsWith(candidate, from)) continue;
            if (!candidate.isEmpty() && start != end) continue;
            return new SelectionEdit(current.substring(0, from) + typed + current.substring(end), from + typed.length());
        }
        return null;
    }

    private static boolean splitPair(String s, int at) {
        return at > 0 && at < s.length() && Character.isHighSurrogate(s.charAt(at - 1)) && Character.isLowSurrogate(s.charAt(at));
    }
}
