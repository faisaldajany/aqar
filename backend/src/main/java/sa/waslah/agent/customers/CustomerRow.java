package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.SaudiNumbers;
import sa.waslah.agent.common.Stored;
import sa.waslah.agent.listing.PropertyTypes;
import sa.waslah.agent.listing.Purpose;
import sa.waslah.agent.listing.importing.ColumnGuess;
import sa.waslah.agent.listing.importing.ListingRowParser;

/**
 * One customer from the office's old list. What has no column of its own is looked for in the notes.
 *
 * @param phone   null when it is not a Saudi mobile: the row is left out
 * @param agreed  the list itself says they agreed to messages
 */
record CustomerRow(String phone, String name, String purpose, String type, String districts, BigDecimal budget, String notes, boolean agreed) {

    enum Field {
        PHONE("الجوال", true, "رقم الجوال", "الجوال", "جوال", "رقم الهاتف", "الهاتف", "الرقم", "واتساب", "phone", "mobile", "number"),
        NAME("الاسم", false, "اسم العميل", "الاسم", "العميل", "اسم", "name", "customer"),
        TYPE("نوع العقار", false, "نوع العقار", "النوع", "العقار المطلوب", "type"),
        PURPOSE("شراء أو إيجار", false, "الغرض", "شراء أو إيجار", "شراء/إيجار", "purpose"),
        DISTRICT("الحي", false, "الحي", "الأحياء", "الموقع", "المنطقة", "district", "area"),
        BUDGET("الميزانية", false, "الميزانية", "السعر", "المبلغ", "budget", "price"),
        NOTES("الطلب أو الملاحظات", false, "الطلب", "الملاحظات", "ملاحظات", "التفاصيل", "المطلوب", "notes", "request"),
        AGREED("وافق على الرسائل", false, "وافق على الرسائل", "الموافقة", "موافق", "consent");

        final String label;
        final boolean required;
        private final String[] names;

        Field(String label, boolean required, String... names) {
            this.label = label;
            this.required = required;
            this.names = names;
        }
    }

    private static final Pattern YES = Pattern.compile("^(?:نعم|ايه|إيه|موافق|وافق|yes|y|true|1|✓|✔)$", Pattern.CASE_INSENSITIVE);
    private static final int NOTES = 1000, WORDS = 80;

    static Map<Field, Integer> guess(List<String> headers) {
        return ColumnGuess.of(Field.class, headers, f -> f.names, h -> null);
    }

    static CustomerRow read(List<String> cells, Map<Field, Integer> columns) {
        String notes = cell(cells, columns, Field.NOTES), purpose = cell(cells, columns, Field.PURPOSE), type = cell(cells, columns, Field.TYPE),
                district = cell(cells, columns, Field.DISTRICT);
        WantedWords said = WantedWords.in(String.join(" ", purpose, type, district, notes));
        // «بيع» in a list of buyers is what the office does with them.
        Purpose wants = said.purpose() != null ? said.purpose() : Purpose.of(ListingRowParser.purpose(purpose));
        BigDecimal budget = ListingRowParser.money(cell(cells, columns, Field.BUDGET));
        return new CustomerRow(phone(cell(cells, columns, Field.PHONE)), cut(cell(cells, columns, Field.NAME), WORDS), Stored.name(wants),
                cut(type.isEmpty() ? said.type() : PropertyTypes.canonical(type), WORDS),
                cut(district.isEmpty() ? String.join("، ", said.districts()) : district, 200),
                fits(budget == null ? said.budget() : budget), cut(notes, NOTES), YES.matcher(cell(cells, columns, Field.AGREED)).matches());
    }

    /** Enough to be held against a property. */
    boolean matchable() {
        return purpose != null && type != null && districts != null;
    }

    /** What is missing before it can be, in words; empty when nothing is. */
    String missing() {
        return Stream.of(purpose == null ? "شراء أو إيجار" : null, type == null ? "نوع العقار" : null, districts == null ? "الحي" : null)
                .filter(s -> s != null).collect(Collectors.joining("، "));
    }

    private static String phone(String raw) {
        try {
            return SaudiNumbers.mobile(raw);
        } catch (ApiException e) {
            return null;
        }
    }

    private static String cell(List<String> cells, Map<Field, Integer> columns, Field f) {
        Integer i = columns.get(f);
        return i == null || i < 0 || i >= cells.size() || cells.get(i) == null ? "" : cells.get(i).trim();
    }

    private static BigDecimal fits(BigDecimal v) {
        return v == null || v.signum() <= 0 || v.compareTo(BigDecimal.TEN.pow(11)) >= 0 ? null : v;
    }

    private static String cut(String s, int max) {
        return s == null || s.isBlank() ? null : s.length() > max ? s.substring(0, max) : s;
    }
}
