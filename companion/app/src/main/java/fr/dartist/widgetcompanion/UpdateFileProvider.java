package fr.dartist.widgetcompanion;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Fournisseur minimal qui expose l'APK téléchargé (dans le cache interne,
 * dossier {@code updates/}) à l'installeur Android, le temps de
 * l'installation. Équivalent maison de FileProvider, pour ne pas ajouter
 * de dépendance AndroidX au companion.
 *
 * <p>Non exporté : seul l'installeur, via la permission temporaire
 * {@code FLAG_GRANT_READ_URI_PERMISSION}, peut lire le fichier. Le nom
 * demandé est assaini et le chemin canonique doit rester dans le dossier
 * des mises à jour.
 */
public class UpdateFileProvider extends ContentProvider {

    /** Doit correspondre à {@code android:authorities} du manifest. */
    static final String AUTHORITY = "fr.dartist.widgetcompanion.updatefiles";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode)
            throws FileNotFoundException {
        if (mode != null && !mode.startsWith("r")) {
            throw new FileNotFoundException("Lecture seule.");
        }
        File file = resolve(uri);
        if (file == null || !file.isFile()) {
            throw new FileNotFoundException("APK introuvable.");
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private File resolve(Uri uri) {
        if (getContext() == null) return null;
        String name = uri.getLastPathSegment();
        // Même assainissement que pour le téléchargement : un simple nom
        // de fichier .apk, aucun séparateur, aucun « .. ».
        if (name == null || !name.equals(UpdateInfo.safeApkFileName("/" + name))) {
            return null;
        }
        try {
            File dir = new File(getContext().getCacheDir(), UpdateManager.UPDATE_DIR);
            File file = new File(dir, name);
            String dirPath = dir.getCanonicalPath();
            String filePath = file.getCanonicalPath();
            if (!filePath.startsWith(dirPath + File.separator)) return null;
            return file;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection,
                      String[] selectionArgs) {
        return 0;
    }
}
