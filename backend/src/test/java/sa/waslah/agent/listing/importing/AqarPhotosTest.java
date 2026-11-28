package sa.waslah.agent.listing.importing;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An Aqar page's own icons never crowd out the ad's photos, and one photo in two sizes counts once. */
class AqarPhotosTest {

    @Test
    void onlyTheAdsPhotosOncePerFile() {
        List<String> page = new ArrayList<>();
        for (int i = 0; i < 12; i++) page.add("https://assets.aqar.fm/ui/marker-" + i + ".png");
        page.add("https://images.aqar.fm/webp/750x0/props/024495149_1792684563970.jpg");
        page.add("https://images.aqar.fm/webp/350x0/props/024495149_1792684563970.jpg");
        page.add("https://images.aqar.fm/webp/750x0/props/024495144_1792684563962.jpg");
        assertThat(AqarLinkImporter.keepPhotos(page)).containsExactly(
                "https://images.aqar.fm/webp/750x0/props/024495149_1792684563970.jpg",
                "https://images.aqar.fm/webp/750x0/props/024495144_1792684563962.jpg");
    }

    @Test
    void withoutPropsPhotosOtherAqarImagesStillCount() {
        assertThat(AqarLinkImporter.keepPhotos(List.of("https://images.aqar.fm/listing/a.jpg", "https://images.aqar.fm/logos/office.png")))
                .containsExactly("https://images.aqar.fm/listing/a.jpg");
    }
}
