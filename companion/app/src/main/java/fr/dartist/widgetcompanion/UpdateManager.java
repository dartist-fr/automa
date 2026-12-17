package fr.dartist.widgetcompanion;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Mise à jour directe du companion depuis GitHub, sans l'API GitHub :
 * lecture du fichier public {@code companion/update.json} sur
 * raw.githubusercontent.com, téléchargement de l'APK de la release
 * {@code companion-vX.Y.Z}, vérification (en-tête ZIP + SHA-256 si fourni),
 * puis installation via le fournisseur de fichiers interne.
 *
 * <p>Tout se fait en arrière-plan ; les callbacks arrivent sur le thread
 * principal. Aucune URL hors des hôtes GitHub publics en HTTPS n'est suivie,
 * redirections comprises.
 */
public final class UpdateManager {

    private static final String USER_AGENT = "Dartist-Widget-Companion";
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final int MAX_REDIRECTS = 5;
    private static final long MAX_APK_BYTES = 50L * 1024 * 1024;
    static final String UPDATE_DIR = "updates";

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private UpdateManager() {
    }

    public enum Status {
        /** La version installée est la dernière publiée. */
        UP_TO_DATE,
        /** Une version plus récente est publiée. */
        AVAILABLE,
        /** update.json introuvable (404) : rien n'est encore publié. */
        NOT_PUBLISHED,
        /** Échec réseau ou fichier invalide ; message affichable fourni. */
        ERROR
    }

    public static final class CheckResult {
        public final Status status;
        public final UpdateInfo info;
        public final String message;

        CheckResult(Status status, UpdateInfo info, String message) {
            this.status = status;
            this.info = info;
            this.message = message;
        }
    }

    public interface CheckCallback {
        void onResult(CheckResult result);
    }

    public interface DownloadCallback {
        /** Progression 0–100, ou -1 si la taille totale est inconnue. */
        void onProgress(int percent);

        void onDownloaded(File apk);

        void onError(String message);
    }

    // ------------------------------------------------------------ version locale

