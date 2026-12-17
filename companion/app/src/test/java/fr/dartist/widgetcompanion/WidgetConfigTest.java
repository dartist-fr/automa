package fr.dartist.widgetcompanion;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

/** Tests JVM du parseur de configuration {@code dartist-widget-v1}. */
public class WidgetConfigTest {

    private static String json(String modelBody) {
        return "{\"schema\":\"dartist-widget-v1\",\"model\":{" + modelBody + "}}";
    }

    @Test
    public void ancienFormatMinimalResteCompatible() throws Exception {
        // Exactement ce que l'ancienne version savait lire : schema + model.name.
        WidgetConfig config = WidgetConfig.parse(json("\"name\":\"Mon widget\""));
        assertEquals("Mon widget", config.name);
        assertEquals("clock", config.type);
        assertEquals(WidgetConfig.DEFAULT_BACKGROUND, config.backgroundColor);
        assertEquals(1f, config.opacity, 0.001f);
        assertTrue(config.showTime);
        assertTrue(config.showDate);
        assertTrue(config.showBattery);
        assertTrue(config.warnings.isEmpty());
    }

    @Test
    public void styleCompletEstApplique() throws Exception {
        WidgetConfig config = WidgetConfig.parse(json(
                "\"name\":\"Verre\",\"type\":\"clock\",\"style\":{"
                        + "\"backgroundColor\":\"#1B2A3A\",\"textColor\":\"#FFFFFF\","
                        + "\"accentColor\":\"#6EE7FF\",\"opacity\":0.55,"
                        + "\"cornerRadius\":28,\"glass\":true,\"showBattery\":false}"));
        assertEquals(0xFF1B2A3A, config.backgroundColor);
        assertEquals(0xFFFFFFFF, config.textColor);
        assertEquals(0xFF6EE7FF, config.accentColor);
        assertEquals(0.55f, config.opacity, 0.001f);
        assertEquals(28f, config.cornerRadiusDp, 0.001f);
        assertTrue(config.glass);
        assertFalse(config.showBattery);
        // L'opacité s'applique à l'alpha du fond : 0.55 * 255 ≈ 140.
        assertEquals(140, (config.backgroundColorWithOpacity() >>> 24) & 0xFF);
    }

    @Test
    public void aliasEtEmplacementsAlternatifs() throws Exception {
        WidgetConfig config = WidgetConfig.parse(
                "{\"schema\":\"dartist-widget-v1\",\"appearance\":{"
                        + "\"bgColor\":\"#112233\",\"foregroundColor\":\"#EEEEEE\","
                        + "\"accent\":\"#FF8800\",\"transparency\":25,\"radius\":\"12dp\"},"
                        + "\"model\":{\"title\":\"Alias\",\"category\":\"batterie\"}}");
        assertEquals("Alias", config.name);
        assertEquals("battery", config.type);
        assertEquals(0xFF112233, config.backgroundColor);
        assertEquals(0xFFEEEEEE, config.textColor);
        assertEquals(0xFFFF8800, config.accentColor);
        assertEquals(0.75f, config.opacity, 0.001f);
        assertEquals(12f, config.cornerRadiusDp, 0.001f);
    }

    @Test
    public void formatsDeCouleur() throws Exception {
        assertEquals(Integer.valueOf(0xFFAABBCC), WidgetConfig.parseColor("#abc"));
        assertEquals(Integer.valueOf(0xFF112233), WidgetConfig.parseColor("#112233"));
        assertEquals(Integer.valueOf(0x80112233), WidgetConfig.parseColor("#80112233"));
        assertEquals(Integer.valueOf(0xFF102030), WidgetConfig.parseColor("rgb(16, 32, 48)"));
        assertEquals(Integer.valueOf(0x80102030), WidgetConfig.parseColor("rgba(16,32,48,0.5)"));
        assertEquals(Integer.valueOf(0x00000000), WidgetConfig.parseColor("transparent"));
        assertEquals(null, WidgetConfig.parseColor("#12"));
        assertEquals(null, WidgetConfig.parseColor("pas-une-couleur"));
        assertEquals(null, WidgetConfig.parseColor("rgb(1,2)"));
    }

