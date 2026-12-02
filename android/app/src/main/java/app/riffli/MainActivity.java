package app.riffli;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Window;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override public void onCreate(Bundle savedInstanceState) {
        registerPlugin(RiffPlugin.class);
        super.onCreate(savedInstanceState);
        styleSystemBars();
        readShare(getIntent());
    }
    private void styleSystemBars() {
        Window w = getWindow();
        int bg = Color.parseColor("#FFFBF5");
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(bg);
        WindowInsetsControllerCompat ctrl = WindowCompat.getInsetsController(w, w.getDecorView());
        if (ctrl != null) {
            ctrl.setAppearanceLightStatusBars(true);
            ctrl.setAppearanceLightNavigationBars(true);
        }
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); readShare(intent); }
    private void readShare(Intent i) {
        if (i != null && Intent.ACTION_SEND.equals(i.getAction()) && "text/plain".equals(i.getType()))
            RiffPlugin.sharedText = i.getStringExtra(Intent.EXTRA_TEXT);
    }
}
