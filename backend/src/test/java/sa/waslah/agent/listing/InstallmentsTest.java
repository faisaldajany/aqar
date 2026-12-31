package sa.waslah.agent.listing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class InstallmentsTest {

    static final Installments.Terms TERMS = new Installments.Terms(new BigDecimal("5"), 25, 10);

    static Installments.Estimate of(long price, Long down, Integer years) {
        return Installments.estimate(BigDecimal.valueOf(price), TERMS, down == null ? null : BigDecimal.valueOf(down), years);
    }

    @Test
    void theMonthlyPaymentOfALoan() {
        // 900,000 over 300 months at 5%/12: 5,261.31 by any mortgage calculator.
        assertThat(of(1_000_000, null, null).monthly()).isEqualByComparingTo("5260");
        assertThat(of(1_000_000, null, null).down()).isEqualByComparingTo("100000");
        assertThat(of(1_950_000, 500_000L, 20).monthly()).isEqualByComparingTo("9570");
    }

    @Test
    void neverUnderTheOfficesLeastAndNeverNegative() {
        assertThat(of(1_000_000, 5_000L, null).down()).isEqualByComparingTo("100000");
        assertThat(of(1_000_000, 3_000_000L, null).monthly()).isEqualByComparingTo("0");
        assertThat(of(1_000_000, null, 90).years()).isEqualTo(30);
    }
}