    @Test
    public void opaciteEnPourcentageEtTransparence() throws Exception {
        WidgetConfig percent = WidgetConfig.parse(json(
                "\"name\":\"A\",\"style\":{\"opacity\":\"55 %\"}"));
        assertEquals(0.55f, percent.opacity, 0.001f);

        WidgetConfig transparency = WidgetConfig.parse(json(
                "\"name\":\"B\",\"style\":{\"transparency\":0.4}"));
        assertEquals(0.6f, transparency.opacity, 0.001f);

        WidgetConfig over = WidgetConfig.parse(json(
                "\"name\":\"C\",\"style\":{\"opacity\":80}"));
        assertEquals(0.8f, over.opacity, 0.001f);
    }

    @Test
    public void valeursInvalidesRepliSurAvecAvertissement() throws Exception {
        WidgetConfig config = WidgetConfig.parse(json(
                "\"name\":\"Cassé\",\"type\":\"inconnu\",\"style\":{"
                        + "\"backgroundColor\":\"nimporte-quoi\",\"opacity\":\"beaucoup\","
                        + "\"cornerRadius\":999}"));
        assertEquals(WidgetConfig.DEFAULT_BACKGROUND, config.backgroundColor);
        assertEquals(1f, config.opacity, 0.001f);
        assertEquals(64f, config.cornerRadiusDp, 0.001f);
        assertFalse(config.warnings.isEmpty());
    }

    @Test
    public void schemaRefuse() {
        try {
            WidgetConfig.parse("{\"schema\":\"autre-format\",\"model\":{\"name\":\"X\"}}");
            fail("Un schéma inconnu doit être refusé");
        } catch (WidgetConfig.ConfigException e) {
            assertTrue(e.getMessage().contains("dartist-widget-v1"));
        }
    }

    @Test
    public void jsonIllisibleVideEtTropGrosRefuses() {
        assertRefused(null);
        assertRefused("");
        assertRefused("{pas du json");
        StringBuilder big = new StringBuilder("{\"schema\":\"dartist-widget-v1\",\"model\":{\"name\":\"");
        while (big.length() <= WidgetConfig.MAX_JSON_LENGTH) big.append('x');
        big.append("\"}}");
        assertRefused(big.toString());
    }

    private static void assertRefused(String raw) {
        try {
            WidgetConfig.parse(raw);
            fail("Aurait dû être refusé : " + String.valueOf(raw).substring(0,
                    Math.min(30, String.valueOf(raw).length())));
        } catch (WidgetConfig.ConfigException expected) {
            // attendu
        }
    }

    @Test
    public void exemplesIntegresSontValides() throws Exception {
        assertEquals(3, ExampleConfigs.JSON.length);
        for (String example : ExampleConfigs.JSON) {
            WidgetConfig config = WidgetConfig.parse(example);
            assertFalse(config.name.isEmpty());
            assertTrue(config.warnings.isEmpty());
        }
        WidgetConfig glass = WidgetConfig.parse(ExampleConfigs.JSON[0]);
        assertTrue(glass.glass);
        assertEquals("battery", WidgetConfig.parse(ExampleConfigs.JSON[1]).type);
        assertEquals("calendar", WidgetConfig.parse(ExampleConfigs.JSON[2]).type);
    }

    @Test
    public void aucunChampActionNestLu() throws Exception {
        // Un JSON hostile ne doit rien déclencher : seuls les champs
        // d'apparence sont lus, url/package/action sont ignorés.
        WidgetConfig config = WidgetConfig.parse(json(
                "\"name\":\"Hostile\",\"url\":\"https://example.com\","
                        + "\"package\":\"com.example.app\",\"action\":\"android.intent.action.CALL\","
                        + "\"style\":{\"backgroundColor\":\"#000000\"}"));
        assertEquals("Hostile", config.name);
        assertEquals(0xFF000000, config.backgroundColor);
    }
}
