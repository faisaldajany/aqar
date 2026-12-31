package sa.waslah.agent.whatsapp;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import sa.waslah.agent.common.Riyadh;
import sa.waslah.agent.office.OfficeAlerts;
import sa.waslah.agent.outside.Outside;
import sa.waslah.agent.tenant.TenantContext;

/** Who is told when Meta refuses: the office, when only it can put it right; the team, when it is Meta itself. */
@Component
class MetaTrouble {

    /** What the clients report to, without knowing who listens. */
    interface Listener {
        Listener NONE = e -> { };

        void refused(MetaError e);
    }

    private final OfficeAlerts alerts;
    private final TransactionTemplate own;

    MetaTrouble(OfficeAlerts alerts, PlatformTransactionManager transactions) {
        this.alerts = alerts;
        this.own = new TransactionTemplate(transactions);
        own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW); // kept when the send it stopped is rolled back
    }

    void refused(MetaError e) {
        if (e.oneMessage()) return;
        Outside.failed(Outside.Service.META, e.cause(), "(" + (e.code() == 0 ? e.status() : e.code()) + ") " + e.said());
        if (!e.office()) return;
        TenantContext.current().ifPresent(office -> own.executeWithoutResult(s ->
                alerts.raise(office, "WHATSAPP_PROBLEM", null, "رسائل حداء متوقفة: " + e.words(), "wa-problem-" + e.code() + "-" + Riyadh.today())));
    }
}
