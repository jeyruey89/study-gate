package local.studygate;

import android.content.Context;

/** Interface text in Chinese or English, following the parent's "interface language" setting. */
final class T {
    private T() {}

    static String s(Context c, String zh, String en) {
        return Prefs.uiEnglish(c) ? en : zh;
    }

    static String subject(Context c, String subject) {
        switch (subject) {
            case "math": return s(c, "数学", "Maths");
            case "chinese": return s(c, "华文", "Chinese");
            case "english": return s(c, "英文", "English");
            case "malay": return s(c, "马来文", "Malay");
            case "science": return s(c, "科学", "Science");
            case "general": return s(c, "常识", "General knowledge");
            case "geography": return s(c, "地理", "Geography");
            default: return subject;
        }
    }
}
