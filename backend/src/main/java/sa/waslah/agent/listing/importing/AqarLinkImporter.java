package sa.waslah.agent.listing.importing;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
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
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.stereotype.Service;
import sa.waslah.agent.agent.llm.Llm;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.listing.ListingInput;
import sa.waslah.agent.listing.PriceType;
import sa.waslah.agent.listing.PropertyTypes;

/**
 * Turns an ad into a draft listing for the office to confirm: either a public Aqar listing URL, or the ad's text
 * pasted by the office (Aqar refuses automated reads of its pages, so pasting is the dependable way in).
 * The text goes to the model for structured extraction; every value is then checked in code.
 * In particular the ad license is kept only if that exact number appears in the text, so a
 * model guess can never become a published license.
 *
 * Aqar has no public API; reading a link depends on its public page and can stop working if Aqar changes it.
 */
@Service
public class AqarLinkImporter {

    /**
     * What the bookmark read from the ad's own record in the Aqar page: the license number, its end date as Aqar
     * shows it (dd/MM/yyyy) and the map pin. Any of them may be missing.
     */
    public record Facts(String license, String licenseEnd, Double latitude, Double longitude) {
    }

    /** Most photos a listing keeps; the upload endpoint holds the same limit. */
    public static final int MAX_PHOTOS = 20;

    public record Draft(ListingInput listing, List<String> warnings, List<String> missing) {
    }

