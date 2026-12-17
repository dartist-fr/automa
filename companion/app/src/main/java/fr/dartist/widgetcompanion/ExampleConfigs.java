package fr.dartist.widgetcompanion;

/**
 * Trois configurations d'exemple intégrées, pour tester le companion sans
 * passer par le Studio Widgets. Elles utilisent exactement le même format
 * {@code dartist-widget-v1} qu'un export du Studio.
 */
public final class ExampleConfigs {

    public static final String[] LABELS = {
            "Exemple : horloge verre",
            "Exemple : batterie",
            "Exemple : calendrier",
    };

    public static final String[] JSON = {
            // Horloge effet verre, fond semi-transparent.
            "{"
                    + "\"schema\":\"dartist-widget-v1\","
                    + "\"model\":{"
                    + "\"name\":\"Horloge verre\","
                    + "\"type\":\"clock\","
                    + "\"style\":{"
                    + "\"backgroundColor\":\"#1B2A3A\","
                    + "\"textColor\":\"#FFFFFF\","
                    + "\"accentColor\":\"#6EE7FF\","
                    + "\"opacity\":0.55,"
                    + "\"cornerRadius\":28,"
                    + "\"glass\":true,"
                    + "\"showBattery\":true"
                    + "}}}",
            // Batterie mise en avant, fond sombre opaque.
            "{"
                    + "\"schema\":\"dartist-widget-v1\","
                    + "\"model\":{"
                    + "\"name\":\"Batterie\","
                    + "\"type\":\"battery\","
                    + "\"style\":{"
                    + "\"backgroundColor\":\"#14231A\","
                    + "\"textColor\":\"#E8F5E9\","
                    + "\"accentColor\":\"#7CFC9A\","
                    + "\"opacity\":1,"
                    + "\"cornerRadius\":20,"
                    + "\"showTitle\":true,"
                    + "\"showTime\":true,"
                    + "\"showDate\":false,"
                    + "\"showBattery\":true"
                    + "}}}",
            // Calendrier clair, date mise en avant.
            "{"
                    + "\"schema\":\"dartist-widget-v1\","
                    + "\"model\":{"
                    + "\"name\":\"Calendrier\","
                    + "\"type\":\"calendar\","
                    + "\"style\":{"
                    + "\"backgroundColor\":\"#F2EFE6\","
                    + "\"textColor\":\"#22201A\","
                    + "\"accentColor\":\"#B3541E\","
                    + "\"opacity\":0.95,"
                    + "\"cornerRadius\":16,"
                    + "\"showTitle\":true,"
                    + "\"showTime\":true,"
                    + "\"showDate\":true,"
                    + "\"showBattery\":false"
                    + "}}}",
    };

    private ExampleConfigs() {
    }
}
