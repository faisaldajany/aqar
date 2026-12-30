package sa.waslah.agent.listing.importing;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Which column of a spreadsheet holds which field, from what people call them. */
public final class ColumnGuess {

    private ColumnGuess() {
    }

    /**
     * Exact names win over partial ones, and the longest matching name wins among those, so «اسم الحي» is the district.
     *
     * @param names   what each field is called
     * @param certain the field a header can only be, or null
     */
    public static <F extends Enum<F>> Map<F, Integer> of(Class<F> fields, List<String> headers, Function<F, String[]> names, Function<String, F> certain) {
        Map<F, Integer> map = new EnumMap<>(fields);
        Set<Integer> taken = new HashSet<>();
        for (F f : fields.getEnumConstants()) {
            for (int i = 0; i < headers.size() && !map.containsKey(f); i++) {
                String h = plain(headers.get(i));
                if (taken.contains(i) || h.isEmpty()) continue;
                for (String s : names.apply(f)) {
                    if (h.equals(plain(s))) {
                        map.put(f, i);
                        taken.add(i);
                        break;
                    }
                }
            }
        }
        record Candidate<F>(F field, int column, int length) {
        }
        List<Candidate<F>> candidates = new ArrayList<>();
        for (int i = 0; i < headers.size(); i++) {
            if (taken.contains(i)) continue;
            String h = plain(headers.get(i));
            F only = certain.apply(h);
            if (only != null) {
                candidates.add(new Candidate<>(only, i, 100));
                continue;
            }
            for (F f : fields.getEnumConstants()) {
                for (String s : names.apply(f)) {
                    String n = plain(s);
                    if (n.length() >= 3 && h.contains(n)) candidates.add(new Candidate<>(f, i, n.length()));
                }
            }
        }
        candidates.sort((a, b) -> Integer.compare(b.length(), a.length()));
        for (Candidate<F> c : candidates) {
            if (!map.containsKey(c.field()) && taken.add(c.column())) map.put(c.field(), c.column());
        }
        return map;
    }

    private static String plain(String s) {
        return ListingRowParser.westernDigits(s == null ? "" : s).toLowerCase(Locale.ROOT)
                .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ة', 'ه').replace('ى', 'ي')
                .replaceAll("[\\s_\\-:*()]+", " ").trim();
    }
}