    static final Set<String> HOSTS = Set.of("sa.aqar.fm", "aqar.fm", "www.aqar.fm");
    private static final Pattern LICENSE = Pattern.compile("(?<!\\d)7\\d{9}(?!\\d)");
    private static final int MAX_TEXT = 30_000;
    /** Shorter than this, a pasted ad cannot hold the price, area, district and license together. */
    static final int MIN_PASTED = 40;
    /** Labels that sit next to the ad license on Aqar pages, in visible text or the page's embedded data. */
    private static final Pattern LICENSE_LABEL = Pattern.compile(
            "ترخيص|رخصة الإعلان|رخصة الاعلان|license|advertis|rega", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXPIRY_LABEL = Pattern.compile("انتهاء|ينتهي|expir|end_date|endDate", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE = Pattern.compile(
            "(\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}|\\d{1,2}[-/]\\d{1,2}[-/]\\d{4})");
    private static final Pattern IMAGE = Pattern.compile(
            "https://[^\"'\\s<>()]+?\\.(?:jpe?g|png|webp)(?:\\?[^\"'\\s<>()]*)?", Pattern.CASE_INSENSITIVE);

    private static final String INSTRUCTION = """
            You extract one Saudi real-estate listing from the text of its ad (a web page or text the office pasted).
            Return only values written in the text; use null for anything not stated. Do not guess.
            purpose is SALE or RENT. price is a number in SAR (annual rent for RENT).
            price_type is BID when the ad is open to bids (على السوم، السوم واصل، سومة) and price is then the bid reached so far;
            FINAL when it says the price is the owner's last (الحد، حده، سعر نهائي); otherwise FIXED. When it gives both the bid
            reached and the حد, price_type is BID, price is the bid, and limit_price is the حد.
            ad_license is the advertising license number (رقم ترخيص الإعلان) exactly as written.
            license_expiry is the license end date exactly as written (Hijri or Gregorian).
            district is the Riyadh district name in Arabic without the word حي.""";

    private final PageFetcher fetcher;
    private final Llm.Client llm;
    private final ObjectMapper json;

    public AqarLinkImporter(PageFetcher fetcher, Llm.Client llm, ObjectMapper json) {
        this.fetcher = fetcher;
        this.llm = llm;
        this.json = json;
    }

    public Draft draft(String rawUrl) {
        URI uri = validate(rawUrl);
        String html = fetcher.fetch(uri);
        Document doc = Jsoup.parse(html, uri.toString());

        StringBuilder text = new StringBuilder();
        text.append(doc.title()).append('\n');
        for (Element m : doc.select("meta[property=og:title], meta[property=og:description], meta[name=description]")) {
            text.append(m.attr("content")).append('\n');
        }
        for (Element s : doc.select("script[type=application/ld+json]")) {
            text.append(s.data()).append('\n');
        }
        text.append(doc.body() == null ? "" : doc.body().text());
        // Aqar renders much of the listing from data embedded in scripts, so also scan the raw page.
        String raw = ListingRowParser.westernDigits(html.replace("\\/", "/").replace("\\u002F", "/"));
        StringBuilder near = new StringBuilder();
        for (String snippet : around(raw, LICENSE_LABEL, 160)) near.append(snippet).append('\n');
        for (String snippet : around(raw, EXPIRY_LABEL, 120)) near.append(snippet).append('\n');
        String pageText = ListingRowParser.westernDigits(near + "\n" + text);
        if (pageText.length() > MAX_TEXT) pageText = pageText.substring(0, MAX_TEXT);
        return extract(pageText, raw, photos(doc, raw), "AQAR_LINK", uri.toString());
    }

    /**
     * The ad's text as the office copied it from Aqar (or any listing site). Photos are added in the form after,
     * and the draft is the office's own entry (source MANUAL).
     */
    public Draft fromText(String pasted) {
        String text = pasted == null ? "" : ListingRowParser.westernDigits(pasted.strip());
        if (text.length() < MIN_PASTED) {
            throw ApiException.badRequest("ad_text_short",
                    "الصق نص الإعلان كاملاً: النوع والحي والسعر والمساحة ورقم ترخيص الإعلان.");
        }
        if (text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT);
        return extract(text, text, List.of(), "MANUAL", null);
    }

    /**
     * An ad sent by the «أرسل إلى حداء» bookmark from the Aqar page the office has open in its own browser: the
     * page's text (with the embedded license data it found), its address, its photo addresses, and the facts it read
     * from the ad's record. Only photos on Aqar's own hosts are kept, and the license must still be in the text.
     */
    public Draft fromBrowser(String pageText, String url, List<String> photoUrls) {
        return fromBrowser(pageText, url, photoUrls, null);
    }

    public Draft fromBrowser(String pageText, String url, List<String> photoUrls, Facts facts) {
        String text = pageText == null ? "" : ListingRowParser.westernDigits(pageText.strip());
        if (text.length() < MIN_PASTED) {
            throw ApiException.badRequest("ad_text_short", "لم يصل نص الإعلان من الصفحة. افتح صفحة الإعلان نفسها على عقار ثم اضغط الزر.");
        }
        if (text.length() > MAX_TEXT) text = text.substring(0, MAX_TEXT);
        String source = null;
        if (url != null && !url.isBlank()) {
            try {
                source = validate(url).toString();
            } catch (ApiException e) {
                source = null; // not an Aqar address: keep the text, drop the link
            }
        }
        List<String> photos = keepPhotos(photoUrls == null ? List.of() : photoUrls.stream().limit(60).toList());
        return withFacts(extract(text, text, photos, source == null ? "MANUAL" : "AQAR_LINK", source), facts, text);
    }

    /**
     * The ad's record on Aqar beats the model's reading: its license (when the text carries it too, as the bookmark
     * writes it there), its end date and its map pin replace what was extracted, and fill what was missing.
     */
    static Draft withFacts(Draft d, Facts facts, String text) {
        if (facts == null) return d;
        ListingInput in = d.listing();
        List<String> warnings = new ArrayList<>(d.warnings());
        List<String> missing = new ArrayList<>(d.missing());

        String license = in.adLicense();
        String fl = facts.license() == null ? "" : facts.license().trim();
        if (fl.matches("7\\d{9}") && text.contains(fl)) {
            if (license != null && !license.equals(fl)) {
                warnings.add("رقم الترخيص من بيانات إعلان عقار يختلف عمّا في النص؛ اعتمدنا رقم الإعلان " + fl + ".");
            }
            warnings.remove("رقم الترخيص المستخرج غير موجود في نص الإعلان، فلم يُعتمد.");
            license = fl;
            missing.remove("رقم ترخيص الإعلان");
        }

        LocalDate expiry = in.licenseExpiry();
        LocalDate fe = facts.licenseEnd() == null ? null : ListingRowParser.date(facts.licenseEnd());
        if (fe != null) {
            expiry = fe;
            missing.remove("تاريخ انتهاء الترخيص");
        }

        Double lat = in.latitude();
        Double lng = in.longitude();
        Double fla = facts.latitude();
        Double flo = facts.longitude();
        if (fla != null && flo != null && fla > 15 && fla < 33 && flo > 34 && flo < 56) {
            lat = fla;
            lng = flo;
        }

        ListingInput out = new ListingInput(in.title(), in.district(), in.propertyType(), in.purpose(), in.price(),
                in.areaSqm(), in.rooms(), license, expiry, in.vacant(), in.marketerId(), lat, lng, in.videoUrl(),
                in.photoUrls(), in.description(), in.source(), in.sourceUrl(), in.priceType(), in.limitPrice());
        return new Draft(out, warnings, missing);
    }

    private Draft extract(String pageText, String raw, List<String> photos, String source, String sourceUrl) {
        JsonNode x;
        try {
            x = llm.extractJson(INSTRUCTION, pageText, schema());
        } catch (Llm.LlmException e) {
            throw ApiException.badGateway("extract_failed", "تعذّر قراءة بيانات الإعلان. حاول بعد قليل، أو أدخل العقار يدوياً.");
        }

        List<String> warnings = new ArrayList<>();
        Set<String> licensesOnPage = new LinkedHashSet<>();
        Matcher lm = LICENSE.matcher(raw);
        while (lm.find()) licensesOnPage.add(lm.group());
        List<String> labelled = licensesNearLabel(raw);

        String license = ListingRowParser.digits(text(x, "ad_license"));
        if (!license.isEmpty() && !licensesOnPage.contains(license)) {
            warnings.add("رقم الترخيص المستخرج غير موجود في نص الإعلان، فلم يُعتمد.");
            license = "";
        }
        if (license.isEmpty() && labelled.size() == 1) {
            license = labelled.get(0);
        } else if (license.isEmpty() && licensesOnPage.size() == 1) {
            license = licensesOnPage.iterator().next();
        }

        LocalDate expiry = ListingRowParser.date(text(x, "license_expiry"));
        if (expiry == null) expiry = expiryNearLabel(raw);
        if (expiry != null && expiry.isBefore(Riyadh.today())) {
            warnings.add("ترخيص الإعلان منتهٍ؛ لن يعرضه الوكيل حتى التجديد.");
        }
        String purpose = ListingRowParser.purpose(text(x, "purpose"));
        BigDecimal price = number(x, "price");
        BigDecimal area = number(x, "area_sqm");
        Integer rooms = x.path("rooms").canConvertToInt() ? x.path("rooms").asInt() : null;
        Double lat = x.path("latitude").isNumber() ? x.path("latitude").asDouble() : null;
        Double lng = x.path("longitude").isNumber() ? x.path("longitude").asDouble() : null;
        if (lat != null && lng != null && !(lat > 15 && lat < 33 && lng > 34 && lng < 56)) {
            lat = null;
            lng = null;
        }

        ListingInput in = new ListingInput(
                emptyToNull(text(x, "title")),
                emptyToNull(text(x, "district").replaceFirst("^حي\\s+", "")),
                emptyToNull(PropertyTypes.canonical(text(x, "property_type"))),
                purpose, price, area, rooms, emptyToNull(license), expiry, Boolean.TRUE, null, lat, lng, null,
                photos, emptyToNull(text(x, "description")), source, sourceUrl, PriceType.of(text(x, "price_type")).name(), number(x, "limit_price"));

        List<String> missing = new ArrayList<>();
        if (in.district() == null) missing.add("الحي");
        if (in.propertyType() == null) missing.add("نوع العقار");
        if (in.purpose() == null) missing.add("الغرض");
        if (in.price() == null) missing.add("السعر");
        if (in.adLicense() == null) missing.add("رقم ترخيص الإعلان");
        if (in.licenseExpiry() == null) missing.add("تاريخ انتهاء الترخيص");
        return new Draft(in, warnings, missing);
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
            if (out.size() >= MAX_PHOTOS) break;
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

    private ObjectNode schema() {
        ObjectNode s = json.createObjectNode().put("type", "object");
        ObjectNode p = s.putObject("properties");
        for (String f : new String[] {"title", "district", "property_type", "purpose", "ad_license", "license_expiry", "description", "price_type"}) {
            p.putObject(f).put("type", "string").put("nullable", true);
        }
        for (String f : new String[] {"price", "limit_price", "area_sqm", "latitude", "longitude"}) {
            p.putObject(f).put("type", "number").put("nullable", true);
        }
        p.putObject("rooms").put("type", "integer").put("nullable", true);
        return s;
    }

    private static String text(JsonNode x, String f) {
        JsonNode n = x.path(f);
        return n.isNull() || n.isMissingNode() ? "" : n.asText("").trim();
    }

    private static BigDecimal number(JsonNode x, String f) {
        JsonNode n = x.path(f);
        if (n.isNumber() && n.decimalValue().signum() > 0) return n.decimalValue();
        return n.isTextual() ? ListingRowParser.money(n.asText()) : null;
    }

    private static String emptyToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
