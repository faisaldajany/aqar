package sa.waslah.agent.listing.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import sa.waslah.agent.listing.ListingInput;

/**
 * The facts the bookmark reads from the ad's own record on Aqar (license, end date, map pin) beat the model's
 * reading, and a listing keeps up to 20 of the ad's photos.
 */
class AqarFactsTest {

    private static AqarLinkImporter.Draft draft(String license, Double lat, Double lng) {
        ListingInput in = new ListingInput("شقة للإيجار", "الوادي", "شقة", "RENT", new BigDecimal("95000"), null, 4,
                license, null, Boolean.TRUE, null, lat, lng, null, List.of(), null, "AQAR_LINK", "https://sa.aqar.fm/x-6792793");
        List<String> missing = new ArrayList<>(List.of("تاريخ انتهاء الترخيص"));
        if (license == null) missing.add("رقم ترخيص الإعلان");
        return new AqarLinkImporter.Draft(in, List.of(), missing);
    }

    @Test
    void factsFillTheLicenseEndDateAndPin() {
        String text = "رقم ترخيص الإعلان: 7201056065\nتاريخ انتهاء الترخيص: 25/07/2027\nشقة للإيجار في حي الوادي";
        AqarLinkImporter.Draft d = AqarLinkImporter.withFacts(draft(null, null, null),
                new AqarLinkImporter.Facts("7201056065", "25/07/2027", 24.78781, 46.689294), text);

        assertThat(d.listing().adLicense()).isEqualTo("7201056065");
        assertThat(d.listing().licenseExpiry()).isEqualTo(LocalDate.of(2027, 7, 25));
        assertThat(d.listing().latitude()).isEqualTo(24.78781);
        assertThat(d.listing().longitude()).isEqualTo(46.689294);
        assertThat(d.missing()).isEmpty();
    }

    @Test
    void theAdsLicenseReplacesAnotherNumberTheModelPicked() {
        String text = "رقم ترخيص الإعلان: 7201056065\nإعلان مشابه 7100334032";
        AqarLinkImporter.Draft d = AqarLinkImporter.withFacts(draft("7100334032", null, null),
                new AqarLinkImporter.Facts("7201056065", null, null, null), text);

        assertThat(d.listing().adLicense()).isEqualTo("7201056065");
        assertThat(d.warnings()).anyMatch(w -> w.contains("7201056065"));
    }

    @Test
    void aLicenseNotInTheTextOrAPinOutsideSaudiArabiaIsIgnored() {
        AqarLinkImporter.Draft d = AqarLinkImporter.withFacts(draft(null, 24.7, 46.6),
                new AqarLinkImporter.Facts("7999999999", "not a date", 51.5, -0.12), "نص بلا رقم ترخيص");

        assertThat(d.listing().adLicense()).isNull();
        assertThat(d.listing().licenseExpiry()).isNull();
        assertThat(d.listing().latitude()).isEqualTo(24.7);
        assertThat(d.missing()).contains("رقم ترخيص الإعلان", "تاريخ انتهاء الترخيص");
    }

    @Test
    void noFactsLeavesTheDraftAsItIs() {
        AqarLinkImporter.Draft d = draft("7201056065", null, null);
        assertThat(AqarLinkImporter.withFacts(d, null, "")).isSameAs(d);
    }

    @Test
    void keepsUpToTwentyPhotos() {
        List<String> page = new ArrayList<>();
        for (int i = 0; i < 25; i++) page.add("https://images.aqar.fm/webp/750x0/props/0280504" + (10 + i) + "_17851613582.jpg");
        assertThat(AqarLinkImporter.keepPhotos(page)).hasSize(20);
    }
}
