package app.riffli;

import android.content.Intent;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override public void onCreate(Bundle savedInstanceState) {
        registerPlugin(RiffPlugin.class);
        super.onCreate(savedInstanceState);
        readShare(getIntent());
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); readShare(intent); }
    private void readShare(Intent i) {
        if (i != null && Intent.ACTION_SEND.equals(i.getAction()) && "text/plain".equals(i.getType()))
            RiffPlugin.sharedText = i.getStringExtra(Intent.EXTRA_TEXT);
    }
}
