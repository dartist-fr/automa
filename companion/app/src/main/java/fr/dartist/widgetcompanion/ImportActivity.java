package fr.dartist.widgetcompanion;

import android.app.Activity;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Écran principal du companion : import d'une configuration du Studio
 * Widgets (deep link ou partage JSON), aperçu, exemples intégrés, ajout à
 * l'écran d'accueil. Sert aussi d'activité de configuration quand le widget
 * est ajouté depuis le sélecteur Android (ACTION_APPWIDGET_CONFIGURE).
 */
public class ImportActivity extends Activity {

    private String configJson;
    private WidgetConfig config;
    private String errorMessage;
    private boolean configureMode;
    private int configureWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;

    // État de la mise à jour directe (conservé quand l'écran est reconstruit)
    private String updateStatus =
            "Vérifie si une version plus récente est publiée sur GitHub.";
    private UpdateInfo availableUpdate;
    private boolean updateBusy;
    private File downloadedApk;
    private boolean installLaunched;
    private TextView updateStatusView;
    private Button updateButton;

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        // En mode configuration, annuler tant que l'utilisateur n'a pas validé.
        setResult(RESULT_CANCELED);
        handleIntent(getIntent());
        showScreen();
        // Vérification discrète à l'ouverture, sans bloquer l'écran :
        // en cas d'échec (hors-ligne, rien de publié), aucun message.
        if (!configureMode) startUpdateCheck(false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Retour des réglages « installer des applis inconnues » :
        // si l'autorisation vient d'être accordée, enchaîner l'installation.
        if (downloadedApk != null && !installLaunched && UpdateManager.canInstall(this)) {
            tryInstall();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
        showScreen();
    }

    // ------------------------------------------------------------------ import

    private void handleIntent(Intent intent) {
        configureMode = AppWidgetManager.ACTION_APPWIDGET_CONFIGURE.equals(intent.getAction());
        configureWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        errorMessage = null;
        try {
            String raw = extractRawJson(intent);
            if (raw != null) {
                applyImportedJson(raw);
            }
        } catch (WidgetConfig.ConfigException e) {
            errorMessage = e.getMessage();
        } catch (Exception e) {
            errorMessage = "Configuration impossible à importer : " + e.getMessage();
        }
        if (configJson == null) {
            String pending = WidgetConfigStore.loadPending(this);
            if (pending != null) {
                try {
                    config = WidgetConfig.parse(pending);
                    configJson = pending;
                } catch (WidgetConfig.ConfigException ignored) {
                    // Ancienne config illisible : on repart sans config.
                }
            }
        }
    }

    private String extractRawJson(Intent intent) throws Exception {
        if (Intent.ACTION_VIEW.equals(intent.getAction())) {
            Uri uri = intent.getData();
            if (uri == null) return null;
            String encoded = uri.getQueryParameter("data");
            if (encoded == null) return null;
            // Le base64url venu d'un site web est souvent sans padding « = ».
            String padded = encoded.trim();
            while (padded.length() % 4 != 0) padded += "=";
            byte[] decoded = Base64.decode(padded, Base64.URL_SAFE | Base64.NO_WRAP);
            if (decoded.length > WidgetConfig.MAX_JSON_LENGTH) {
                throw new WidgetConfig.ConfigException(
                        "Configuration trop volumineuse (maximum "
                                + WidgetConfig.MAX_JSON_LENGTH + " caractères).");
            }
            return new String(decoded, StandardCharsets.UTF_8);
        }
        if (Intent.ACTION_SEND.equals(intent.getAction())) {
            Uri stream = streamExtra(intent);
            if (stream != null) {
                return readStreamCapped(stream);
            }
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            if (text != null && text.length() > WidgetConfig.MAX_JSON_LENGTH) {
                throw new WidgetConfig.ConfigException(
                        "Configuration trop volumineuse (maximum "
                                + WidgetConfig.MAX_JSON_LENGTH + " caractères).");
            }
            return text;
        }
        return null;
    }

    private Uri streamExtra(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
        }
        Object extra = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        return extra instanceof Uri ? (Uri) extra : null;
    }

