package sa.waslah.agent.listing.importing;

import java.net.URI;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.ListingInput;

/** What can be read from an Aqar page without the AI: its address, photos, license numbers and dates. */
final class AqarPage {

    static final Set<String> HOSTS = Set.of("sa.aqar.fm", "aqar.fm", "www.aqar.fm");

    static final Pattern LICENSE = Pattern.compile("(?<!\\d)7\\d{9}(?!\\d)");

    /** Labels that sit next to the ad license on Aqar pages, in visible text or the page's embedded data. */
    private static final Pattern LICENSE_LABEL = Pattern.compile(
            "ترخيص|رخصة الإعلان|رخصة الاعلان|license|advertis|rega", Pattern.CASE_INSENSITIVE);

    private static final Pattern EXPIRY_LABEL = Pattern.compile("انتهاء|ينتهي|expir|end_date|endDate", Pattern.CASE_INSENSITIVE);

    private static final Pattern DATE = Pattern.compile(
            "(\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}|\\d{1,2}[-/]\\d{1,2}[-/]\\d{4})");

    private static final Pattern IMAGE = Pattern.compile(
            "https://[^\"'\\s<>()]+?\\.(?:jpe?g|png|webp)(?:\\?[^\"'\\s<>()]*)?", Pattern.CASE_INSENSITIVE);

    private AqarPage() {
    }

    /** The text around every license and expiry label, where Aqar embeds what it does not show. */
    static String nearLabels(String raw) {
        StringBuilder near = new StringBuilder();
        for (String snippet : around(raw, LICENSE_LABEL, 160)) near.append(snippet).append('\n');
        for (String snippet : around(raw, EXPIRY_LABEL, 120)) near.append(snippet).append('\n');
        return near.toString();
    }

    /** Listing photos: og:image first, then image files on Aqar's own hosts found anywhere in the page. */
    static List<String> photos(Document doc, String raw) {
        List<String> found = new ArrayList<>();
        for (Element m : doc.select("meta[property=og:image]")) found.add(m.absUrl("content"));
        Matcher im = IMAGE.matcher(raw);
        while (im.find()) found.add(im.group());
        return keepPhotos(found);
    }

    /** Listing photos from candidate addresses: https, on Aqar's own hosts, no logos or badges, no size duplicates, 20 at most. */
    static List<String> keepPhotos(List<String> found) {
        Set<String> out = new LinkedHashSet<>();
        Set<String> seen = new HashSet<>();
        // Aqar keeps an ad's photos under /props/; when there are any, the rest of the page's images are its own UI.
        boolean props = found.stream().anyMatch(u -> u != null && u.contains("/props/"));
        for (String u : found) {
            if (u == null) continue;
            if (props && !u.contains("/props/")) continue;
            if (!u.startsWith("https://")) continue;
            String host;
            try {
                host = URI.create(u.split("\\?")[0].replace(" ", "%20")).getHost();
            } catch (IllegalArgumentException e) {
                continue;
            }
            String lower = u.toLowerCase(Locale.ROOT);
            // Aqar's own hosts only: a crafted bookmark link must not slip another site's image into a listing.
            host = host == null ? null : host.toLowerCase(Locale.ROOT);
            if (host == null || !(host.equals("aqar.fm") || host.endsWith(".aqar.fm"))) continue;
            if (lower.matches(".*(logo|icon|avatar|sprite|placeholder|banner|badge|app-?store|google-?play).*")) continue;
            String path = u.split("\\?")[0];
            // The same photo in another size: Aqar's /props/<file>, or a size segment like 750x0 or w_800.
            String key = path.contains("/props/") ? path.substring(path.indexOf("/props/"))
                    : path.replaceAll("/(\\d{2,4}x\\d{1,4}|w_\\d+|thumb|small|medium|large)/", "/");
            if (seen.add(key)) out.add(u);
            if (out.size() >= ListingInput.MAX_PHOTOS) break;
        }
        return new ArrayList<>(out);
    }

    /** 7xxxxxxxxx numbers that appear within a short distance after a license label. */
    static List<String> licensesNearLabel(String raw) {
        Set<String> out = new LinkedHashSet<>();
        for (String snippet : around(raw, LICENSE_LABEL, 160)) {
            Matcher m = LICENSE.matcher(snippet);
            while (m.find()) out.add(m.group());
        }
        return new ArrayList<>(out);
    }

    static LocalDate expiryNearLabel(String raw) {
        for (String snippet : around(raw, EXPIRY_LABEL, 120)) {
            Matcher m = DATE.matcher(snippet);
            while (m.find()) {
                LocalDate d = ListingRowParser.date(m.group());
                if (d != null && d.getYear() > 2020 && d.getYear() < 2100) return d;
            }
        }
        return null;
    }

    /** Text following each label match, tags stripped, at most 40 snippets. */
    static List<String> around(String raw, Pattern label, int after) {
        List<String> out = new ArrayList<>();
        Matcher m = label.matcher(raw);
        while (m.find() && out.size() < 40) {
            int end = Math.min(raw.length(), m.end() + after);
            out.add(raw.substring(m.start(), end).replaceAll("<[^>]*>", " ").replaceAll("\\s+", " "));
        }
        return out;
    }

    static URI validate(String raw) {
        try {
            URI u = URI.create(raw == null ? "" : raw.trim());
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            if (!"https".equalsIgnoreCase(u.getScheme()) || !HOSTS.contains(host)) {
                throw ApiException.badRequest("not_aqar", "الصق رابط إعلان من موقع عقار يبدأ بـ https://sa.aqar.fm/");
            }
            return u;
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("not_aqar", "الرابط غير صالح.");
        }
    }
}
