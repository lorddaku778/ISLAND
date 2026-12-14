package com.asjohn720.island;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Toast;

/**
 * Tap the Island app to show or hide the Island.
 * If the accessibility service is off (for example after "clear RAM") it is switched
 * back on by itself when WRITE_SECURE_SETTINGS was granted once through ADB.
 */
public class IslandActivity extends Activity {
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        IslandService s = IslandService.instance;
        if (s != null) {
            s.toggleIsland();
        } else if (selfEnable()) {
            // The service starts by itself and shows the Island when it connects.
            Toast.makeText(this, "Island on", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Turn on 'Island' in Accessibility first", Toast.LENGTH_LONG).show();
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) { }
        }
        finish();
    }

    private boolean selfEnable() {
        try {
            if (checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS")
                    != PackageManager.PERMISSION_GRANTED) return false;
            String me = new ComponentName(this, IslandService.class).flattenToString();
            String cur = Settings.Secure.getString(getContentResolver(),
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (cur == null) cur = "";
            boolean has = false;
            for (String p : cur.split(":")) if (p.equalsIgnoreCase(me)) has = true;
            if (!has) {
                String next = cur.isEmpty() ? me : cur + ":" + me;
                if (!Settings.Secure.putString(getContentResolver(),
                        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next)) return false;
            }
            Settings.Secure.putString(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, "1");
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
