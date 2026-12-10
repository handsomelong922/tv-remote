package dev.tvremote.focused;

/** Narrow Android 9 text-readback rules for live typing; unknown or password editors stay unknown. */
final class FocusedTextPolicy {
    private static final int TYPE_MASK_CLASS = 0x0f;
    private static final int TYPE_CLASS_TEXT = 0x01;
    private static final int TYPE_MASK_VARIATION = 0x0ff0;

    private FocusedTextPolicy() {}

    static String readText(int sdk, String className, boolean showingHint, CharSequence shown,
                           int inputType, boolean live) {
        if (showingHint) return "";
        if (shown != null) return shown.toString();
        int variation = inputType & TYPE_MASK_VARIATION;
        boolean textPassword = variation == 0x80 || variation == 0x90 || variation == 0xe0;
        if (live && sdk == 28 && "android.widget.EditText".equals(className) &&
                (inputType & TYPE_MASK_CLASS) == TYPE_CLASS_TEXT && !textPassword) return "";
        return null;
    }

    static boolean matches(int sdk, String className, boolean showingHint, CharSequence shown,
                           int inputType, String expected, boolean live) {
        String actual = readText(sdk, className, showingHint, shown, inputType, live);
        return actual != null && expected.contentEquals(actual);
    }
}
