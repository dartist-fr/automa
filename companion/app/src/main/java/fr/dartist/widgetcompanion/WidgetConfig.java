package fr.dartist.widgetcompanion;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Configuration d'un widget, lue depuis le JSON {@code dartist-widget-v1}
 * exporté par le Studio Widgets.
 *
 * <p>Le parseur est volontairement tolérant : les champs peuvent se trouver
 * dans {@code model}, {@code model.style}, {@code model.appearance},
 * {@code style} ou {@code appearance}, et plusieurs alias usuels sont
 * acceptés. Une valeur invalide produit un avertissement et un repli sûr,
 * jamais un crash. Aucune URL, aucun package et aucune action venant du JSON
 * n'est exécuté : le JSON ne décrit que l'apparence et les infos affichées.</p>
 */
public final class WidgetConfig {

    public static final String SCHEMA = "dartist-widget-v1";
    /** Taille maximale acceptée pour un JSON importé (caractères). */
    public static final int MAX_JSON_LENGTH = 32768;

    public static final int DEFAULT_BACKGROUND = 0xFF202D33;
    public static final int DEFAULT_TEXT = 0xFFF4F7F8;
    public static final int DEFAULT_ACCENT = 0xFF8FD8E8;
    public static final float DEFAULT_CORNER_RADIUS_DP = 18f;

    public final String name;
    /** Type normalisé : "clock", "battery", "calendar" ou la valeur reçue. */
    public final String type;
    public final int backgroundColor;
    public final int textColor;
    public final int accentColor;
    /** Opacité du fond, de 0 (transparent) à 1 (opaque). */
    public final float opacity;
    public final float cornerRadiusDp;
    public final boolean glass;
    public final boolean showTitle;
    public final boolean showTime;
    public final boolean showDate;
    public final boolean showBattery;
    /** Avertissements non bloquants, en français, à montrer à l'utilisateur. */
    public final List<String> warnings;

    private WidgetConfig(Builder b) {
        this.name = b.name;
        this.type = b.type;
        this.backgroundColor = b.backgroundColor;
        this.textColor = b.textColor;
        this.accentColor = b.accentColor;
        this.opacity = b.opacity;
        this.cornerRadiusDp = b.cornerRadiusDp;
        this.glass = b.glass;
        this.showTitle = b.showTitle;
        this.showTime = b.showTime;
        this.showDate = b.showDate;
        this.showBattery = b.showBattery;
        this.warnings = Collections.unmodifiableList(new ArrayList<>(b.warnings));
    }

    private static final class Builder {
        String name = "Dartist";
        String type = "clock";
        int backgroundColor = DEFAULT_BACKGROUND;
        int textColor = DEFAULT_TEXT;
        int accentColor = DEFAULT_ACCENT;
        float opacity = 1f;
        float cornerRadiusDp = DEFAULT_CORNER_RADIUS_DP;
        boolean glass = false;
        boolean showTitle = true;
        boolean showTime = true;
        boolean showDate = true;
        boolean showBattery = true;
        final List<String> warnings = new ArrayList<>();
    }

    /** Erreur bloquante d'import, avec un message affichable tel quel. */
    public static final class ConfigException extends Exception {
        public ConfigException(String message) {
            super(message);
        }
    }

    public static WidgetConfig defaults() {
        return new WidgetConfig(new Builder());
    }

