package dev.tvremote.adbime;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Configure or restore only through user-operated Android system screens. */
public final class SetupScreen extends Activity {
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        boolean zh = getResources().getConfiguration().getLocales().get(0).getLanguage().equals("zh");
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(getResources().getDisplayMetrics().density * 24);
        panel.setPadding(padding, padding, padding, padding);
        TextView explanation = new TextView(this);
        explanation.setText(zh
            ? "先在系统设置启用 TV Remote Input，再切换过去。试完可切回原来的输入法。此组件不会自行切换。"
            : "Enable TV Remote Input in Android settings, then choose it. Switch back to your usual keyboard when done. This app never switches it for you.");
        panel.addView(explanation);
        Button enable = new Button(this);
        enable.setText(zh ? "打开系统输入法设置" : "Open keyboard settings");
        enable.setOnClickListener(v -> {
            Intent settings = new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS);
            try { startActivity(settings); }
            catch (android.content.ActivityNotFoundException e) {
                android.widget.Toast.makeText(this, zh ? "请从电视系统设置打开键盘与输入法。"
                    : "Open keyboard settings from the TV's system settings.", android.widget.Toast.LENGTH_LONG).show();
            }
        });
        panel.addView(enable);
        Button pick = new Button(this);
        pick.setText(zh ? "选择输入法／切回原输入法" : "Select or restore a keyboard");
        pick.setOnClickListener(v -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        panel.addView(pick);
        setContentView(panel);
        enable.requestFocus();
    }
}
