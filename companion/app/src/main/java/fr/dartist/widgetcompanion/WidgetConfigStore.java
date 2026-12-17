package fr.dartist.widgetcompanion;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

/**
 * Stockage des configurations : une par widget placé ({@code config_<id>}),
 * plus la dernière configuration importée ({@code pending_config}) qui sert
 * de repli pour les widgets placés avant cette version et pour l'ajout
 * depuis le sélecteur de widgets.
 */
public final class WidgetConfigStore {

    private static final String PREFS = "dartist_widgets";
    private static final String KEY_PENDING = "pending_config";
    private static final String KEY_PENDING_TOKEN = "pending_token";
    private static final String KEY_PREFIX = "config_";

    private WidgetConfigStore() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static String newToken() {
        return UUID.randomUUID().toString();
    }

    /** Enregistre la dernière config importée. Un token null efface l'ancien. */
    public static void savePending(Context context, String json, String token) {
        SharedPreferences.Editor editor = prefs(context).edit().putString(KEY_PENDING, json);
        if (token == null) {
            editor.remove(KEY_PENDING_TOKEN);
        } else {
            editor.putString(KEY_PENDING_TOKEN, token);
        }
        editor.apply();
    }

    public static String loadPending(Context context) {
        return prefs(context).getString(KEY_PENDING, null);
    }

    public static String loadPendingToken(Context context) {
        return prefs(context).getString(KEY_PENDING_TOKEN, null);
    }

    public static void clearPendingToken(Context context) {
        prefs(context).edit().remove(KEY_PENDING_TOKEN).apply();
    }

    public static void saveForWidget(Context context, int widgetId, String json) {
        prefs(context).edit().putString(KEY_PREFIX + widgetId, json).apply();
    }

    /**
     * Config d'un widget précis, avec repli sur la dernière config importée
     * (migration des widgets placés par l'ancienne version, qui ne connaissait
     * que {@code pending_config}).
     */
    public static String loadForWidget(Context context, int widgetId) {
        String json = prefs(context).getString(KEY_PREFIX + widgetId, null);
        return json != null ? json : loadPending(context);
    }

    public static boolean hasOwnConfig(Context context, int widgetId) {
        return prefs(context).contains(KEY_PREFIX + widgetId);
    }

    public static void clearForWidget(Context context, int widgetId) {
        prefs(context).edit().remove(KEY_PREFIX + widgetId).apply();
    }

    /** Applique une config à tous les widgets donnés. Retourne leur nombre. */
    public static int applyToWidgets(Context context, int[] widgetIds, String json) {
        if (widgetIds == null) return 0;
        SharedPreferences.Editor editor = prefs(context).edit();
        for (int id : widgetIds) {
            editor.putString(KEY_PREFIX + id, json);
        }
        editor.apply();
        return widgetIds.length;
    }
}
