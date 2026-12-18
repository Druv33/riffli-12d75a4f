package app.riffli;

import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.*;

public final class RiffTile extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        Tile tile = getQsTile();
        if (tile == null) return;
        tile.setState(RiffBubbleService.running ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel("Floating Riff");
        if (Build.VERSION.SDK_INT >= 29)
            tile.setSubtitle(RiffBubbleService.running ? "Turn off" : "Turn on");
        tile.updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isLocked()) unlockAndRun(this::toggle);
        else toggle();
    }

    @SuppressWarnings("deprecation")
    private void toggle() {
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(RiffToggleActivity.toggle(this));
        else
            startActivityAndCollapse(
                    new Intent(this, RiffToggleActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
