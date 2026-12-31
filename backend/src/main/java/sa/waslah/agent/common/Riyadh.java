package sa.waslah.agent.common;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** The clock offices and customers live by. The server's own is UTC: between midnight and 3:00 here it is still on yesterday. */
public final class Riyadh {

    /** For annotations, which take text only. */
    public static final String ID = "Asia/Riyadh";
    public static final ZoneId ZONE = ZoneId.of(ID);

    private Riyadh() {
    }

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    public static ZonedDateTime now() {
        return ZonedDateTime.now(ZONE);
    }

    private static final String[] DAY_NAMES = {"الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};

    public static String dayName(LocalDate d) {
        return DAY_NAMES[d.getDayOfWeek().getValue() % 7];
    }

    /** «5:00 م». */
    public static String time(LocalTime t) {
        int h = t.getHour() % 12 == 0 ? 12 : t.getHour() % 12;
        return h + ":" + String.format("%02d", t.getMinute()) + (t.getHour() < 12 ? " ص" : " م");
    }

    /** «اليوم الأحد», «غداً الاثنين», «الثلاثاء 14/3». */
    public static String dayLabel(Instant at, LocalDate today) {
        LocalDate date = at.atZone(ZONE).toLocalDate();
        if (date.equals(today)) return "اليوم " + dayName(date);
        if (date.equals(today.plusDays(1))) return "غداً " + dayName(date);
        return dayName(date) + " " + date.getDayOfMonth() + "/" + date.getMonthValue();
    }
}
