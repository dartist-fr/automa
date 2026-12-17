package fr.dartist.widgetcompanion;

import org.json.JSONException;
import org.json.JSONObject;

import java.net.URI;
import java.util.Locale;

/**
 * Description d'une mise à jour du companion, lue dans le fichier public
 * {@code companion/update.json} du dépôt GitHub, servi en brut par le CDN
 * {@code raw.githubusercontent.com}.
 *
 * <p>Volontairement <b>sans l'API GitHub</b> ({@code api.github.com},
 * limitée à 60 requêtes/heure en non authentifié) : un simple fichier
 * statique public suffit et n'est pas soumis à cette limite.
 *
 * <p>Classe pure (aucune dépendance Android) pour être testée en JVM.
 * Un contenu invalide ou incomplet ne propose jamais de mise à jour :
 * {@link #parse(String)} lève {@link UpdateException} avec un message en
 * français affichable tel quel.
 */
public final class UpdateInfo {

    /** Fichier public de description de la dernière version publiée. */
    public static final String UPDATE_JSON_URL =
            "https://raw.githubusercontent.com/dartist-fr/automa/main/companion/update.json";

    /** Hôtes HTTPS autorisés pour update.json, l'APK et ses redirections. */
    private static final String[] ALLOWED_HOSTS = {
            "raw.githubusercontent.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
    };

    /** Taille maximale acceptée pour update.json (caractères). */
    public static final int MAX_JSON_LENGTH = 64 * 1024;

    public final String version;
    /** -1 si absent : la comparaison retombe alors sur le semver. */
    public final long versionCode;
    public final String apkUrl;
    /** Empreinte SHA-256 hexadécimale minuscule, ou null si non fournie. */
    public final String sha256;
    /** Notes de version optionnelles, ou null. */
    public final String notes;

    private UpdateInfo(String version, long versionCode, String apkUrl,
                       String sha256, String notes) {
        this.version = version;
        this.versionCode = versionCode;
        this.apkUrl = apkUrl;
        this.sha256 = sha256;
        this.notes = notes;
    }

    public static class UpdateException extends Exception {
        public UpdateException(String message) {
            super(message);
        }
    }

    // ------------------------------------------------------------------ parse

    public static UpdateInfo parse(String raw) throws UpdateException {
        if (raw == null || raw.trim().isEmpty()) {
            throw new UpdateException("Fichier de mise à jour vide.");
        }
        if (raw.length() > MAX_JSON_LENGTH) {
            throw new UpdateException("Fichier de mise à jour trop volumineux.");
        }
        JSONObject obj;
        try {
            obj = new JSONObject(raw);
        } catch (JSONException e) {
            throw new UpdateException("Fichier de mise à jour illisible (JSON invalide).");
        }

        String version = cleanVersion(obj.optString("version", ""));
        if (version == null) {
            throw new UpdateException(
                    "Fichier de mise à jour incomplet : version absente ou invalide.");
        }

        long versionCode = -1;
        if (obj.has("versionCode") && !obj.isNull("versionCode")) {
            Object value = obj.opt("versionCode");
            if (value instanceof Number) {
                versionCode = ((Number) value).longValue();
            } else if (value instanceof String) {
                try {
                    versionCode = Long.parseLong(((String) value).trim());
                } catch (NumberFormatException ignored) {
                    versionCode = -1;
                }
            }
            if (versionCode <= 0) versionCode = -1;
        }

        String apkUrl = obj.optString("apkUrl", "").trim();
        if (apkUrl.isEmpty()) apkUrl = obj.optString("apk_url", "").trim();
        if (apkUrl.isEmpty()) apkUrl = obj.optString("url", "").trim();
        if (!isAllowedUrl(apkUrl)) {
            throw new UpdateException(
                    "Fichier de mise à jour incomplet : adresse de l'APK absente "
                            + "ou non autorisée (HTTPS GitHub uniquement).");
        }

        String sha256 = null;
        String rawSha = obj.optString("sha256", "").trim().toLowerCase(Locale.ROOT);
        if (!rawSha.isEmpty()) {
            if (!rawSha.matches("[0-9a-f]{64}")) {
                throw new UpdateException(
                        "Fichier de mise à jour invalide : empreinte SHA-256 mal formée.");
            }
            sha256 = rawSha;
        }

        String notes = obj.optString("notes", "").trim();
        if (notes.length() > 2000) notes = notes.substring(0, 2000);

        return new UpdateInfo(version, versionCode, apkUrl, sha256,
                notes.isEmpty() ? null : notes);
    }

