package local.studygate;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Festival questions are asked only around their festival. Fixed-date festivals repeat every year; the ones that
 * follow the lunar or Islamic calendar have approximate windows (about ten days before to three days after) listed
 * per year. After the last listed year those festivals are simply not in season (the questions rest) until the table
 * is extended in an update.
 */
final class Festival {
    static final String[] KEYS = {"cny", "midautumn", "dragonboat", "hariraya", "deepavali", "christmas", "wesak",
            "merdeka", "kaamatan", "qingming"};
    private static final String[][] NAMES = {
            {"cny", "春节", "Chinese New Year"}, {"midautumn", "中秋节", "Mid-Autumn Festival"},
            {"dragonboat", "端午节", "Dragon Boat Festival"}, {"hariraya", "开斋节", "Hari Raya"},
            {"deepavali", "屠妖节", "Deepavali"}, {"christmas", "圣诞节", "Christmas"}, {"wesak", "卫塞节", "Wesak Day"},
            {"merdeka", "独立日", "Merdeka Day"}, {"kaamatan", "丰收节", "Harvest Festival"},
            {"qingming", "清明节", "Qingming"}};
    // key, festival date; the window is [date - 10 days, date + 3 days]
    private static final String[][] DATES = {
            {"cny", "2026-02-17"}, {"cny", "2027-02-06"}, {"cny", "2028-01-26"}, {"cny", "2029-02-13"},
            {"midautumn", "2026-09-25"}, {"midautumn", "2027-09-15"}, {"midautumn", "2028-10-03"}, {"midautumn", "2029-09-22"},
            {"dragonboat", "2026-06-19"}, {"dragonboat", "2027-06-09"}, {"dragonboat", "2028-05-28"}, {"dragonboat", "2029-06-16"},
            {"hariraya", "2026-03-21"}, {"hariraya", "2027-03-10"}, {"hariraya", "2028-02-27"}, {"hariraya", "2029-02-15"},
            {"deepavali", "2026-11-08"}, {"deepavali", "2027-10-29"}, {"deepavali", "2028-10-17"}, {"deepavali", "2029-11-05"},
            {"wesak", "2026-05-31"}, {"wesak", "2027-05-20"}, {"wesak", "2028-05-08"}, {"wesak", "2029-05-27"}};
    // fixed dates every year: key, month, day
    private static final Object[][] FIXED = {
            {"christmas", 12, 25}, {"merdeka", 8, 31}, {"kaamatan", 5, 30}, {"qingming", 4, 4}};

    private Festival() {}

    static boolean known(String key) {
        for (String k : KEYS) if (k.equals(key)) return true;
        return false;
    }

    /** Keys of the festivals in season on this day. */
    static List<String> active(LocalDate today) {
        List<String> out = new ArrayList<>();
        for (String[] d : DATES) {
            LocalDate f = LocalDate.parse(d[1]);
            if (!today.isBefore(f.minusDays(10)) && !today.isAfter(f.plusDays(3)) && !out.contains(d[0])) out.add(d[0]);
        }
        for (Object[] f : FIXED) {
            for (int y = today.getYear() - 1; y <= today.getYear() + 1; y++) {
                LocalDate date = LocalDate.of(y, (Integer) f[1], (Integer) f[2]);
                if (!today.isBefore(date.minusDays(10)) && !today.isAfter(date.plusDays(3)) && !out.contains((String) f[0])) {
                    out.add((String) f[0]);
                }
            }
        }
        return out;
    }

    static String name(String key, boolean english) {
        for (String[] n : NAMES) if (n[0].equals(key)) return english ? n[2] : n[1];
        return key;
    }
}
