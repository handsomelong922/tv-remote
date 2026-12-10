package org.BroTech.gege.pilibro;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

public final class RouteFixture extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        show(getIntent());
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        show(intent);
    }
    private void show(Intent intent) {
        TextView view = new TextView(this);
        view.setContentDescription("PiliBro route fixture");
        view.setText(intent.getData().getQueryParameter("keyword"));
        setContentView(view);
    }
}