    /**
     * Parse un JSON de configuration.
     *
     * @throws ConfigException si le JSON est vide, trop gros, illisible ou
     *                         si le schéma n'est pas {@code dartist-widget-v1}.
     */
    public static WidgetConfig parse(String raw) throws ConfigException {
        if (raw == null || raw.trim().isEmpty()) {
            throw new ConfigException("Configuration vide : aucun JSON reçu.");
        }
        if (raw.length() > MAX_JSON_LENGTH) {
            throw new ConfigException("Configuration trop volumineuse ("
                    + raw.length() + " caractères, maximum " + MAX_JSON_LENGTH + ").");
        }
        JSONObject root;
        try {
            root = new JSONObject(raw);
        } catch (Exception e) {
            throw new ConfigException("JSON illisible : " + e.getMessage());
        }
        String schema = root.optString("schema", "");
        if (!SCHEMA.equals(schema)) {
            throw new ConfigException("Format de configuration non reconnu"
                    + (schema.isEmpty() ? " (schéma absent)" : " (schéma « " + schema + " »)")
                    + " : le schéma attendu est « " + SCHEMA + " ».");
        }

        Builder b = new Builder();
        JSONObject model = root.optJSONObject("model");
        if (model == null) {
            b.warnings.add("Aucun objet « model » : les champs sont lus à la racine du JSON.");
            model = root;
        }

        // Sources cherchées dans cet ordre pour chaque champ de style.
        List<JSONObject> sources = new ArrayList<>();
        addIfPresent(sources, model.optJSONObject("style"));
        addIfPresent(sources, model.optJSONObject("appearance"));
        addIfPresent(sources, root.optJSONObject("style"));
        addIfPresent(sources, root.optJSONObject("appearance"));
        sources.add(model);
        if (model != root) sources.add(root);

        String name = firstString(sources, "name", "title", "label");
        if (name != null && !name.trim().isEmpty()) {
            b.name = name.trim();
            if (b.name.length() > 40) b.name = b.name.substring(0, 40).trim();
        }

        String type = firstString(sources, "type", "category", "kind");
        if (type != null && !type.trim().isEmpty()) {
            b.type = normalizeType(type.trim().toLowerCase(Locale.ROOT));
            if (!b.type.equals("clock") && !b.type.equals("battery") && !b.type.equals("calendar")) {
                b.warnings.add("Type de widget inconnu « " + type.trim()
                        + " » : affichage horloge par défaut.");
            }
        }

        b.backgroundColor = colorField(sources, b, DEFAULT_BACKGROUND,
                "backgroundColor", "bgColor", "background", "fond");
        b.textColor = colorField(sources, b, DEFAULT_TEXT,
                "textColor", "foregroundColor", "foreground", "texte");
        b.accentColor = colorField(sources, b, DEFAULT_ACCENT,
                "accentColor", "accent", "primaryColor");

        // Opacité / transparence : 0..1, 0..100 ou "55 %".
        Object opacityValue = firstValue(sources, "opacity", "opacite", "alpha");
        Object transparencyValue = firstValue(sources, "transparency", "transparence");
        if (opacityValue != null) {
            Float parsed = parseRatio(opacityValue);
            if (parsed == null) {
                b.warnings.add("Opacité invalide « " + opacityValue + " » : fond opaque utilisé.");
            } else {
                b.opacity = clamp01(parsed);
            }
        } else if (transparencyValue != null) {
            Float parsed = parseRatio(transparencyValue);
            if (parsed == null) {
                b.warnings.add("Transparence invalide « " + transparencyValue + " » : fond opaque utilisé.");
            } else {
                b.opacity = clamp01(1f - parsed);
            }
        }

        Object radiusValue = firstValue(sources, "cornerRadius", "radius", "borderRadius", "arrondi");
        if (radiusValue != null) {
            Float parsed = parseNumber(radiusValue);
            if (parsed == null) {
                b.warnings.add("Arrondi invalide « " + radiusValue + " » : "
                        + (int) DEFAULT_CORNER_RADIUS_DP + " dp utilisé.");
            } else {
                float clamped = Math.max(0f, Math.min(64f, parsed));
                if (clamped != parsed) {
                    b.warnings.add("Arrondi « " + radiusValue + " » ramené à " + (int) clamped + " dp.");
                }
                b.cornerRadiusDp = clamped;
            }
        }

        Boolean glass = booleanField(sources, "glass", "glassEffect", "effetVerre", "verre");
        if (glass != null) b.glass = glass;
        String effect = firstString(sources, "effect", "effet");
        if (effect != null) {
            String e = effect.trim().toLowerCase(Locale.ROOT);
            if (e.contains("glass") || e.contains("verre")) b.glass = true;
        }
        // Un fond semi-transparent sans autre précision ressemble à du verre :
        // on n'active l'effet que s'il est demandé explicitement.

        b.showTitle = booleanOr(sources, b.showTitle, "showTitle", "titleVisible", "afficherTitre");
        b.showTime = booleanOr(sources, b.showTime, "showTime", "timeVisible", "afficherHeure");
        b.showDate = booleanOr(sources, b.showDate, "showDate", "dateVisible", "afficherDate");
        b.showBattery = booleanOr(sources, b.showBattery, "showBattery", "batteryVisible", "afficherBatterie");

        return new WidgetConfig(b);
    }

    private static String normalizeType(String type) {
        switch (type) {
            case "horloge":
            case "clock":
            case "time":
            case "heure":
                return "clock";
            case "batterie":
            case "battery":
                return "battery";
            case "calendrier":
            case "calendar":
            case "date":
                return "calendar";
            default:
                return type;
        }
    }

    private static void addIfPresent(List<JSONObject> list, JSONObject obj) {
        if (obj != null) list.add(obj);
    }

    private static Object firstValue(List<JSONObject> sources, String... keys) {
        for (JSONObject source : sources) {
            for (String key : keys) {
                if (source.has(key) && !source.isNull(key)) {
                    return source.opt(key);
                }
            }
        }
        return null;
    }

    private static String firstString(List<JSONObject> sources, String... keys) {
        Object value = firstValue(sources, keys);
        return value == null ? null : String.valueOf(value);
    }

    private static int colorField(List<JSONObject> sources, Builder b, int fallback, String... keys) {
        Object value = firstValue(sources, keys);
        if (value == null) return fallback;
        Integer parsed = parseColor(String.valueOf(value));
        if (parsed == null) {
            b.warnings.add("Couleur invalide « " + value + " » pour " + keys[0]
                    + " : couleur par défaut utilisée.");
            return fallback;
        }
        return parsed;
    }

