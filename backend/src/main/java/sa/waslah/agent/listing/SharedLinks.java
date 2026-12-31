package sa.waslah.agent.listing;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Which of the office's listings a link is for: its Hidaa page, or the ad it was brought from. Opens nothing. Runs as the office. */
@Component
public class SharedLinks {

    private static final Pattern PAGE = Pattern.compile("/p/([a-z0-9]{6,20})(?:[/?#]|$)");
    /** An ad's own number ends its address: «…-6271231». */
    private static final Pattern AD_NUMBER = Pattern.compile("(\\d{5,12})/?(?:[?#].*)?$");

    private final JdbcClient jdbc;
    private final ListingStore listings;

    SharedLinks(JdbcClient jdbc, ListingStore listings) {
        this.jdbc = jdbc;
        this.listings = listings;
    }

    public Optional<ListingStore.Listing> ours(String url) {
        Matcher page = PAGE.matcher(url);
        Optional<UUID> id = page.find() ? jdbc.sql("select listing_id from listing_links where code = ?").param(page.group(1)).query(UUID.class).optional() : Optional.empty();
        if (id.isEmpty()) {
            Matcher ad = AD_NUMBER.matcher(url);
            if (ad.find()) {
                id = jdbc.sql("select id from listings where source_url ~ ('[^0-9]' || ? || '/?([?#].*)?$') order by updated_at desc limit 1").param(ad.group(1))
                        .query(UUID.class).optional();
            }
        }
        // Another office's page is not found here: the database shows this office's listings only.
        return id.flatMap(listings::find);
    }
}
