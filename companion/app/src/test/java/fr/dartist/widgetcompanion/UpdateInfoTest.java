package fr.dartist.widgetcompanion;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

/** Tests JVM de la mise à jour directe (sans l'API GitHub). */
public class UpdateInfoTest {

    private static final String APK_URL =
            "https://github.com/dartist-fr/automa/releases/download/"
                    + "companion-v1.2.0/Dartist-Widget-Companion-1.2.0.apk";
    private static final String SHA =
            "c4c71c587741e2dcff75e5d37e4120e325a691ffca0762ed30d02823ed241a70";

    private static String json(String body) {
        return "{" + body + "}";
    }

    @Test
    public void updateJsonValideEstParse() throws Exception {
        UpdateInfo info = UpdateInfo.parse(json(
                "\"version\":\"1.2.0\",\"versionCode\":3,\"apkUrl\":\"" + APK_URL + "\","
                        + "\"sha256\":\"" + SHA + "\",\"notes\":\"Nouveautés\""));
        assertEquals("1.2.0", info.version);
        assertEquals(3, info.versionCode);
        assertEquals(APK_URL, info.apkUrl);
        assertEquals(SHA, info.sha256);
        assertEquals("Nouveautés", info.notes);
    }

    @Test
    public void champsOptionnelsAbsents() throws Exception {
        UpdateInfo info = UpdateInfo.parse(json(
                "\"version\":\"v1.3\",\"apkUrl\":\"" + APK_URL + "\""));
        assertEquals("1.3", info.version);
        assertEquals(-1, info.versionCode);
        assertNull(info.sha256);
        assertNull(info.notes);

        // sha256 vide = non fourni, pas une erreur.
        UpdateInfo emptySha = UpdateInfo.parse(json(
                "\"version\":\"1.2.0\",\"versionCode\":3,\"apkUrl\":\"" + APK_URL
                        + "\",\"sha256\":\"\""));
        assertNull(emptySha.sha256);
    }

    @Test
    public void updateJsonInvalideRefuse() {
        assertRefused(null);
        assertRefused("");
        assertRefused("{pas du json");
        // Version absente ou invalide.
        assertRefused(json("\"apkUrl\":\"" + APK_URL + "\""));
        assertRefused(json("\"version\":\"bientôt\",\"apkUrl\":\"" + APK_URL + "\""));
        // Adresse APK absente.
        assertRefused(json("\"version\":\"1.2.0\",\"versionCode\":3"));
        // Empreinte mal formée.
        assertRefused(json("\"version\":\"1.2.0\",\"apkUrl\":\"" + APK_URL
                + "\",\"sha256\":\"xyz\""));
        assertRefused(json("\"version\":\"1.2.0\",\"apkUrl\":\"" + APK_URL
                + "\",\"sha256\":\"abcd\""));
    }

    private static void assertRefused(String raw) {
        try {
            UpdateInfo.parse(raw);
            fail("Aurait dû être refusé : " + raw);
        } catch (UpdateInfo.UpdateException expected) {
            assertFalse(expected.getMessage().isEmpty());
        }
    }

    @Test
    public void versionPlusRecenteEgaleOuAncienne() throws Exception {
        UpdateInfo info = UpdateInfo.parse(json(
                "\"version\":\"1.2.0\",\"versionCode\":3,\"apkUrl\":\"" + APK_URL + "\""));
        assertTrue(info.isNewerThan(2, "1.1.0"));
        assertFalse(info.isNewerThan(3, "1.2.0"));
        assertFalse(info.isNewerThan(4, "1.3.0"));
        // Le versionCode fait foi même si le semver dit l'inverse.
        assertFalse(info.isNewerThan(3, "1.1.0"));
        assertTrue(info.isNewerThan(2, "9.9.9"));
    }

