package sa.waslah.agent.insights;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.common.ClientIp;

/** The web address of {@link AdSources}. */
@RestController
class AdSourcesController {

    private final AdSources sources;

    AdSourcesController(AdSources sources) {
        this.sources = sources;
    }

    @GetMapping("/api/sources")
    List<AdSources.Source> list() {
        return sources.list();
    }

    @PostMapping("/api/sources")
    List<AdSources.Source> add(@RequestBody AdSources.Edit e) {
        return sources.add(e);
    }

    @PutMapping("/api/sources/{id}")
    List<AdSources.Source> edit(@PathVariable UUID id, @RequestBody AdSources.Edit e) {
        return sources.edit(id, e);
    }

    @DeleteMapping("/api/sources/{id}")
    List<AdSources.Source> archive(@PathVariable UUID id) {
        return sources.archive(id);
    }

    @GetMapping("/api/public/s/{code}")
    ResponseEntity<Void> open(@PathVariable String code, HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.FOUND).cacheControl(CacheControl.noStore()).location(sources.open(code, ClientIp.hash(http, "ad"))).build();
    }
}
