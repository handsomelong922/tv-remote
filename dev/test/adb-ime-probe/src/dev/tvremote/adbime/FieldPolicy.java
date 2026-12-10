package dev.tvremote.adbime;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

final class FieldPolicy {
    static boolean editable(int type) {
        return (type & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT;
    }

    static boolean sensitive(int type, int options) {
        int variation = type & InputType.TYPE_MASK_VARIATION;
        return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
            || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            || (options & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0;
    }

    static String decode(String body) {
        if (body == null || body.isEmpty() || body.length() > 5464) return null;
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(body);
            if (bytes.length > 4096) return null;
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            // Newline, carriage return and other controls should never submit or navigate.
            return text.isEmpty() || text.codePoints().anyMatch(Character::isISOControl) ? null : text;
        } catch (IllegalArgumentException | CharacterCodingException invalid) {
            return null;
        }
    }
}
