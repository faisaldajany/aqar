package sa.waslah.agent.customers;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import sa.waslah.agent.listing.PropertyTypes;
import sa.waslah.agent.listing.Purpose;
import sa.waslah.agent.listing.RiyadhAreas;
import sa.waslah.agent.listing.importing.ListingRowParser;

/**
 * What a customer wanted, read from a note as offices write them: «يبي فيلا بالملقا أو النرجس بحدود مليونين». Only rules, and
 * only what is plainly there: anything else stays empty for the office to fill.
 */
public record WantedWords(Purpose purpose, String type, List<String> districts, BigDecimal budget) {

    private static final Set<String> TYPES = Set.of("فيلا", "شقة", "أرض", "دور", "دوبلكس", "عمارة", "محل", "مكتب", "استراحة", "مستودع");
    private static final Pattern RENT = Pattern.compile("[اإ]يجار|[اأ]جار|ست[اأ]جر|استئجار|\\brent", Pattern.CASE_INSENSITIVE);
    private static final Pattern BUY = Pattern.compile("شرا|يشتري|[اأ]شتري|تمليك|تملك|\\bbuy", Pattern.CASE_INSENSITIVE);
    /** A number with its unit, two million, one and a half, or a full amount; never «5 غرف» or a phone. */
    private static final Pattern AMOUNT = Pattern.compile("(\\d+(?:[.,]\\d{1,2})?)\\s*(مليون|ملايين|[أا]لف)(\\s*و\\s*نص)?|(مليونين)|(مليون\\s*و\\s*نص)|(مليون)|(?<!\\d)(\\d{1,3}(?:,\\d{3})+|\\d{5,8})(?!\\d)");
    private static final Pattern WORD_EDGE = Pattern.compile("[\\s,،/.;:()\\-]+");

    public static WantedWords in(String text) {
        String t = ListingRowParser.westernDigits(text == null ? "" : text);
        Purpose purpose = RENT.matcher(t).find() ? Purpose.RENT : BUY.matcher(t).find() ? Purpose.SALE : null;
        String[] words = WORD_EDGE.split(t.trim());
        return new WantedWords(purpose, type(words), districts(words), budget(t));
    }

    private static String type(String[] words) {
        for (String w : words) {
            if (w.equals("بدور")) continue; // «بدور على شقة»: looking for, not a floor
            for (String form : List.of(w, w.replaceFirst("^(?:بال|وال|لل|ال|ب|ل)", ""))) {
                String type = PropertyTypes.canonical(form);
                if (TYPES.contains(type)) return type;
            }
        }
        return null;
    }

    /**
     * A district's name also means other things («الخير», «بدر», «أحد»), so it counts only as people write a place: with its
     * «ال» («بالملقا», «النرجس»), or after «حي».
     */
    private static List<String> districts(String[] words) {
        String text = " " + String.join(" ", plain(words)) + " ";
        List<String> found = new ArrayList<>();
        for (String d : RiyadhAreas.allDistricts()) {
            String name = String.join(" ", plain(d.split(" ")));
            if (text.contains((d.startsWith("ال") && !d.equals("الخير") ? " " : " حي ") + name + " ")) found.add(d);
        }
        // «النسيم الشرقي» is not also a shorter name inside it.
        found.removeIf(d -> found.stream().anyMatch(o -> !o.equals(d) && o.contains(d)));
        return List.copyOf(found);
    }

    private static List<String> plain(String[] words) {
        List<String> out = new ArrayList<>();
        for (String w : words) {
            out.add(w.replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ة', 'ه').replace('ى', 'ي')
                    .replaceFirst("^(?:بال|وال|فال)", "ال").replaceFirst("^لل", "ال").replaceFirst("^بحي$", "حي"));
        }
        return out;
    }

    private static BigDecimal budget(String t) {
        Matcher m = AMOUNT.matcher(t);
        if (!m.find()) return null;
        if (m.group(4) != null) return new BigDecimal("2000000");
        if (m.group(5) != null) return new BigDecimal("1500000");
        if (m.group(6) != null) return new BigDecimal("1000000");
        if (m.group(7) != null) return new BigDecimal(m.group(7).replace(",", ""));
        BigDecimal n = new BigDecimal(m.group(1).replace(',', '.')).add(m.group(3) == null ? BigDecimal.ZERO : new BigDecimal("0.5"));
        return n.multiply(m.group(2).startsWith("مل") ? new BigDecimal(1_000_000) : new BigDecimal(1_000)).stripTrailingZeros();
    }
}
