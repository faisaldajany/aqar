package sa.waslah.agent.listing;

import java.util.List;
import java.util.Map;

/** Maps common spellings customers and offices use to one canonical property type. */
public final class PropertyTypes {

    /** Not a type offices list under: whoever says it means a villa, a duplex or a floor. */
    private static final String HOUSE = "بيت";
    private static final List<String> HOUSES = List.of("فيلا", "دوبلكس", "دور");

    private static final Map<String, String> ALIASES = Map.ofEntries(
            Map.entry("فلة", "فيلا"), Map.entry("فله", "فيلا"), Map.entry("فيلة", "فيلا"), Map.entry("فيله", "فيلا"),
            Map.entry("villa", "فيلا"), Map.entry("فلل", "فيلا"), Map.entry("فلا", "فيلا"), Map.entry("فيلات", "فيلا"),
            Map.entry("فلّة", "فيلا"), Map.entry("شقق", "شقة"), Map.entry("أراضي", "أرض"), Map.entry("اراضي", "أرض"),
            Map.entry("أدوار", "دور"), Map.entry("ادوار", "دور"), Map.entry("عماير", "عمارة"), Map.entry("عمائر", "عمارة"),
            Map.entry("شقه", "شقة"), Map.entry("apartment", "شقة"), Map.entry("flat", "شقة"),
            Map.entry("ارض", "أرض"), Map.entry("land", "أرض"),
            Map.entry("دبلكس", "دوبلكس"), Map.entry("duplex", "دوبلكس"),
            Map.entry("عماره", "عمارة"), Map.entry("building", "عمارة"),
            Map.entry("محلات", "محل"), Map.entry("shop", "محل"),
            Map.entry("مكتب تجاري", "مكتب"), Map.entry("office", "مكتب"), Map.entry("مكاتب", "مكتب"),
            Map.entry("استراحات", "استراحة"), Map.entry("استراحه", "استراحة"), Map.entry("مستودعات", "مستودع"), Map.entry("warehouse", "مستودع"),
            Map.entry("بيوت", HOUSE), Map.entry("منزل", HOUSE), Map.entry("house", HOUSE));

    private PropertyTypes() {
    }

    public static String canonical(String raw) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim().toLowerCase();
        return ALIASES.getOrDefault(t, raw.trim());
    }

    /** The types of property that suit what a customer asked for; none when they named none. */
    public static List<String> suiting(String asked) {
        String type = canonical(asked);
        return type == null || type.isEmpty() ? List.of() : HOUSE.equals(type) ? HOUSES : List.of(type);
    }
}