    private String readStreamCapped(Uri uri) throws Exception {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
                if (out.size() > WidgetConfig.MAX_JSON_LENGTH) {
                    throw new WidgetConfig.ConfigException(
                            "Configuration trop volumineuse (maximum "
                                    + WidgetConfig.MAX_JSON_LENGTH + " caractères).");
                }
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private void applyImportedJson(String raw) throws WidgetConfig.ConfigException {
        WidgetConfig parsed = WidgetConfig.parse(raw);
        config = parsed;
        configJson = raw;
        WidgetConfigStore.savePending(this, raw, null);
    }

    // ------------------------------------------------------------------ écran

    private void showScreen() {
        int pad = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dp(28), pad, pad);
        root.setBackgroundColor(0xFF10151B);

        TextView title = text("Dartist Widgets", 26, 0xFFFFFFFF, true);
        root.addView(title);
        root.addView(text("Companion " + UpdateManager.installedVersionName(this)
                + " · widgets du Studio Dartist", 13, 0xFF8A97A5, false));

        if (errorMessage != null) {
            TextView error = text("⚠ " + errorMessage, 15, 0xFFFF9E8A, false);
            error.setPadding(0, dp(16), 0, 0);
            root.addView(error);
        }

        if (config != null) {
            TextView received = text(
                    (configureMode ? "Configuration du nouveau widget : "
                            : "Configuration reçue : ") + config.name,
                    16, 0xFFD0D7DE, false);
            received.setPadding(0, dp(18), 0, dp(10));
            root.addView(received);
            root.addView(previewCard(config));
            for (String warning : config.warnings) {
                TextView w = text("• " + warning, 13, 0xFFFFD28A, false);
                w.setPadding(0, dp(6), 0, 0);
                root.addView(w);
            }
        } else if (errorMessage == null) {
            TextView info = text("Ouvre une configuration depuis le Studio Widgets, "
                    + "ou choisis un exemple ci-dessous pour tester.", 15, 0xFFD0D7DE, false);
            info.setPadding(0, dp(18), 0, 0);
            root.addView(info);
        }

        int placed = WidgetRenderer.placedWidgetIds(this).length;

        if (configureMode) {
            Button validate = button("Valider ce widget");
            validate.setEnabled(config != null
                    && configureWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID);
            validate.setOnClickListener(v -> validateConfigure());
            addWithMargin(root, validate);
        } else {
            Button add = button("Ajouter à l'écran d'accueil");
            add.setEnabled(config != null);
            add.setOnClickListener(v -> pinWidget());
            addWithMargin(root, add);

            Button apply = button(placed == 0
                    ? "Appliquer aux widgets placés (aucun pour l'instant)"
                    : "Appliquer aux " + placed + " widget(s) placé(s)");
            apply.setEnabled(config != null && placed > 0);
            apply.setOnClickListener(v -> applyToPlaced());
            addWithMargin(root, apply);
        }

        if (!configureMode) {
            TextView updateTitle = text("Mise à jour de l'appli", 15, 0xFFD0D7DE, true);
            updateTitle.setPadding(0, dp(22), 0, dp(4));
            root.addView(updateTitle);
            updateStatusView = text(updateStatus, 13, 0xFF8A97A5, false);
            root.addView(updateStatusView);
            updateButton = button(updateButtonLabel());
            updateButton.setEnabled(!updateBusy);
            updateButton.setOnClickListener(v -> onUpdateButton());
            addWithMargin(root, updateButton);
        } else {
            updateStatusView = null;
            updateButton = null;
        }

        TextView examplesTitle = text("Tester sans le Studio :", 15, 0xFFD0D7DE, true);
        examplesTitle.setPadding(0, dp(22), 0, dp(4));
        root.addView(examplesTitle);
        for (int i = 0; i < ExampleConfigs.JSON.length; i++) {
            final int index = i;
            Button example = button(ExampleConfigs.LABELS[i]);
            example.setOnClickListener(v -> selectExample(index));
            addWithMargin(root, example);
        }

        TextView help = text("Chaque widget garde sa propre configuration : "
                + "tu peux en placer plusieurs avec des styles différents. "
                + "Toucher l'heure ouvre l'horloge, la date le calendrier, "
                + "la batterie les réglages batterie.", 13, 0xFF8A97A5, false);
        help.setPadding(0, dp(22), 0, 0);
        root.addView(help);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
    }

