package fr.dartist.widgetcompanion;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

/**
 * Fournisseur du widget. Chaque widget placé a sa propre configuration ;
 * le rendu est délégué à {@link WidgetRenderer}.
 */
public class DartistWidgetProvider extends AppWidgetProvider {

    /**
     * Callback de requestPinAppWidget : Android ajoute l'id du widget
     * épinglé. Le token à usage unique empêche une autre application de
     * lier une configuration à un widget à notre place.
     */
    public static final String ACTION_WIDGET_PINNED =
            "fr.dartist.widgetcompanion.ACTION_WIDGET_PINNED";
    public static final String EXTRA_PIN_TOKEN = "pin_token";

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            WidgetRenderer.updateWidget(context, id);
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                          int widgetId, Bundle newOptions) {
        // Redimensionnement : re-rendu adapté à la nouvelle taille.
        manager.updateAppWidget(widgetId, WidgetRenderer.build(context, widgetId, newOptions));
    }

    @Override
    public void onDeleted(Context context, int[] ids) {
        for (int id : ids) {
            WidgetConfigStore.clearForWidget(context, id);
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_WIDGET_PINNED.equals(action)) {
            int widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
            String token = intent.getStringExtra(EXTRA_PIN_TOKEN);
            String expected = WidgetConfigStore.loadPendingToken(context);
            String pending = WidgetConfigStore.loadPending(context);
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID
                    && token != null && token.equals(expected) && pending != null) {
                WidgetConfigStore.saveForWidget(context, widgetId, pending);
                WidgetConfigStore.clearPendingToken(context);
                WidgetRenderer.updateWidget(context, widgetId);
            }
            return;
        }
        if (Intent.ACTION_POWER_CONNECTED.equals(action)
                || Intent.ACTION_POWER_DISCONNECTED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_LOCALE_CHANGED.equals(action)) {
            // Batterie branchée/débranchée, minuit, changement d'heure,
            // de fuseau ou de langue : la date et la batterie se rafraîchissent.
            // (L'heure elle-même est gérée par le TextClock du layout.)
            WidgetRenderer.updateAll(context);
            return;
        }
        super.onReceive(context, intent);
    }
}
