package local.studygate;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.InputStream;
import java.util.regex.Pattern;

/**
 * Pictures for picture questions. A question names a file ("image": "count-apples-3.png"); the file is looked up in
 * files/images/ (downloaded by the question update) and then in the APK (assets/questions/images/). Names are plain
 * (no folders), so a question can never point at another file on the TV. Only small PNGs are accepted.
 */
final class Images {
    static final String DIR = "images";
    static final int MAX_BYTES = 300 * 1024;
    private static final Pattern NAME = Pattern.compile("[a-z0-9_-]{1,50}\\.png");

    private Images() {}

    static boolean validName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    static File file(Context c, String name) {
        return new File(new File(c.getFilesDir(), DIR), name);
    }

    static boolean exists(Context c, String name) {
        if (file(c, name).isFile()) return true;
        try (InputStream in = c.getAssets().open("questions/images/" + name)) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** The picture, or null when it cannot be read (the question is then shown without it). */
    static Bitmap load(Context c, String name) {
        if (!validName(name)) return null;
        try {
            File f = file(c, name);
            if (f.isFile() && f.length() <= MAX_BYTES) return BitmapFactory.decodeFile(f.getPath());
            try (InputStream in = c.getAssets().open("questions/images/" + name)) {
                return BitmapFactory.decodeStream(in);
            }
        } catch (Exception e) {
            return null;
        }
    }
}
