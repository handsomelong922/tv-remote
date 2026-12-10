package dev.tvremote.focused;

import android.app.UiAutomation;
import android.os.Build;
import android.os.Bundle;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.accessibility.AccessibilityNodeInfo;
import java.io.DataInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** Writes only to the explicitly focused editable non-password field. */
public final class FocusedText {
    private static final int MAX = 65536;

    public static void main(String[] args) {
        String status = "not_started";
        try {
            DataInputStream in = new DataInputStream(System.in);
            String previous = readText(in);
            String typed = readText(in);
            if (!previous.isEmpty() || !typed.isEmpty()) status = run(previous, typed, args.length == 1 && "live".equals(args[0]));
        } catch (Throwable ignored) {
            // Do not print exception messages, editor contents, clipboard contents or the supplied text.
        }
        System.out.println(status);
        System.out.flush();
    }

    private static String readText(DataInputStream in) throws Exception {
        int size = in.readInt();
        if (size < 0 || size > MAX) throw new IllegalArgumentException();
        byte[] bytes = new byte[size];
        in.readFully(bytes);
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString();
    }

    private static String run(String previous, String text, boolean live) {
        HandlerThread thread = new HandlerThread("tvr-text");
        UiAutomation automation = null;
        boolean attempted = false;
        thread.start();
        try {
            Class<?> connectionType = Class.forName("android.app.IUiAutomationConnection");
            Object connection = Class.forName("android.app.UiAutomationConnection").getConstructor().newInstance();
            automation = UiAutomation.class.getConstructor(Looper.class, connectionType)
                .newInstance(thread.getLooper(), connection);
            UiAutomation.class.getMethod("connect", int.class).invoke(automation,
                UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
            AccessibilityNodeInfo target = automation.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (target != null && password(target)) return "blocked";
            if (!editable(target)) return "not_started";
            boolean hint = showingHint(target);
            String current = live ? editorText(target) : rawEditorText(target, hint);
            if (current == null) return "not_started"; // an unreported text isn't known to be empty
            int selectionStart = hint ? 0 : target.getTextSelectionStart();
            int selectionEnd = hint ? 0 : target.getTextSelectionEnd();
            SelectionEdit edit = SelectionEdit.apply(current, selectionStart, selectionEnd, previous, text);
            if (edit == null || edit.value.length() > MAX) return "not_started";
            if (!target.refresh()) return "blocked";
            if (!editable(target) || !live && target.getText() == null && !hint) return "blocked";
            if (live) {
                if (!current.equals(editorText(target)) || hint != showingHint(target) ||
                        !hint && (selectionStart != target.getTextSelectionStart() ||
                                  selectionEnd != target.getTextSelectionEnd())) return "not_started";
            } else if (hint) {
                if (!showingHint(target)) return "not_started";
            } else if (!current.contentEquals(target.getText()) ||
                       selectionStart != target.getTextSelectionStart() ||
                       selectionEnd != target.getTextSelectionEnd()) return "not_started";
            Bundle data = new Bundle();
            data.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, edit.value);
            attempted = true;
            if (!target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, data)) return "unconfirmed";
            if (live ? !confirmEdit(target, edit.value) :
                    !target.refresh() || !editable(target) || target.getText() == null ||
                    !edit.value.contentEquals(target.getText())) return "unconfirmed";
            if (supports(target, AccessibilityNodeInfo.ACTION_SET_SELECTION)) {
                Bundle cursor = new Bundle();
                cursor.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, edit.caret);
                cursor.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, edit.caret);
                target.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, cursor);
            }
            return "inserted";
        } catch (Throwable ignored) {
            return attempted ? "unconfirmed" : "not_started";
        } finally {
            if (automation != null) {
                try { UiAutomation.class.getMethod("disconnect").invoke(automation); } catch (Throwable ignored) {}
            }
            thread.quitSafely();
        }
    }

    /** An empty EditText can expose its placeholder as its accessibility text, including immediately after a delete. */
    private static boolean showingHint(AccessibilityNodeInfo node) {
        return Build.VERSION.SDK_INT >= 26 && node.isShowingHintText();
    }

    private static String rawEditorText(AccessibilityNodeInfo target, boolean hint) {
        CharSequence raw = target.getText();
        return hint ? "" : raw == null ? null : raw.toString();
    }

    private static String editorText(AccessibilityNodeInfo node) {
        if (showingHint(node)) return "";
        CharSequence value = node.getText();
        if (value != null) return value.toString();
        // Framework EditText on Android 9 exposes its hint when empty; without a hint that value is null.
        // Never infer emptiness for an unknown/virtual editor, another Android version, or an untyped field.
        int inputClass = node.getInputType() & InputType.TYPE_MASK_CLASS;
        if (Build.VERSION.SDK_INT == 28 && "android.widget.EditText".contentEquals(
                node.getClassName() == null ? "" : node.getClassName()) &&
                inputClass == InputType.TYPE_CLASS_TEXT && !password(node)) return "";
        return null;
    }

    /** Some TVs update the accessibility snapshot asynchronously. Re-read the same node; never replay the write. */
    private static boolean confirmEdit(AccessibilityNodeInfo target, String expected) {
        for (int attempt = 0; attempt < 4; attempt++) {
            if (!target.refresh() || !editable(target)) return false;
            if (expected.equals(editorText(target))) return true;
            if (attempt < 3) SystemClock.sleep(50);
        }
        return false;
    }

    private static boolean editable(AccessibilityNodeInfo target) {
        return target != null && target.isFocused() && target.isVisibleToUser()
            && target.isEnabled() && target.isEditable() && !password(target)
            && supports(target, AccessibilityNodeInfo.ACTION_SET_TEXT);
    }

    private static boolean password(AccessibilityNodeInfo node) {
        if (node.isPassword()) return true;
        int type = node.getInputType();
        int cls = type & InputType.TYPE_MASK_CLASS;
        int variant = type & InputType.TYPE_MASK_VARIATION;
        return cls == InputType.TYPE_CLASS_NUMBER && variant == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            || cls == InputType.TYPE_CLASS_TEXT && (variant == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variant == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || variant == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD);
    }

    private static boolean supports(AccessibilityNodeInfo node, int action) {
        for (AccessibilityNodeInfo.AccessibilityAction item : node.getActionList())
            if (item.getId() == action) return true;
        return false;
    }
}
