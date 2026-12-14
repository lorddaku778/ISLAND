package com.asjohn720.island;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

/** Tap the Island app to turn the Island on or off. */
public class IslandActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow 'Display over other apps' for Island", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) { }
        } else if (IslandService.running) {
            stopService(new Intent(this, IslandService.class));
            Toast.makeText(this, "Island off", Toast.LENGTH_SHORT).show();
        } else {
            try {
                startForegroundService(new Intent(this, IslandService.class));
            } catch (Exception e) {
                Toast.makeText(this, "Could not start Island", Toast.LENGTH_LONG).show();
            }
        }
        finish();
    }
}
