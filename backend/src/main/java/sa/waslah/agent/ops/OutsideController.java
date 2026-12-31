package sa.waslah.agent.ops;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The web address of {@link OutsideWatch}, for the team. */
@RestController
class OutsideController {

    private final OutsideWatch watch;

    OutsideController(OutsideWatch watch) {
        this.watch = watch;
    }

    @GetMapping("/api/ops/outside")
    List<OutsideWatch.Trouble> recent() {
        return watch.recent();
    }
}