    /** Aperçu visuel fidèle aux couleurs, à l'arrondi et aux infos choisies. */
    private View previewCard(WidgetConfig cfg) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        GradientDrawable background = new GradientDrawable();
        background.setColor(cfg.backgroundColorWithOpacity());
        background.setCornerRadius(cfg.cornerRadiusDp * getResources().getDisplayMetrics().density);
        background.setStroke(Math.max(1, dp(1)),
                (cfg.accentColor & 0x00FFFFFF) | (0x55 << 24));
        card.setBackground(background);

        if (cfg.showTitle) {
            card.addView(text(cfg.name.toUpperCase(Locale.ROOT), 11, cfg.accentColor, true));
        }
        if (cfg.showTime) {
            String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
            card.addView(text(time, 34, cfg.textColor, true));
        }
        if (cfg.showDate) {
            String date = new SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(new Date());
            if (!date.isEmpty()) {
                date = date.substring(0, 1).toUpperCase(Locale.getDefault()) + date.substring(1);
            }
            card.addView(text(date, 13, cfg.secondaryTextColor(), false));
        }
        if (cfg.showBattery) {
            BatteryStatus battery = BatteryStatus.read(this);
            card.addView(text(battery.label(false), 13,
                    battery.charging ? cfg.accentColor : cfg.secondaryTextColor(), false));
        }
        return card;
    }

    private TextView text(String value, int sizeSp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(sizeSp);
        view.setTextColor(color);
        if (bold) view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        return view;
    }

    private Button button(String label) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        return button;
    }

    private void addWithMargin(LinearLayout root, View view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        root.addView(view, params);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    // ------------------------------------------------------------------ actions

    private void selectExample(int index) {
        try {
            applyImportedJson(ExampleConfigs.JSON[index]);
            errorMessage = null;
        } catch (WidgetConfig.ConfigException e) {
            errorMessage = e.getMessage();
        }
        showScreen();
    }

    private void pinWidget() {
        if (configJson == null) return;
        AppWidgetManager manager = getSystemService(AppWidgetManager.class);
        ComponentName provider = new ComponentName(this, DartistWidgetProvider.class);
        if (Build.VERSION.SDK_INT >= 26 && manager.isRequestPinAppWidgetSupported()) {
            // Token à usage unique : le callback liera cette config à l'id
            // du widget épinglé, et à lui seul.
            String token = WidgetConfigStore.newToken();
            WidgetConfigStore.savePending(this, configJson, token);
            Intent callbackIntent = new Intent(this, DartistWidgetProvider.class);
            callbackIntent.setAction(DartistWidgetProvider.ACTION_WIDGET_PINNED);
            callbackIntent.putExtra(DartistWidgetProvider.EXTRA_PIN_TOKEN, token);
            PendingIntent callback = PendingIntent.getBroadcast(
                    this, 0, callbackIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            boolean requested = manager.requestPinAppWidget(provider, null, callback);
            Toast.makeText(this, requested
                            ? "Valide la demande affichée par Android."
                            : "Demande refusée par le lanceur : ajoute le widget "
                            + "Dartist depuis le sélecteur de widgets.",
                    Toast.LENGTH_LONG).show();
        } else {
            Toast.makeText(this, "Ton lanceur Android ne prend pas en charge l'ajout direct. "
                    + "Ajoute le widget Dartist depuis le sélecteur de widgets : "
                    + "cette configuration te sera proposée.", Toast.LENGTH_LONG).show();
        }
    }

    private void applyToPlaced() {
        if (configJson == null) return;
        int[] ids = WidgetRenderer.placedWidgetIds(this);
        int count = WidgetConfigStore.applyToWidgets(this, ids, configJson);
        WidgetRenderer.updateAll(this);
        Toast.makeText(this, count == 0
                        ? "Aucun widget placé pour l'instant."
                        : "Configuration appliquée à " + count + " widget(s).",
                Toast.LENGTH_LONG).show();
        showScreen();
    }

    private void validateConfigure() {
        if (configJson == null
                || configureWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return;
        }
        WidgetConfigStore.saveForWidget(this, configureWidgetId, configJson);
        WidgetRenderer.updateWidget(this, configureWidgetId);
        Intent result = new Intent();
        result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, configureWidgetId);
        setResult(RESULT_OK, result);
        finish();
    }

    // ------------------------------------------------- mise à jour directe

    private String updateButtonLabel() {
        if (updateBusy) return "Mise à jour en cours…";
        if (downloadedApk != null) return "Installer la mise à jour";
        if (availableUpdate != null) {
            return "Télécharger et installer la " + availableUpdate.version;
        }
        return "Mettre à jour l'appli";
    }

    private void refreshUpdateUi() {
        if (updateStatusView != null) updateStatusView.setText(updateStatus);
        if (updateButton != null) {
            updateButton.setText(updateButtonLabel());
            updateButton.setEnabled(!updateBusy);
        }
    }

    private void onUpdateButton() {
        if (updateBusy) return;
        if (downloadedApk != null) {
            installLaunched = false;
            tryInstall();
        } else if (availableUpdate != null) {
            startDownload();
        } else {
            startUpdateCheck(true);
        }
    }

    private void startUpdateCheck(boolean manual) {
        if (updateBusy) return;
        updateBusy = true;
        if (manual) updateStatus = "Vérification en cours…";
        refreshUpdateUi();
        UpdateManager.check(this, result -> {
            updateBusy = false;
            if (isFinishing() || isDestroyed()) return;
            switch (result.status) {
                case AVAILABLE:
                    availableUpdate = result.info;
                    updateStatus = result.message
                            + (result.info.notes != null ? "\n" + result.info.notes : "");
                    break;
                case UP_TO_DATE:
                    availableUpdate = null;
                    updateStatus = result.message;
                    break;
                default:
                    // Échec silencieux pour la vérification automatique ;
                    // message clair quand l'utilisateur a touché le bouton.
                    if (manual) updateStatus = result.message;
                    break;
            }
            refreshUpdateUi();
        });
    }

    private void startDownload() {
        if (availableUpdate == null || updateBusy) return;
        updateBusy = true;
        updateStatus = "Téléchargement de la " + availableUpdate.version + "…";
        refreshUpdateUi();
        UpdateManager.download(this, availableUpdate, new UpdateManager.DownloadCallback() {
            @Override
            public void onProgress(int percent) {
                if (isFinishing() || isDestroyed()) return;
                updateStatus = "Téléchargement de la " + availableUpdate.version + "…"
                        + (percent >= 0 ? " " + percent + " %" : "");
                refreshUpdateUi();
            }

            @Override
            public void onDownloaded(File apk) {
                updateBusy = false;
                if (isFinishing() || isDestroyed()) return;
                downloadedApk = apk;
                installLaunched = false;
                updateStatus = "Mise à jour " + availableUpdate.version
                        + " téléchargée et vérifiée.";
                refreshUpdateUi();
                tryInstall();
            }

            @Override
            public void onError(String message) {
                updateBusy = false;
                if (isFinishing() || isDestroyed()) return;
                updateStatus = message;
                refreshUpdateUi();
            }
        });
    }

    private void tryInstall() {
        if (downloadedApk == null || !downloadedApk.isFile()) {
            downloadedApk = null;
            updateStatus = "APK téléchargé introuvable, relance la mise à jour.";
            refreshUpdateUi();
            return;
        }
        if (!UpdateManager.canInstall(this)) {
            updateStatus = "Android demande une autorisation pour installer "
                    + "la mise à jour : active « Autoriser cette source » pour "
                    + "Dartist Widgets, puis reviens ici, l'installation "
                    + "reprendra toute seule.";
            refreshUpdateUi();
            try {
                UpdateManager.openInstallPermissionSettings(this);
            } catch (Exception e) {
                Toast.makeText(this, "Ouvre les réglages Android > Applis > "
                        + "Dartist Widgets > Installer des applis inconnues.",
                        Toast.LENGTH_LONG).show();
            }
            return;
        }
        try {
            UpdateManager.launchInstaller(this, downloadedApk);
            installLaunched = true;
            updateStatus = "Installation lancée : valide dans l'écran Android. "
                    + "Tes widgets et leurs configurations sont conservés.";
        } catch (Exception e) {
            updateStatus = "Installation impossible à lancer : " + e.getMessage();
        }
        refreshUpdateUi();
    }
}
