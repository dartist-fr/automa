package fr.dartist.widgetcompanion;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Construit les RemoteViews d'un widget à partir de sa configuration.
 * Le fond (couleur, opacité, arrondi, effet verre) est dessiné en bitmap,
 * car RemoteViews ne permet pas de modifier un drawable de forme.
 * Les actions de clic sont fixes et sûres : elles ne viennent jamais du JSON.
 */
public final class WidgetRenderer {

    private WidgetRenderer() {
    }

    public static int[] placedWidgetIds(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        return manager.getAppWidgetIds(new ComponentName(context, DartistWidgetProvider.class));
    }

    public static void updateAll(Context context) {
        for (int id : placedWidgetIds(context)) {
            updateWidget(context, id);
        }
    }

    public static void updateWidget(Context context, int widgetId) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        Bundle options = null;
        try {
            options = manager.getAppWidgetOptions(widgetId);
        } catch (Exception ignored) {
            // Options indisponibles : tailles par défaut.
        }
        manager.updateAppWidget(widgetId, build(context, widgetId, options));
    }

    public static RemoteViews build(Context context, int widgetId, Bundle options) {
        WidgetConfig config = loadConfig(context, widgetId);
        int widthDp = optionDp(options, AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 220);
        int heightDp = optionDp(options, AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 110);
        boolean compactHeight = heightDp < 85;
        boolean veryCompactHeight = heightDp < 70;
        boolean compactWidth = widthDp < 150;
        boolean large = widthDp >= 300;

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.dartist_widget);

        views.setImageViewBitmap(R.id.widget_background_image,
                backgroundBitmap(context, config, widthDp, heightDp));

        // Titre
        views.setTextViewText(R.id.widget_title, config.name.toUpperCase(Locale.ROOT));
        views.setTextColor(R.id.widget_title, config.accentColor);
        views.setViewVisibility(R.id.widget_title,
                config.showTitle && !compactHeight ? View.VISIBLE : View.GONE);

        // Heure : le TextClock du layout se met à jour tout seul, on ne
        // touche pas à son texte (l'ancienne version l'écrasait).
        views.setTextColor(R.id.widget_time, config.textColor);
        views.setTextViewTextSize(R.id.widget_time, TypedValue.COMPLEX_UNIT_SP,
                compactWidth ? 24f : (large ? 42f : 32f));
        views.setViewVisibility(R.id.widget_time,
                config.showTime ? View.VISIBLE : View.GONE);

        // Date
        String date = new SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(new Date());
        if (!date.isEmpty()) {
            date = date.substring(0, 1).toUpperCase(Locale.getDefault()) + date.substring(1);
        }
        views.setTextViewText(R.id.widget_date, date);
        views.setTextColor(R.id.widget_date, config.secondaryTextColor());
        views.setTextViewTextSize(R.id.widget_date, TypedValue.COMPLEX_UNIT_SP, large ? 13f : 11f);
        views.setViewVisibility(R.id.widget_date,
                config.showDate ? View.VISIBLE : View.GONE);

        // Batterie
        BatteryStatus battery = BatteryStatus.read(context);
        views.setTextViewText(R.id.widget_battery, battery.label(compactWidth));
        views.setTextColor(R.id.widget_battery,
                battery.charging ? config.accentColor : config.secondaryTextColor());
        views.setTextViewTextSize(R.id.widget_battery, TypedValue.COMPLEX_UNIT_SP, large ? 13f : 11f);
        boolean showBattery = config.showBattery && !(veryCompactHeight && config.showDate);
        views.setViewVisibility(R.id.widget_battery, showBattery ? View.VISIBLE : View.GONE);

        // Clics : zones fixes, intents système uniquement, repli companion.
        views.setOnClickPendingIntent(R.id.widget_root,
                clickIntent(context, widgetId, 0, companionIntent(context)));
        views.setOnClickPendingIntent(R.id.widget_time,
                clickIntent(context, widgetId, 1, clockIntent(context)));
        views.setOnClickPendingIntent(R.id.widget_date,
                clickIntent(context, widgetId, 2, calendarIntent(context)));
        views.setOnClickPendingIntent(R.id.widget_battery,
                clickIntent(context, widgetId, 3, batteryIntent(context)));

        return views;
    }

    private static WidgetConfig loadConfig(Context context, int widgetId) {
        String json = WidgetConfigStore.loadForWidget(context, widgetId);
        if (json == null) return WidgetConfig.defaults();
        try {
            return WidgetConfig.parse(json);
        } catch (WidgetConfig.ConfigException e) {
            // Config stockée illisible : rendu par défaut, jamais de crash.
            return WidgetConfig.defaults();
        }
    }

    private static int optionDp(Bundle options, String key, int fallback) {
        if (options == null) return fallback;
        int value = options.getInt(key, 0);
        return value > 0 ? value : fallback;
    }

    private static Bitmap backgroundBitmap(Context context, WidgetConfig config,
                                           int widthDp, int heightDp) {
        float density = context.getResources().getDisplayMetrics().density;
        // Bitmap borné pour rester loin de la limite de transaction RemoteViews.
        int widthPx = clamp(Math.round(widthDp * density), 160, 880);
        int heightPx = clamp(Math.round(heightDp * density), 100, 560);
        float radiusPx = Math.min(config.cornerRadiusDp * density,
                Math.min(widthPx, heightPx) / 2f);

        Bitmap bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        float inset = Math.max(1f, density); // place pour le contour
        RectF rect = new RectF(inset, inset, widthPx - inset, heightPx - inset);

        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(config.backgroundColorWithOpacity());
        canvas.drawRoundRect(rect, radiusPx, radiusPx, fill);

        if (config.glass) {
            // Approximation de l'effet verre : voile clair en dégradé
            // + reflet en haut. Le vrai flou du fond d'écran n'est pas
            // possible dans un widget RemoteViews.
            Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
            sheen.setShader(new LinearGradient(0, 0, 0, heightPx,
                    0x40FFFFFF, 0x08FFFFFF, Shader.TileMode.CLAMP));
            canvas.drawRoundRect(rect, radiusPx, radiusPx, sheen);
            Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
            highlight.setColor(0x66FFFFFF);
            highlight.setStrokeWidth(Math.max(1f, density));
            highlight.setStyle(Paint.Style.STROKE);
            float y = inset + highlight.getStrokeWidth();
            canvas.drawLine(rect.left + radiusPx * 0.7f, y,
                    rect.right - radiusPx * 0.7f, y, highlight);
        }

        Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Math.max(1f, density));
        int accent = config.accentColor;
        stroke.setColor((accent & 0x00FFFFFF) | (0x55 << 24));
        canvas.drawRoundRect(rect, radiusPx, radiusPx, stroke);

        return bitmap;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static PendingIntent clickIntent(Context context, int widgetId, int zone, Intent intent) {
        intent.setData(Uri.parse("dartistwidget://click/" + widgetId + "/" + zone));
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(context, widgetId * 10 + zone, intent, flags);
    }

    private static Intent companionIntent(Context context) {
        Intent intent = new Intent(context, ImportActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return intent;
    }

    private static Intent clockIntent(Context context) {
        Intent intent = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return resolves(context, intent) ? intent : companionIntent(context);
    }

    private static Intent calendarIntent(Context context) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setData(Uri.parse("content://com.android.calendar/time/"
                + System.currentTimeMillis()));
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (resolves(context, intent)) return intent;
        Intent category = new Intent(Intent.ACTION_MAIN);
        category.addCategory(Intent.CATEGORY_APP_CALENDAR);
        category.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return resolves(context, category) ? category : companionIntent(context);
    }

    private static Intent batteryIntent(Context context) {
        Intent intent = new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (resolves(context, intent)) return intent;
        Intent settings = new Intent(Settings.ACTION_SETTINGS);
        settings.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return resolves(context, settings) ? settings : companionIntent(context);
    }

    private static boolean resolves(Context context, Intent intent) {
        try {
            return context.getPackageManager().resolveActivity(intent, 0) != null;
        } catch (Exception e) {
            return false;
        }
    }
}
