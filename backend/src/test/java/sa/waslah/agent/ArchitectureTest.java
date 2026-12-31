package sa.waslah.agent;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The shape of the code (docs/architecture.md), read from the source so breaking it fails the build. */
class ArchitectureTest {

    static final Path ROOT = Path.of("src/main/java/sa/waslah/agent");
    static final Pattern IMPORT = Pattern.compile("^import (?:static )?sa\\.waslah\\.agent\\.([a-z]+)\\.", Pattern.MULTILINE);

    /** From the bottom up. A package uses only the ones above it in this list, never one on its own line or below. */
    static final List<List<String>> LAYERS = List.of(
            List.of("outside"),
            List.of("config", "tenant", "conversation", "text", "llm"),
            List.of("common", "office"),
            List.of("billing", "privacy"),
            List.of("auth", "whatsapp"),
            List.of("calls", "dev", "listing", "rental", "support"),
            List.of("booking", "customers", "report"),
            List.of("agent", "insights", "settings", "ops", "partners"),
            List.of("admin"),
            List.of("affiliate"));

    static List<Path> sources() throws IOException {
        try (Stream<Path> all = Files.walk(ROOT)) {
            return all.filter(p -> p.toString().endsWith(".java")).toList();
        }
    }

    static int layer(String pkg) {
        for (int i = 0; i < LAYERS.size(); i++) if (LAYERS.get(i).contains(pkg)) return i;
        throw new AssertionError("Give the package " + pkg + " a place in LAYERS");
    }

    @Test
    void packagesDependInOneDirection() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path p : sources()) {
            if (p.getParent().equals(ROOT)) continue;
            String mine = ROOT.relativize(p).getName(0).toString();
            Matcher m = IMPORT.matcher(Files.readString(p));
            while (m.find()) {
                String other = m.group(1);
                if (!other.equals(mine) && layer(other) >= layer(mine)) wrong.add(p.getFileName() + " (" + mine + ") uses " + other);
            }
        }
        assertThat(wrong).as("let the lower package declare an interface, as billing.Referrals and conversation.IncomingText do").isEmpty();
    }

    @Test
    void theWebLayerRunsNoSql() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path p : sources()) {
            String s = Files.readString(p);
            if (s.contains("@RestController") && s.contains("JdbcClient")) wrong.add(p.getFileName().toString());
        }
        assertThat(wrong).as("a controller names the address and hands over; the class behind it does the work").isEmpty();
    }

    @Test
    void theRestKnowsNothingOfTheWeb() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path p : sources()) {
            String s = Files.readString(p);
            if (s.contains("@Service") && (s.contains("jakarta.servlet") || s.contains("http.ResponseEntity"))) wrong.add(p.getFileName().toString());
        }
        assertThat(wrong).as("take what is needed from the request in the controller, and build the response there").isEmpty();
    }

    /** A class this long is usually two. Find what in it changes for a different reason, and give that a class. */
    @Test
    void noClassGrowsTooLong() throws IOException {
        List<String> wrong = new ArrayList<>();
        for (Path p : sources()) {
            int lines = Files.readAllLines(p).size();
            if (lines > 350) wrong.add(p.getFileName() + ": " + lines + " lines");
        }
        assertThat(wrong).isEmpty();
    }
}
