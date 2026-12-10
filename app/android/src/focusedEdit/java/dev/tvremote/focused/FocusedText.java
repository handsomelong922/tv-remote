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
import java.util.ArrayList;
import java.util.List;

/** Writes only to the explicitly focused editable non-password field. */
public final class FocusedText {
    private static final int MAX = 65536;

    public static void main(String[] args) {
        String status = "not_started";
        try {
            DataInputStream in = new DataInputStream(System.in);
            String previous = readText(in);
            String typed = readText(in);
            int count = in.readInt();
            if (count < 0 || count > 256) throw new IllegalArgumentException();
            List<String> alternatives = new ArrayList<>(count);
            for (int i = 0; i < count; i++) alternatives.add(readText(in));
            if (!previous.isEmpty() || !typed.isEmpty() || !alternatives.isEmpty())
                status = run(previous, alternatives, typed, args.length == 1 && "live".equals(args[0]));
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

    private static String run(String previous, List<String> alternatives, String text, boolean live) {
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
            boolean hint = Build.VERSION.SDK_INT >= 26 && target.isShowingHintText();
            String className = target.getClassName() == null ? "" : target.getClassName().toString();
            String current = FocusedTextPolicy.readText(Build.VERSION.SDK_INT, className, hint,
                target.getText(), target.getInputType(), live);
            if (current == null) return "not_started"; // an unreported text isn't known to be empty
            int selectionStart = hint ? 0 : target.getTextSelectionStart();
            int selectionEnd = hint ? 0 : target.getTextSelectionEnd();
            SelectionEdit edit = SelectionEdit.apply(current, selectionStart, selectionEnd, previous, alternatives, text);
            if (edit == null || edit.value.length() > MAX) return "not_started";
            if (!target.refresh()) return "blocked";
            if (!editable(target)) return "blocked";
            boolean refreshedHint = Build.VERSION.SDK_INT >= 26 && target.isShowingHintText();
            String refreshed = FocusedTextPolicy.readText(Build.VERSION.SDK_INT,
                target.getClassName() == null ? "" : target.getClassName().toString(),
                refreshedHint, target.getText(), target.getInputType(), live);
            if (refreshed == null) return "blocked";
            if (hint) {
                if (!refreshedHint) return "not_started";
            } else if (!current.equals(refreshed) ||
                    selectionStart != target.getTextSelectionStart() || selectionEnd != target.getTextSelectionEnd()) {
                return "not_started";
            }
            if (live && edit.value.equals(current)) return "inserted"; // The TV already reflects this live target; do not write it again.
            Bundle data = new Bundle();
            data.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, edit.value);
            attempted = true;
            boolean accepted = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, data);
            if (live) {
                // A false action result or stale snapshot is not proof that the TV did not change.
                if (!confirmLive(target, edit.value)) return "unconfirmed";
            } else if (!accepted || !target.refresh() || !editable(target) ||
                    target.getText() == null || !edit.value.contentEquals(target.getText())) return "unconfirmed";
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

    /** Live edits poll only the same focused node; a later edit reconciles if its value stays unknown. */
    private static boolean confirmLive(AccessibilityNodeInfo target, String expected) {
        for (int attempt = 0; attempt < 9; attempt++) {
            if (!target.refresh() || !editable(target)) return false;
            boolean hint = Build.VERSION.SDK_INT >= 26 && target.isShowingHintText();
            if (FocusedTextPolicy.matches(Build.VERSION.SDK_INT,
                target.getClassName() == null ? "" : target.getClassName().toString(),
                hint, target.getText(), target.getInputType(), expected, true)) return true;
            if (attempt < 8) SystemClock.sleep(50);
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
