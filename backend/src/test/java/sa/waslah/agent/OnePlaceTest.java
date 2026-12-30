package sa.waslah.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Rules that have one home. Writing one again somewhere else fails here, with the name of the class to use. */
class OnePlaceTest {

    static List<String> filesWith(String text) throws IOException {
        try (Stream<Path> all = Files.walk(Path.of("src/main/java"))) {
            return all.filter(p -> p.toString().endsWith(".java")).filter(p -> {
                try {
                    return Files.readString(p).contains(text);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }).map(p -> p.getFileName().toString()).toList();
        }
    }

    @Test
    void theRiyadhClock() throws IOException {
        assertThat(filesWith("ZoneId.of(\"Asia/Riyadh\")")).as("use Riyadh.ZONE").isEmpty();
        assertThat(filesWith("LocalDate.now()")).as("the server's date is UTC: use Riyadh.today()").isEmpty();
    }

    @Test
    void theListOfOffices() throws IOException {
        assertThat(filesWith("select distinct office_id from users")).as("use Offices.each or Offices.ids").containsExactly("Offices.java");
    }

    @Test
    void whatCustomersMayBeShown() throws IOException {
        assertThat(filesWith(".licenseValid(")).as("use Listing.available()").isEmpty();
    }

    @Test
    void alertingAMarketer() throws IOException {
        assertThat(filesWith("Kind.HANDOFF")).as("use WhatsAppSender.toMarketer").containsExactly("WhatsAppSender.java");
    }

    @Test
    void startingAMessage() throws IOException {
        assertThat(filesWith(".sendTemplate(")).as("use WhatsAppSender").containsExactly("WhatsAppSender.java");
    }

    @Test
    void theOperatorDoorAndItsLog() throws IOException {
        assertThat(filesWith("ops.require(")).as("OpsGate asks for every address under /api/ops").containsExactly("OpsGate.java");
        assertThat(filesWith("insert into ops_audit")).as("use OpsAudit.record").containsExactly("OpsAudit.java");
    }

    @Test
    void theShapeOfANumber() throws IOException {
        assertThat(filesWith("9665\\\\d")).as("use SaudiNumbers").containsExactly("SaudiNumbers.java");
    }

    /** Each of these is a type that knows its own rules (Cycle.months, Stage.atLeast, Invoice.payable…). */
    @Test
    void wordsThatAreTypes() throws IOException {
        for (String w : List.of("TRIAL", "PAST_DUE", "MONTHLY", "ANNUAL", "OVERAGE", "DUE", "PAID", "SALE", "RENT", "WON", "LOST", "HOT", "COLD",
                "PENDING_APPROVAL", "SELF_VISIT", "BID", "CUSTOMER", "AGENT", "HUMAN", "IN", "OUT", "PENDING", "APPROVED", "ERROR",
                "VERIFIED", "REJECTED", "PENDING_REVIEW", "MARKETER", "OWNER", "ISSUE", "SOLD", "DONE", "MANUAL", "OPEN", "CLAIMED")) {
            assertThat(filesWith("\"" + w + "\".equals(")).as("compare the type, not the text \"%s\"", w).isEmpty();
            assertThat(filesWith("case \"" + w + "\"")).as("switch on the type, not the text \"%s\"", w).isEmpty();
        }
    }
}