    @Test
    public void comparaisonSemverSansVersionCode() throws Exception {
        UpdateInfo info = UpdateInfo.parse(json(
                "\"version\":\"1.10.0\",\"apkUrl\":\"" + APK_URL + "\""));
        assertTrue(info.isNewerThan(-1, "1.9.9"));
        assertFalse(info.isNewerThan(-1, "1.10.0"));
        assertFalse(info.isNewerThan(-1, "1.10"));
        assertFalse(info.isNewerThan(-1, "2.0.0"));

        assertEquals(0, UpdateInfo.compareVersions("1.2", "1.2.0"));
        assertTrue(UpdateInfo.compareVersions("1.2.1", "1.2") > 0);
        assertTrue(UpdateInfo.compareVersions("v1.2.0-debug", "1.2.0") == 0);
    }

    @Test
    public void seulsLesHotesGithubPublicsEnHttpsSontAutorises() {
        assertTrue(UpdateInfo.isAllowedUrl(UpdateInfo.UPDATE_JSON_URL));
        assertTrue(UpdateInfo.isAllowedUrl(APK_URL));
        assertTrue(UpdateInfo.isAllowedUrl(
                "https://objects.githubusercontent.com/quelque/chose.apk"));
        assertTrue(UpdateInfo.isAllowedUrl(
                "https://release-assets.githubusercontent.com/quelque/chose.apk"));

        // Pas d'API GitHub, pas de HTTP, pas d'hôte tiers ou trompeur.
        assertFalse(UpdateInfo.isAllowedUrl(
                "https://api.github.com/repos/dartist-fr/automa/releases/latest"));
        assertFalse(UpdateInfo.isAllowedUrl(
                "http://raw.githubusercontent.com/dartist-fr/automa/main/companion/update.json"));
        assertFalse(UpdateInfo.isAllowedUrl("https://example.com/companion.apk"));
        assertFalse(UpdateInfo.isAllowedUrl(
                "https://github.com.example.com/companion.apk"));
        assertFalse(UpdateInfo.isAllowedUrl(
                "https://raw.githubusercontent.com@evil.example/update.json"));
        assertFalse(UpdateInfo.isAllowedUrl("javascript:alert(1)"));
        assertFalse(UpdateInfo.isAllowedUrl(""));
        assertFalse(UpdateInfo.isAllowedUrl(null));
    }

    @Test
    public void aucuneUrlApiGithubUtilisee() {
        assertFalse(UpdateInfo.UPDATE_JSON_URL.contains("api.github.com"));
        assertTrue(UpdateInfo.UPDATE_JSON_URL.startsWith(
                "https://raw.githubusercontent.com/"));
    }

    @Test
    public void apkUrlNonAutoriseeRefuseeAuParse() {
        assertRefused(json("\"version\":\"9.9.9\","
                + "\"apkUrl\":\"https://example.com/piege.apk\""));
        assertRefused(json("\"version\":\"9.9.9\","
                + "\"apkUrl\":\"http://github.com/dartist-fr/automa/x.apk\""));
        assertRefused(json("\"version\":\"9.9.9\","
                + "\"apkUrl\":\"https://api.github.com/repos/x/y\""));
    }

    @Test
    public void nomDeFichierApkSur() {
        assertEquals("Dartist-Widget-Companion-1.2.0.apk",
                UpdateInfo.safeApkFileName(APK_URL));
        assertNull(UpdateInfo.safeApkFileName(
                "https://github.com/dartist-fr/automa/releases/download/x/pas-un-apk.zip"));
        assertNull(UpdateInfo.safeApkFileName("https://github.com/"));
        assertNull(UpdateInfo.safeApkFileName(null));
        // Les caractères dangereux sont neutralisés, jamais de séparateur.
        String cleaned = UpdateInfo.safeApkFileName(
                "https://github.com/x/..%2F..%2Fevil.apk");
        assertTrue(cleaned == null || (!cleaned.contains("/") && !cleaned.contains("..")));
    }
}
