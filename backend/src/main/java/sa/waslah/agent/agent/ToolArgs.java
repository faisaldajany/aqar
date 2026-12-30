package sa.waslah.agent.agent;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.UUID;

/** What the model wrote when it called a tool. It slips: numbers as text, empty words, ids it made up. */
record ToolArgs(JsonNode json) {

    static final String NOT_A_LISTING = "listing_id must be an id returned by search_listings";

    /** Null when nothing was said, UNKNOWN included. */
    String text(String field) {
        String s = json.path(field).asText(null);
        return s == null || s.isBlank() || "UNKNOWN".equals(s) ? null : s.trim();
    }

    BigDecimal number(String field) {
        JsonNode n = json.path(field);
        if (n.isNumber()) return n.decimalValue();
        if (n.isTextual()) {
            try {
                return new BigDecimal(n.asText().replaceAll("[^\\d.]", ""));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /** What fits the column; a slip (0, or a number with too many digits) is left out rather than failing the tool. */
    BigDecimal positive(String field, int digits) {
        BigDecimal v = number(field);
        return v == null || v.signum() <= 0 || v.compareTo(BigDecimal.TEN.pow(digits)) >= 0 ? null : v;
    }

    boolean yes(String field) {
        return json.path(field).asBoolean(false);
    }

    /** Null when it is not an id. */
    UUID id(String field) {
        try {
            return json.hasNonNull(field) ? UUID.fromString(json.path(field).asText()) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