    /** « v1.2.0 » ou « 1.2 » → « 1.2.0 » ; null si pas un numéro de version. */
    static String cleanVersion(String raw) {
        if (raw == null) return null;
        String value = raw.trim();
        if (value.startsWith("v") || value.startsWith("V")) {
            value = value.substring(1).trim();
        }
        // Ignore un suffixe éventuel (« 1.2.0-debug » → « 1.2.0 »).
        int dash = value.indexOf('-');
        if (dash >= 0) value = value.substring(0, dash);
        if (!value.matches("\\d+(\\.\\d+){0,3}")) return null;
        return value;
    }

    // ------------------------------------------------------------- comparaison

    /**
     * Vrai si cette version est strictement plus récente que la version
     * installée. Le versionCode fait foi quand les deux côtés le fournissent,
     * sinon comparaison semver composante par composante.
     */
    public boolean isNewerThan(long installedVersionCode, String installedVersion) {
        if (versionCode > 0 && installedVersionCode > 0) {
            return versionCode > installedVersionCode;
        }
        return compareVersions(version, installedVersion) > 0;
    }

    /** Comparaison semver tolérante : « 1.10.0 » &gt; « 1.9.9 », « 1.2 » = « 1.2.0 ». */
    public static int compareVersions(String a, String b) {
        int[] left = versionParts(a);
        int[] right = versionParts(b);
        int length = Math.max(left.length, right.length);
        for (int i = 0; i < length; i++) {
            int l = i < left.length ? left[i] : 0;
            int r = i < right.length ? right[i] : 0;
            if (l != r) return l < r ? -1 : 1;
        }
        return 0;
    }

    private static int[] versionParts(String version) {
        String clean = cleanVersion(version == null ? "" : version);
        if (clean == null) return new int[0];
        String[] chunks = clean.split("\\.");
        int[] parts = new int[chunks.length];
        for (int i = 0; i < chunks.length; i++) {
            try {
                parts[i] = Integer.parseInt(chunks[i]);
            } catch (NumberFormatException e) {
                parts[i] = 0;
            }
        }
        return parts;
    }

    // ---------------------------------------------------------------- sécurité

    /**
     * Seules les URL HTTPS vers les hôtes GitHub publics connus sont
     * acceptées — pour update.json, l'APK et chaque redirection suivie.
     * {@code api.github.com} n'en fait volontairement pas partie.
     */
    public static boolean isAllowedUrl(String url) {
        if (url == null) return false;
        try {
            URI uri = new URI(url.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null) return false;
            host = host.toLowerCase(Locale.ROOT);
            for (String allowed : ALLOWED_HOSTS) {
                if (allowed.equals(host)) return true;
            }
            return false;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Nom de fichier sûr pour l'APK téléchargé, déduit de l'URL : aucun
     * séparateur de chemin, extension {@code .apk} obligatoire. Retourne
     * null si rien de sûr ne peut en être tiré.
     */
    public static String safeApkFileName(String url) {
        if (url == null) return null;
        String path;
        try {
            path = new URI(url.trim()).getPath();
        } catch (Exception e) {
            return null;
        }
        if (path == null) return null;
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        name = name.replaceAll("[^A-Za-z0-9._-]", "-");
        if (!name.toLowerCase(Locale.ROOT).endsWith(".apk")) return null;
        if (name.startsWith(".") || name.contains("..")) return null;
        if (name.length() > 120) name = name.substring(name.length() - 120);
        return name;
    }
}
