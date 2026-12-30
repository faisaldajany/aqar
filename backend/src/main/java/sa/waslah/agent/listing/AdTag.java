package sa.waslah.agent.listing;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Which ad a customer came from, carried in the first message they send: «(إعلان k7p2qx)». WhatsApp tells the office
 * nothing about where someone clicked, so the words themselves have to say it.
 */
public final class AdTag {

    private static final Pattern CODE = Pattern.compile("[a-z0-9]{6}");
    private static final Pattern IN_TEXT = Pattern.compile("\\(إعلان ([a-z0-9]{6})\\)");

    private AdTag() {
    }

    /** The text with the ad's code at its end; as it was when there is no ad or the code is not one. */
    public static String on(String text, String code) {
        return code != null && CODE.matcher(code).matches() ? text + " (إعلان " + code + ")" : text;
    }

    public static Optional<String> in(String text) {
        Matcher m = IN_TEXT.matcher(text == null ? "" : text);
        return m.find() ? Optional.of(m.group(1)) : Optional.empty();
    }
}