    public static String installedVersionName(Context context) {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return info.versionName != null ? info.versionName : "?";
        } catch (Exception e) {
            return "?";
        }
    }

    public static long installedVersionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
        } catch (Exception e) {
            return -1;
        }
    }

    // -------------------------------------------------------------- vérification

    public static void check(Context context, CheckCallback callback) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            CheckResult result = checkBlocking(app);
            MAIN.post(() -> callback.onResult(result));
        });
    }

    private static CheckResult checkBlocking(Context context) {
        String body;
        try {
            body = fetchText(UpdateInfo.UPDATE_JSON_URL, UpdateInfo.MAX_JSON_LENGTH);
        } catch (NotFoundException e) {
            return new CheckResult(Status.NOT_PUBLISHED, null,
                    "Aucune mise à jour publiée pour l'instant "
                            + "(le fichier de mise à jour n'est pas encore sur GitHub).");
        } catch (IOException e) {
            return new CheckResult(Status.ERROR, null,
                    "Vérification impossible : " + friendlyNetworkError(e));
        }
        UpdateInfo info;
        try {
            info = UpdateInfo.parse(body);
        } catch (UpdateInfo.UpdateException e) {
            return new CheckResult(Status.ERROR, null, e.getMessage());
        }
        boolean newer = info.isNewerThan(
                installedVersionCode(context), installedVersionName(context));
        if (newer) {
            return new CheckResult(Status.AVAILABLE, info,
                    "Mise à jour " + info.version + " disponible.");
        }
        return new CheckResult(Status.UP_TO_DATE, info,
                "À jour (" + installedVersionName(context) + ").");
    }

    // ------------------------------------------------------------ téléchargement

    public static void download(Context context, UpdateInfo info,
                                DownloadCallback callback) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                File apk = downloadBlocking(app, info,
                        percent -> MAIN.post(() -> callback.onProgress(percent)));
                MAIN.post(() -> callback.onDownloaded(apk));
            } catch (UpdateInfo.UpdateException e) {
                MAIN.post(() -> callback.onError(e.getMessage()));
            } catch (IOException e) {
                MAIN.post(() -> callback.onError(
                        "Téléchargement impossible : " + friendlyNetworkError(e)));
            }
        });
    }

    private interface Progress {
        void onPercent(int percent);
    }

    private static File downloadBlocking(Context context, UpdateInfo info,
                                         Progress progress)
            throws IOException, UpdateInfo.UpdateException {
        String fileName = UpdateInfo.safeApkFileName(info.apkUrl);
        if (fileName == null) {
            throw new UpdateInfo.UpdateException(
                    "Adresse de l'APK invalide, téléchargement refusé.");
        }
        File dir = new File(context.getCacheDir(), UPDATE_DIR);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("dossier de téléchargement indisponible");
        }
        File target = new File(dir, fileName);
        File partial = new File(dir, fileName + ".part");

        HttpURLConnection connection = openFollowingRedirects(info.apkUrl);
        try {
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                throw new UpdateInfo.UpdateException(
                        "APK introuvable sur GitHub (404) : la release "
                                + "companion-" + info.version + " n'est pas encore publiée.");
            }
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("réponse HTTP " + code);
            }
            long total = connection.getContentLengthLong();
            if (total > MAX_APK_BYTES) {
                throw new UpdateInfo.UpdateException("APK trop volumineux, refusé.");
            }
            long done = 0;
            int lastPercent = -2;
            try (InputStream in = connection.getInputStream();
                 FileOutputStream out = new FileOutputStream(partial)) {
                byte[] buffer = new byte[16 * 1024];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    done += count;
                    if (done > MAX_APK_BYTES) {
                        throw new UpdateInfo.UpdateException("APK trop volumineux, refusé.");
                    }
                    out.write(buffer, 0, count);
                    int percent = total > 0 ? (int) (done * 100 / total) : -1;
                    if (percent != lastPercent) {
                        lastPercent = percent;
                        progress.onPercent(percent);
                    }
                }
            }
        } finally {
            connection.disconnect();
        }

        verifyApkFile(partial, info.sha256);
        if (target.exists() && !target.delete()) {
            throw new IOException("ancien APK non remplaçable");
        }
        if (!partial.renameTo(target)) {
            throw new IOException("fichier téléchargé non finalisable");
        }
        return target;
    }

    /** En-tête ZIP (un APK est un zip) + SHA-256 si update.json le fournit. */
    private static void verifyApkFile(File file, String expectedSha256)
            throws IOException, UpdateInfo.UpdateException {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] magic = new byte[4];
            int read = in.read(magic);
            if (read < 4 || magic[0] != 'P' || magic[1] != 'K'
                    || magic[2] != 3 || magic[3] != 4) {
                file.delete();
                throw new UpdateInfo.UpdateException(
                        "Le fichier téléchargé n'est pas un APK valide, installation refusée.");
            }
        }
        if (expectedSha256 != null) {
            String actual = sha256Hex(file);
            if (!expectedSha256.equals(actual)) {
                file.delete();
                throw new UpdateInfo.UpdateException(
                        "Empreinte SHA-256 différente de celle annoncée : "
                                + "fichier refusé, réessaie plus tard.");
            }
        }
    }

    static String sha256Hex(File file) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(file)) {
                byte[] buffer = new byte[16 * 1024];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    digest.update(buffer, 0, count);
                }
            }
            StringBuilder hex = new StringBuilder(64);
            for (byte b : digest.digest()) {
                hex.append(String.format(Locale.ROOT, "%02x", b));
            }
            return hex.toString();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("SHA-256 indisponible");
        }
    }

    // ------------------------------------------------------------------ réseau

    private static class NotFoundException extends IOException {
    }

    private static String fetchText(String url, int maxChars) throws IOException {
        HttpURLConnection connection = openFollowingRedirects(url);
        try {
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                throw new NotFoundException();
            }
            if (code != HttpURLConnection.HTTP_OK) {
                throw new IOException("réponse HTTP " + code);
            }
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                int count;
                while ((count = in.read(buffer)) != -1) {
                    out.write(buffer, 0, count);
                    if (out.size() > maxChars * 4) {
                        throw new IOException("fichier trop volumineux");
                    }
                }
                return out.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            connection.disconnect();
        }
    }

    /**
     * Ouvre une connexion HTTPS en suivant les redirections manuellement,
     * en revérifiant l'hôte à chaque saut (les assets de release GitHub
     * redirigent vers release-assets.githubusercontent.com).
     */
    private static HttpURLConnection openFollowingRedirects(String url) throws IOException {
        String current = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (!UpdateInfo.isAllowedUrl(current)) {
                throw new IOException("adresse non autorisée refusée");
            }
            HttpURLConnection connection =
                    (HttpURLConnection) new URL(current).openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setRequestProperty("Accept", "*/*");
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM
                    || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER
                    || code == 307 || code == 308) {
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                if (location == null || location.trim().isEmpty()) {
                    throw new IOException("redirection sans destination");
                }
                current = new URL(new URL(current), location.trim()).toString();
                continue;
            }
            return connection;
        }
        throw new IOException("trop de redirections");
    }

    private static String friendlyNetworkError(IOException e) {
        String message = e.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return "pas de connexion ? Réessaie avec du réseau.";
        }
        return message + ". Réessaie avec du réseau.";
    }

    // -------------------------------------------------------------- installation

    /** Vrai si l'utilisateur a autorisé ce companion à installer des APK. */
    public static boolean canInstall(Context context) {
        return Build.VERSION.SDK_INT < 26
                || context.getPackageManager().canRequestPackageInstalls();
    }

    /** Ouvre le réglage Android « installer des applis inconnues » pour ce companion. */
    public static void openInstallPermissionSettings(Context context) {
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + context.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    /** Lance l'installeur Android sur l'APK téléchargé et vérifié. */
    public static void launchInstaller(Context context, File apk) {
        Uri uri = new Uri.Builder()
                .scheme("content")
                .authority(UpdateFileProvider.AUTHORITY)
                .appendPath(apk.getName())
                .build();
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }
}
