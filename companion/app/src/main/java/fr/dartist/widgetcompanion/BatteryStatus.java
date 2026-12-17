package fr.dartist.widgetcompanion;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;

/** Niveau de batterie lu depuis l'intent sticky ACTION_BATTERY_CHANGED. */
public final class BatteryStatus {

    /** Pourcentage 0..100, ou -1 si inconnu. */
    public final int percent;
    public final boolean charging;
    public final boolean full;

    private BatteryStatus(int percent, boolean charging, boolean full) {
        this.percent = percent;
        this.charging = charging;
        this.full = full;
    }

    public static BatteryStatus read(Context context) {
        try {
            Intent intent = context.registerReceiver(
                    null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent == null) return new BatteryStatus(-1, false, false);
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            int percent = (level >= 0 && scale > 0)
                    ? Math.round(level * 100f / scale)
                    : -1;
            boolean full = status == BatteryManager.BATTERY_STATUS_FULL;
            boolean charging = status == BatteryManager.BATTERY_STATUS_CHARGING || full;
            return new BatteryStatus(percent, charging, full);
        } catch (Exception e) {
            return new BatteryStatus(-1, false, false);
        }
    }

    /** Libellé français, court en mode compact. */
    public String label(boolean compact) {
        if (percent < 0) {
            return compact ? "Batterie ?" : "Batterie inconnue";
        }
        if (compact) {
            return percent + " %" + (charging ? " ⚡" : "");
        }
        if (full) return "Batterie pleine · " + percent + " %";
        if (charging) return "Batterie " + percent + " % · en charge";
        return "Batterie " + percent + " %";
    }
}