    private static Boolean booleanField(List<JSONObject> sources, String... keys) {
        Object value = firstValue(sources, keys);
        return value == null ? null : parseBoolean(value);
    }

    private static boolean booleanOr(List<JSONObject> sources, boolean fallback, String... keys) {
        Boolean parsed = booleanField(sources, keys);
        return parsed == null ? fallback : parsed;
    }

    static Boolean parseBoolean(Object value) {
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).doubleValue() != 0;
        String s = String.valueOf(value).trim().toLowerCase(Locale.ROOT);
        switch (s) {
            case "true":
            case "oui":
            case "yes":
            case "1":
                return Boolean.TRUE;
            case "false":
            case "non":
            case "no":
            case "0":
                return Boolean.FALSE;
            default:
                return null;
        }
    }

    /** Nombre depuis un JSON number ou une chaîne type "24", "24dp", "24 px". */
    static Float parseNumber(Object value) {
        if (value instanceof Number) return ((Number) value).floatValue();
        String s = String.valueOf(value).trim().toLowerCase(Locale.ROOT)
                .replace("dp", "").replace("px", "").replace("%", "")
                .replace(',', '.').trim();
        try {
            return Float.parseFloat(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Ratio 0..1 depuis 0.55, 55, "55 %" ou "0,55". */
    static Float parseRatio(Object value) {
        boolean percent = String.valueOf(value).contains("%");
        Float number = parseNumber(value);
        if (number == null) return null;
        if (percent || number > 1f) return number / 100f;
        return number;
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    /**
     * Couleur ARGB depuis #RGB, #ARGB, #RRGGBB, #AARRGGBB, rgb(r,g,b),
     * rgba(r,g,b,a) ou un nom simple (black, white, transparent...).
     * Retourne null si la valeur est invalide.
     */
    static Integer parseColor(String raw) {
        if (raw == null) return null;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        switch (s) {
            case "black":
            case "noir":
                return 0xFF000000;
            case "white":
            case "blanc":
                return 0xFFFFFFFF;
            case "transparent":
                return 0x00000000;
            default:
                break;
        }
        if (s.startsWith("#")) {
            String hex = s.substring(1);
            try {
                switch (hex.length()) {
                    case 3: { // #RGB
                        int r = Integer.parseInt(hex.substring(0, 1), 16);
                        int g = Integer.parseInt(hex.substring(1, 2), 16);
                        int b = Integer.parseInt(hex.substring(2, 3), 16);
                        return argb(0xFF, r * 17, g * 17, b * 17);
                    }
                    case 4: { // #ARGB
                        int a = Integer.parseInt(hex.substring(0, 1), 16);
                        int r = Integer.parseInt(hex.substring(1, 2), 16);
                        int g = Integer.parseInt(hex.substring(2, 3), 16);
                        int b = Integer.parseInt(hex.substring(3, 4), 16);
                        return argb(a * 17, r * 17, g * 17, b * 17);
                    }
                    case 6: // #RRGGBB
                        return 0xFF000000 | Integer.parseInt(hex, 16);
                    case 8: // #AARRGGBB
                        return (int) Long.parseLong(hex, 16);
                    default:
                        return null;
                }
            } catch (NumberFormatException e) {
                return null;
            }
        }
        if (s.startsWith("rgb")) {
            int open = s.indexOf('(');
            int close = s.lastIndexOf(')');
            if (open < 0 || close <= open) return null;
            String[] parts = s.substring(open + 1, close).split(",");
            if (parts.length != 3 && parts.length != 4) return null;
            try {
                int r = clamp255(Math.round(Float.parseFloat(parts[0].trim())));
                int g = clamp255(Math.round(Float.parseFloat(parts[1].trim())));
                int b = clamp255(Math.round(Float.parseFloat(parts[2].trim())));
                int a = 0xFF;
                if (parts.length == 4) {
                    Float ratio = parseRatio(parts[3].trim());
                    if (ratio == null) return null;
                    a = clamp255(Math.round(clamp01(ratio) * 255f));
                }
                return argb(a, r, g, b);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    static int argb(int a, int r, int g, int b) {
        return (clamp255(a) << 24) | (clamp255(r) << 16) | (clamp255(g) << 8) | clamp255(b);
    }

    private static int clamp255(int value) {
        return Math.max(0, Math.min(255, value));
    }

    /** Couleur de fond avec l'opacité de la config appliquée à son alpha. */
    public int backgroundColorWithOpacity() {
        int alpha = Math.round(((backgroundColor >>> 24) & 0xFF) * opacity);
        return (backgroundColor & 0x00FFFFFF) | (alpha << 24);
    }

    /** Couleur de texte secondaire (date, batterie) : texte atténué. */
    public int secondaryTextColor() {
        int alpha = Math.round(((textColor >>> 24) & 0xFF) * 0.75f);
        return (textColor & 0x00FFFFFF) | (alpha << 24);
    }
}
