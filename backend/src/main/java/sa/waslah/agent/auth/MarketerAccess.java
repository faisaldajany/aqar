package sa.waslah.agent.auth;

import java.util.List;
import java.util.regex.Pattern;

/**
 * What a marketer's own login may call. Anything not listed is for the office, so a new endpoint stays closed to
 * marketers until it is added here. Which customers these calls return is decided by the database (the marketer_scope
 * policies), not here. Left out on purpose: the customer export, erasing a customer, handing a customer to someone else,
 * numbers about the whole office, and the property owner's phone.
 */
final class MarketerAccess {

    private static final String ID = "[0-9a-fA-F-]{36}";

    private static final List<Pattern> ALLOWED = List.of(
            "GET /api/me",
            "GET /api/conversations",
            "GET /api/conversations/" + ID,
            "GET /api/conversations/" + ID + "/(messages|details)",
            "POST /api/conversations/" + ID + "/(takeover|resume|messages)",
            "GET /api/handoffs",
            "POST /api/handoffs/" + ID + "/(claim|close)",
            "GET /api/bookings(/pending)?",
            "POST /api/bookings/" + ID + "/(approve|reject|status)",
            "GET /api/customers",
            "POST /api/customers/" + ID + "/stage",
            "GET /api/listings",
            "GET /api/names/[a-z]{2}",
            "GET /api/listings/" + ID,
            "POST /api/listings/" + ID + "/link",
            "GET /api/listings/" + ID + "/photos(/" + ID + ")?").stream().map(Pattern::compile).toList();

    private MarketerAccess() {
    }

    static boolean allows(String method, String path) {
        String call = ("HEAD".equals(method) ? "GET" : method) + " " + path;
        return ALLOWED.stream().anyMatch(p -> p.matcher(call).matches());
    }
}
