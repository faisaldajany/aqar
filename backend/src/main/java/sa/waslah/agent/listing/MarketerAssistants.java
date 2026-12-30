package sa.waslah.agent.listing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.billing.PlanLimits;
import sa.waslah.agent.common.ApiException;
import sa.waslah.agent.conversation.Staff;

/**
 * Which marketers may give Hidaa work from their own WhatsApp. Off until the office turns it on for each, because it lets
 * them change listings, which their portal login does not. Runs as the office.
 */
@Component
public class MarketerAssistants implements Staff {

    private final JdbcClient jdbc;
    private final MarketerStore marketers;
    private final PlanLimits plans;

    MarketerAssistants(JdbcClient jdbc, MarketerStore marketers, PlanLimits plans) {
        this.jdbc = jdbc;
        this.marketers = marketers;
        this.plans = plans;
    }

    @Override
    public boolean writesFrom(String waId) {
        return of(waId).isPresent();
    }

    /** The marketer with this number, when the office lets them use it and its plan has it. */
    public Optional<MarketerStore.Marketer> of(String waId) {
        Optional<UUID> id = jdbc.sql("select id from marketers where active and assistant and wa_phone = ? order by created_at limit 1")
                .param(waId).query(UUID.class).optional();
        return id.filter(x -> plans.has(PlanLimits.Feature.ASSISTANT)).flatMap(marketers::find);
    }

    List<MarketerStore.Marketer> turn(UUID marketer, boolean on) {
        if (on) plans.require(PlanLimits.Feature.ASSISTANT);
        int n = jdbc.sql("update marketers set assistant = ? where id = ? and active").params(on, marketer).update();
        if (n == 0) throw ApiException.notFound("no_marketer", "المسوق غير موجود");
        return marketers.active();
    }
}
