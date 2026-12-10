package dev.tvremote.probe;

import android.app.Activity;
import android.os.Bundle;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;

public final class FieldFixture extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        EditText box = new EditText(this);
        boolean password = getIntent().getBooleanExtra("password", false);
        box.setSingleLine(true);
        box.setInputType(InputType.TYPE_CLASS_TEXT | (password ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_NORMAL));
        box.setContentDescription("TV Remote fixture input");
        boolean emptyWithHint = getIntent().getBooleanExtra("emptyWithHint", false);
        boolean plainPrefilled = getIntent().getBooleanExtra("plainPrefilled", false);
        boolean plainEmpty = getIntent().getBooleanExtra("plainEmpty", false);
        if (emptyWithHint) box.setHint("Search placeholder");
        box.setText(plainEmpty ? "" : emptyWithHint || plainPrefilled ? "中文" : "前🙂后");
        layout.addView(box);
        setContentView(layout);
        box.requestFocus();
        if (emptyWithHint || plainPrefilled || plainEmpty) {
            box.setSelection(box.length());
            box.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
                if (focused) box.setSelection(box.length());
            });
        }
        else box.setSelection(1, 3);
        box.post(() -> {
            int variant = box.getInputType() & InputType.TYPE_MASK_VARIATION;
            android.util.Log.i("TvrImeFixture", "focused=" + box.isFocused() + " password=" +
                (variant == InputType.TYPE_TEXT_VARIATION_PASSWORD));
        });
    }
}
