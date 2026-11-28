package sa.waslah.agent.listing;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.util.LinkedMultiValueMap;
import sa.waslah.agent.IntegrationTest;
import sa.waslah.agent.agent.llm.Llm;
import sa.waslah.agent.agent.llm.ScriptedLlmClient;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.listing.importing.AqarLinkImporter;
import sa.waslah.agent.listing.importing.ImportService;
import sa.waslah.agent.listing.importing.PageFetcher;
import sa.waslah.agent.tenant.TenantContext;

/** Spreadsheet import, Aqar link drafts, the license guard and plan limits, against a real database. */
class ListingsFlowTest extends IntegrationTest {

    @TestConfiguration
    static class FakePages {
        static volatile String html = "";

        @Bean
        @Primary
        PageFetcher fakePageFetcher() {
            return (URI uri) -> html;
        }
    }

    @Autowired TestRestTemplate http;
    @Autowired ImportService imports;
    @Autowired AqarLinkImporter aqar;
    @Autowired ListingStore listings;
    @Autowired LicenseGuardJob guard;
    @Autowired JdbcClient jdbc;
    @Autowired Llm.Client llm;

    String cookie;
    UUID office;

    @BeforeEach
    void signup() {
        String tag = UUID.randomUUID().toString().substring(0, 8);
        ResponseEntity<Map> res = http.postForEntity("/api/auth/signup", Map.of(
                "officeName", "مكتب " + tag, "falLicense", "12345678", "fullName", "مالك",
                "email", tag + "@list.sa", "password", "password123"), Map.class);
        cookie = res.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";")[0];
        office = UUID.fromString(String.valueOf(res.getBody().get("officeId")));
        ((ScriptedLlmClient) llm).reset();
    }

    @Test
    void searchByDistrictListExclusionAndArea() {
        TenantContext.run(office, () -> {
            add("شقة الملقا", "حي الملقا", 65000, 160, "7200500001");
            add("شقة القيروان", "القيروان", 48000, 120, "7200500002");
            add("شقة الروضة", "الروضة", 42000, 140, "7200500003");
        });
        List<String> any = TenantContext.call(office, () -> listings.search(new ListingStore.Query(
                "RENT", "شقه", List.of("ملقا", "القيروان"), List.of(), null, null, null, null, 10)))
                .stream().map(ListingStore.Listing::adLicense).toList();
        assertThat(any).containsExactly("7200500002", "7200500001");

        List<String> nearby = TenantContext.call(office, () -> listings.search(new ListingStore.Query(
                null, "شقة", RiyadhAreas.Area.NORTH.districts, List.of("الملقا"), null, null, null, null, 10)))
                .stream().map(ListingStore.Listing::adLicense).toList();
        assertThat(nearby).containsExactly("7200500002");

        List<String> big = TenantContext.call(office, () -> listings.search(new ListingStore.Query(
                null, null, List.of(), List.of(), null, null, null, new BigDecimal("150"), 10)))
                .stream().map(ListingStore.Listing::adLicense).toList();
        assertThat(big).containsExactly("7200500001");

        // A multi-word type also matches the title: "شقة الملقا" finds the listing titled so.
        List<String> titled = TenantContext.call(office, () -> listings.search(new ListingStore.Query(
                null, "شقة الملقا", List.of(), List.of(), null, null, null, null, 10)))
                .stream().map(ListingStore.Listing::adLicense).toList();
        assertThat(titled).containsExactly("7200500001");
    }

    private void add(String title, String district, long price, int area, String license) {
        listings.upsert(office, new ListingInput(title, district, "شقة", "RENT", BigDecimal.valueOf(price),
                BigDecimal.valueOf(area), 3, license, LocalDate.now().plusMonths(6), true, null, null, null, null,
                List.of(), null, "MANUAL", null));
    }

    @Test
    void csvUploadPreviewCommitAndReimportUpdates() {
        String csv = """
                الحي,نوع العقار,الغرض,السعر,رقم ترخيص الإعلان,تاريخ انتهاء الترخيص,الموقع
                النرجس,فلة,بيع,"1,950,000",7200418836,2027-06-30,"24.8521, 46.6487"
                الملقا,شقة,إيجار,65 ألف,7200402271,1448/11/01,
                الياسمين,دور,ايجار,85000,123,2027-01-01,
                """;
        Map<?, ?> preview = upload("listings.csv", csv.getBytes(StandardCharsets.UTF_8));
        assertThat(preview.get("total")).isEqualTo(3);
        assertThat(preview.get("ready")).isEqualTo(2);
        assertThat(preview.get("invalid")).isEqualTo(1);

        Map<?, ?> done = post("/api/imports/" + preview.get("batchId") + "/commit", Map.of());
        assertThat(done.get("created")).isEqualTo(2);
        assertThat(done.get("skipped")).isEqualTo(1);

        List<ListingStore.Listing> all = TenantContext.call(office, listings::all);
        assertThat(all).hasSize(2);
        assertThat(all).anyMatch(l -> l.hasLocation() && l.propertyType().equals("فيلا"));

        String again = "الحي,النوع,الغرض,السعر,رقم الترخيص,تاريخ الانتهاء\nالنرجس,فيلا,بيع,1900000,7200418836,2027-06-30\n";
        Map<?, ?> p2 = upload("update.csv", again.getBytes(StandardCharsets.UTF_8));
        Map<?, ?> d2 = post("/api/imports/" + p2.get("batchId") + "/commit", Map.of());
        assertThat(d2.get("updated")).isEqualTo(1);
        assertThat(d2.get("created")).isEqualTo(0);
        BigDecimal price = TenantContext.call(office, () -> jdbc.sql("select price from listings where ad_license = '7200418836'")
                .query(BigDecimal.class).single());
        assertThat(price).isEqualByComparingTo("1900000");
        // The location from the first import is kept when the update has none.
        assertThat(TenantContext.call(office, listings::all)).anyMatch(l -> l.adLicense().equals("7200418836") && l.hasLocation());
    }

    @Test
    void xlsxUploadWithDateCells() throws Exception {
        byte[] xlsx;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            var sheet = wb.createSheet("عقارات");
            var h = sheet.createRow(0);
            String[] headers = {"الحي", "النوع", "الغرض", "السعر", "رقم ترخيص الإعلان", "تاريخ انتهاء الترخيص"};
            for (int i = 0; i < headers.length; i++) h.createCell(i).setCellValue(headers[i]);
            var r = sheet.createRow(1);
            r.createCell(0).setCellValue("العارض");
            r.createCell(1).setCellValue("أرض");
            r.createCell(2).setCellValue("للبيع");
            r.createCell(3).setCellValue(1350000);
            r.createCell(4).setCellValue("7200388712");
            var dateCell = r.createCell(5);
            dateCell.setCellValue(java.time.LocalDate.of(2027, 3, 22));
            var style = wb.createCellStyle();
            style.setDataFormat(wb.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd"));
            dateCell.setCellStyle(style);
            wb.write(out);
            xlsx = out.toByteArray();
        }
        Map<?, ?> preview = upload("listings.xlsx", xlsx);
        assertThat(preview.get("ready")).isEqualTo(1);
        post("/api/imports/" + preview.get("batchId") + "/commit", Map.of());
        LocalDate expiry = TenantContext.call(office, () -> listings.all().get(0).licenseExpiry());
        assertThat(expiry).isEqualTo(LocalDate.of(2027, 3, 22));
    }

    @Test
    void aqarDraftKeepsOnlyLicensesPrintedOnThePage() {
        FakePages.html = """
                <html><head><title>فيلا للبيع في حي القيروان</title>
                <meta property="og:image" content="https://images.aqar.fm/1.jpg"></head>
                <body>فيلا درج داخلي، المساحة 360 م2، السعر 2,100,000 ريال. رقم ترخيص الإعلان: 7200436621 صالح حتى 1448/10/30</body></html>""";
        ((ScriptedLlmClient) llm).thenExtract("""
                {"title":"فيلا درج داخلي","district":"حي القيروان","property_type":"فيلا","purpose":"SALE","price":2100000,
                 "area_sqm":360,"rooms":null,"ad_license":"7200436621","license_expiry":"1448/10/30"}""");
        AqarLinkImporter.Draft d = TenantContext.call(office, () -> aqar.draft("https://sa.aqar.fm/ad/123"));
        assertThat(d.listing().adLicense()).isEqualTo("7200436621");
        assertThat(d.listing().district()).isEqualTo("القيروان");
        assertThat(d.listing().photoUrls()).containsExactly("https://images.aqar.fm/1.jpg");
        assertThat(d.missing()).isEmpty();

        ((ScriptedLlmClient) llm).thenExtract("{\"ad_license\":\"7299999999\",\"price\":2100000}");
        AqarLinkImporter.Draft guessed = TenantContext.call(office, () -> aqar.draft("https://sa.aqar.fm/ad/123"));
        assertThat(guessed.listing().adLicense()).as("falls back to the one license on the page").isEqualTo("7200436621");
        assertThat(guessed.warnings()).isNotEmpty();
    }

    @Test
    void aqarDraftFindsLicenseAndPhotosInEmbeddedPageData() {
        FakePages.html = """
                <html><head><title>شقة للبيع في حي الملقا</title>
                <meta property="og:image" content="https://images.aqar.fm/listing/main.jpg"></head>
                <body><div id="app"></div>
                <script id="__NEXT_DATA__" type="application/json">{"props":{"listing":{"price":1600000,
                "rega":{"advertisementLicenseNumber":"7100293425","licenseEndDate":"2027-04-30"},
                "imgs":["https:\\/\\/images.aqar.fm\\/listing\\/a.jpg","https:\\/\\/images.aqar.fm\\/listing\\/b.webp?w=800"],
                "brokerLogo":"https://images.aqar.fm/logos/office.png","falLicense":"1100012345"}}}</script>
                </body></html>""";
        ((ScriptedLlmClient) llm).thenExtract("{\"title\":\"شقة للبيع\",\"district\":\"الملقا\",\"property_type\":\"شقة\",\"purpose\":\"SALE\",\"price\":1600000}");
        AqarLinkImporter.Draft d = TenantContext.call(office, () -> aqar.draft("https://sa.aqar.fm/ad/456"));
        assertThat(d.listing().adLicense()).isEqualTo("7100293425");
        assertThat(d.listing().licenseExpiry()).isEqualTo(java.time.LocalDate.of(2027, 4, 30));
        assertThat(d.listing().photoUrls()).containsExactly(
                "https://images.aqar.fm/listing/main.jpg", "https://images.aqar.fm/listing/a.jpg",
                "https://images.aqar.fm/listing/b.webp?w=800");
    }

    @Test
    void pastedAdTextBecomesADraftWithItsLicense() {
        String pasted = """
                شقة للإيجار في حي النرجس
                السعر ٦٠٬٠٠٠ ريال سنوياً · المساحة 150 م² · 3 غرف
                رقم ترخيص الإعلان 7200511122
                تاريخ انتهاء الترخيص 2027-03-01""";
        ((ScriptedLlmClient) llm).thenExtract("""
                {"title":"شقة للإيجار في النرجس","district":"حي النرجس","property_type":"شقة","purpose":"RENT","price":60000,
                 "area_sqm":150,"rooms":3,"ad_license":"7200511122","license_expiry":"2027-03-01"}""");
        AqarLinkImporter.Draft d = TenantContext.call(office, () -> aqar.fromText(pasted));
        assertThat(d.listing().adLicense()).isEqualTo("7200511122");
        assertThat(d.listing().district()).isEqualTo("النرجس");
        assertThat(d.listing().licenseExpiry()).isEqualTo(LocalDate.of(2027, 3, 1));
        assertThat(d.listing().source()).isEqualTo("MANUAL");
        assertThat(d.listing().sourceUrl()).isNull();
        assertThat(d.listing().photoUrls()).isEmpty();
        assertThat(d.missing()).isEmpty();

        // Over HTTP too, as the listings page calls it.
        ((ScriptedLlmClient) llm).thenExtract("{\"district\":\"النرجس\",\"purpose\":\"RENT\",\"price\":60000}");
        HttpHeaders h = new HttpHeaders();
        h.add(HttpHeaders.COOKIE, cookie);
        ResponseEntity<Map> r = http.exchange("/api/imports/ad-text", org.springframework.http.HttpMethod.POST,
                new org.springframework.http.HttpEntity<>(Map.of("text", pasted), h), Map.class);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(((Map) r.getBody().get("listing")).get("adLicense")).isEqualTo("7200511122");
    }

    @Test
    void aPastedLicenseTheModelInventedIsDropped() {
        ((ScriptedLlmClient) llm).thenExtract("{\"ad_license\":\"7299999999\",\"district\":\"الملقا\",\"price\":900000}");
        AqarLinkImporter.Draft d = TenantContext.call(office, () -> aqar.fromText(
                "فيلا للبيع في الملقا بسعر 900 ألف ريال، المساحة 400 متر، اتصل للتفاصيل والمعاينة"));
        assertThat(d.listing().adLicense()).isNull();
        assertThat(d.warnings()).isNotEmpty();
        assertThat(d.missing()).contains("رقم ترخيص الإعلان");
    }

    @Test
    void anAdSentFromTheOpenAqarPageKeepsItsLinkAndAqarPhotos() {
        String page = """
                شقة للبيع في حي الملقا | عقار
                السعر 1,600,000 ريال · المساحة 180 م²
                "rega":{"advertisementLicenseNumber":"7100293425","licenseEndDate":"2027-04-30"}""";
        ((ScriptedLlmClient) llm).thenExtract("{\"title\":\"شقة للبيع\",\"district\":\"الملقا\",\"property_type\":\"شقة\",\"purpose\":\"SALE\",\"price\":1600000}");
        AqarLinkImporter.Draft d = TenantContext.call(office, () -> aqar.fromBrowser(page, "https://sa.aqar.fm/ad/456",
                java.util.List.of("https://images.aqar.fm/listing/a.jpg", "https://images.aqar.fm/logos/office.png",
                        "https://evil.example/x.jpg", "https://aqar.fm.evil.example/y.jpg", "http://images.aqar.fm/z.jpg")));
        assertThat(d.listing().adLicense()).as("found in the embedded data the bookmark sent").isEqualTo("7100293425");
        assertThat(d.listing().licenseExpiry()).isEqualTo(LocalDate.of(2027, 4, 30));
        assertThat(d.listing().photoUrls()).containsExactly("https://images.aqar.fm/listing/a.jpg");
        assertThat(d.listing().source()).isEqualTo("AQAR_LINK");
        assertThat(d.listing().sourceUrl()).isEqualTo("https://sa.aqar.fm/ad/456");

        // A link that isn't Aqar's is dropped; the text still counts as the office's own entry.
        ((ScriptedLlmClient) llm).thenExtract("{\"district\":\"الملقا\"}");
        AqarLinkImporter.Draft other = TenantContext.call(office, () -> aqar.fromBrowser(page, "https://evil.example/ad", java.util.List.of()));
        assertThat(other.listing().source()).isEqualTo("MANUAL");
        assertThat(other.listing().sourceUrl()).isNull();
    }

    @Test
    void aqarPageIconsNeverCrowdOutTheAdsPhotos() {
        java.util.List<String> page = new java.util.ArrayList<>();
        for (int i = 0; i < 12; i++) page.add("https://assets.aqar.fm/ui/marker-" + i + ".png");
        page.add("https://images.aqar.fm/webp/750x0/props/024495149_1792684563970.jpg");
        page.add("https://images.aqar.fm/webp/350x0/props/024495149_1792684563970.jpg");
        page.add("https://images.aqar.fm/webp/750x0/props/024495144_1792684563962.jpg");
        assertThat(AqarLinkImporter.keepPhotos(page)).containsExactly(
                "https://images.aqar.fm/webp/750x0/props/024495149_1792684563970.jpg",
                "https://images.aqar.fm/webp/750x0/props/024495144_1792684563962.jpg");
    }

    @Test
    void tooLittlePastedTextIsTurnedBack() {
        try {
            aqar.fromText("شقة للإيجار");
            throw new AssertionError("expected rejection");
        } catch (ApiException e) {
            assertThat(e.code()).isEqualTo("ad_text_short");
        }
    }

    @Test
    void aqarRejectsOtherSites() {
        try {
            aqar.draft("https://example.com/ad/1");
            throw new AssertionError("expected rejection");
        } catch (ApiException e) {
            assertThat(e.code()).isEqualTo("not_aqar");
        }
    }

    @Test
    void licenseGuardAlertsOnceForExpiringAndExpired() {
        TenantContext.run(office, () -> {
            listings.upsert(office, input("7200000001", LocalDate.now().plusDays(3)));
            listings.upsert(office, input("7200000002", LocalDate.now().minusDays(1)));
            listings.upsert(office, input("7200000003", LocalDate.now().plusDays(60)));
        });
        assertThat(TenantContext.call(office, () -> guard.runFor(office, LocalDate.now()))).isEqualTo(2);
        assertThat(TenantContext.call(office, () -> guard.runFor(office, LocalDate.now()))).isZero();
        ResponseEntity<List> alerts = http.exchange("/api/alerts", org.springframework.http.HttpMethod.GET, auth(null), List.class);
        assertThat(alerts.getBody()).hasSize(2);
    }

    @Test
    void basicPlanAllowsOneMarketer() {
        assertThat(postStatus("/api/marketers", Map.of("name", "خالد", "waPhone", "966551840022"))).isEqualTo(HttpStatus.OK);
        assertThat(postStatus("/api/marketers", Map.of("name", "سارة", "waPhone", "966569120477"))).isEqualTo(HttpStatus.CONFLICT);
    }

    // ---- helpers ----

    private ListingInput input(String license, LocalDate expiry) {
        return new ListingInput("شقة", "الملقا", "شقة", "RENT", new BigDecimal("60000"), null, 3, license, expiry, true,
                null, null, null, null, null, null, "MANUAL", null);
    }

    private Map<?, ?> upload(String name, byte[] bytes) {
        LinkedMultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return name;
            }
        });
        HttpHeaders h = new HttpHeaders();
        h.add(HttpHeaders.COOKIE, cookie);
        h.setContentType(MediaType.MULTIPART_FORM_DATA);
        ResponseEntity<Map> res = http.postForEntity("/api/imports", new HttpEntity<>(form, h), Map.class);
        assertThat(res.getStatusCode()).as(String.valueOf(res.getBody())).isEqualTo(HttpStatus.OK);
        return res.getBody();
    }

    private Map<?, ?> post(String path, Object body) {
        ResponseEntity<Map> res = http.postForEntity(path, auth(body), Map.class);
        assertThat(res.getStatusCode()).as(String.valueOf(res.getBody())).isEqualTo(HttpStatus.OK);
        return res.getBody();
    }

    private HttpStatus postStatus(String path, Object body) {
        return HttpStatus.valueOf(http.postForEntity(path, auth(body), String.class).getStatusCode().value());
    }

    private HttpEntity<Object> auth(Object body) {
        HttpHeaders h = new HttpHeaders();
        h.add(HttpHeaders.COOKIE, cookie);
        h.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(body, h);
    }
}
