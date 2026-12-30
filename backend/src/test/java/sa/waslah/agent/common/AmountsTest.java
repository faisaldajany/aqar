package sa.waslah.agent.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AmountsTest {

    @Test
    void readsAmountsAsPeopleWriteThem() {
        Map.of("1,250,000", 1_250_000, "١٬٢٥٠٬٠٠٠ ريال", 1_250_000, "مليون ومية", 1_100_000, "مليون و250 ألف", 1_250_000, "مليون و250", 1_250_000,
                        "مليون ونص", 1_500_000, "850 ألف", 850_000, "1.9 مليون", 1_900_000, "مليونين وميتين", 2_200_000, "يناسبني ثلاثمئة ألف", 300_000)
                .forEach((text, n) -> assertThat(Amounts.read(text)).as(text).hasValueSatisfying(a -> assertThat(a).isEqualByComparingTo(String.valueOf(n))));
    }

    @Test
    void whatItDoesNotUnderstandIsNoAmount() {
        for (String no : List.of("", "بكرة الساعة 5", "مليون إلا ربع", "1.250.000", "0551234567", "مية", "موافق على 1,250,000 بشرط", "ما أبي")) {
            assertThat(Amounts.read(no)).as(no).isEmpty();
        }
    }
}
