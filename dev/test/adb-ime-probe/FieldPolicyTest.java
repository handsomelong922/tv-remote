package dev.tvremote.adbime;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
public final class FieldPolicyTest {
    private static String encode(String data) {
        return Base64.getUrlEncoder().encodeToString(data.getBytes(StandardCharsets.UTF_8));
    }
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        var mixed = "你好ABC123🙂 !? \"'";
        check(mixed.equals(FieldPolicy.decode(encode(mixed))), "Unicode, punctuation and spaces");
        for (var bad : new String[]{null, "", "!", "_w", encode("a\nb"), encode("x\0y"), encode("啊".repeat(1366))})
            check(FieldPolicy.decode(bad) == null, "invalid payload must not be committed");
        check(FieldPolicy.decode(encode("a".repeat(4096))) != null, "bound");
        check(!FieldPolicy.editable(InputType.TYPE_NULL) && !FieldPolicy.editable(InputType.TYPE_CLASS_NUMBER), "non-text editor");
        check(FieldPolicy.editable(InputType.TYPE_CLASS_TEXT), "text editor");
        for (int variation : new int[]{InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD})
            check(FieldPolicy.sensitive(InputType.TYPE_CLASS_TEXT | variation, 0), "password");
        check(FieldPolicy.sensitive(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING), "private field");
        check(!FieldPolicy.sensitive(InputType.TYPE_CLASS_TEXT, 0), "ordinary text field");
        System.out.println("Input bridge policy checks passed.");
    }
}
