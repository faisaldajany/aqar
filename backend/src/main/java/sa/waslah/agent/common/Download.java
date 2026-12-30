package sa.waslah.agent.common;

import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** A text file someone saves: never cached on the way, since it holds customers. @param type its subtype, as in csv */
public record Download(String name, String group, String type, byte[] bytes) {

    public static Download csv(String name, byte[] bytes) {
        return new Download(name + ".csv", "text", "csv", bytes);
    }

    /** One JSON object per line. */
    public static Download jsonLines(String name, byte[] bytes) {
        return new Download(name + ".jsonl", "application", "x-ndjson", bytes);
    }

    public ResponseEntity<byte[]> response() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(new MediaType(group, type, StandardCharsets.UTF_8))
                .body(bytes);
    }
}
