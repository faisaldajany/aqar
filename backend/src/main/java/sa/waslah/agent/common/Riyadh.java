package sa.waslah.agent.common;

import java.time.LocalDate;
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
}
