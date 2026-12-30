package sa.waslah.agent.customers;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import sa.waslah.agent.common.ApiException;

/** The web address of {@link CustomerImport}. The file comes with both calls: nothing is kept between them. */
@RestController
class CustomerImportController {

    private final CustomerImport imports;
    private final ObjectMapper json;

    CustomerImportController(CustomerImport imports, ObjectMapper json) {
        this.imports = imports;
        this.json = json;
    }

    @PostMapping("/api/customer-imports/preview")
    CustomerImport.Preview preview(@RequestParam("file") MultipartFile file, @RequestParam(required = false) String columns) throws IOException {
        return imports.preview(file.getOriginalFilename(), file.getBytes(), read(columns));
    }

    @PostMapping("/api/customer-imports")
    CustomerImport.Done add(@RequestParam("file") MultipartFile file, @RequestParam(required = false) String columns,
                            @RequestParam(defaultValue = "false") boolean agreed) throws IOException {
        return imports.add(file.getOriginalFilename(), file.getBytes(), read(columns), agreed);
    }

    @PostMapping("/api/customers/{id}/agreed")
    Map<String, Object> agreed(@PathVariable UUID id) {
        imports.agreed(id);
        return Map.of("agreed", true);
    }

    /** {"PHONE": 0, "NAME": null}. */
    private Map<CustomerRow.Field, Integer> read(String columns) {
        if (columns == null || columns.isBlank()) return null;
        try {
            Map<CustomerRow.Field, Integer> chosen = new EnumMap<>(CustomerRow.Field.class);
            json.readTree(columns).fields().forEachRemaining(e -> {
                if (e.getValue().isInt()) chosen.put(CustomerRow.Field.valueOf(e.getKey()), e.getValue().asInt());
            });
            return chosen;
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw ApiException.badRequest("bad_columns", "الأعمدة غير صحيحة");
        }
    }
}
