package sa.waslah.agent.common;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** The middle of a list, found without sorting it: time grows with the length of the list and no faster. */
public final class Median {

    private Median() {
    }

    public static BigDecimal of(List<BigDecimal> values) {
        if (values.isEmpty()) return null;
        BigDecimal[] v = values.toArray(BigDecimal[]::new);
        BigDecimal m = nth(v, v.length / 2);
        // After nth, everything before the middle is no larger than it: the other middle is the largest of those.
        if (v.length % 2 == 0) {
            BigDecimal under = v[0];
            for (int i = 1; i < v.length / 2; i++) under = under.max(v[i]);
            m = under.add(m).divide(BigDecimal.valueOf(2));
        }
        return m.setScale(1, RoundingMode.HALF_UP);
    }

    /** The k-th smallest, moving only what it has to (quickselect): O(n) on average, against O(n log n) for a sort. */
    private static BigDecimal nth(BigDecimal[] v, int k) {
        int lo = 0, hi = v.length - 1;
        while (lo < hi) {
            BigDecimal pivot = v[(lo + hi) >>> 1];
            int i = lo, j = hi;
            while (i <= j) {
                while (v[i].compareTo(pivot) < 0) i++;
                while (v[j].compareTo(pivot) > 0) j--;
                if (i <= j) {
                    BigDecimal t = v[i];
                    v[i++] = v[j];
                    v[j--] = t;
                }
            }
            if (k <= j) hi = j;
            else if (k >= i) lo = i;
            else break;
        }
        return v[k];
    }
}
