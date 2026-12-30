package sa.waslah.agent.billing;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.office.FalStatus;

/** Where the office stands: trial, paid, overdue or stopped. Must run under the office's tenant. */
@Component
public class Subscription {

    public record State(SubscriptionStatus status, PlanLimits.Plan plan, Cycle cycle, Instant trialEndsAt, Instant paidUntil,
                        FalStatus falStatus, Instant suspendedAt) {

        /** Whether the agent may answer customers right now. A suspended office never is. */
        public boolean serving(Instant now) {
            if (suspendedAt != null) return false;
            return switch (status) {
                case TRIAL -> trialEndsAt.isAfter(now);
                case ACTIVE, PAST_DUE -> true;
                case EXPIRED, CANCELLED -> false;
            };
        }

        public long trialDaysLeft(Instant now) {
            if (status != SubscriptionStatus.TRIAL || !trialEndsAt.isAfter(now)) return 0;
            return Math.max(1, (Duration.between(now, trialEndsAt).toHours() + 23) / 24);
        }
    }

    private final JdbcClient jdbc;

    public Subscription(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public State state() {
        return jdbc.sql("""
                        select subscription_status, plan, billing_cycle, trial_ends_at, paid_until, fal_status, suspended_at
                        from offices""")
                .query((rs, n) -> new State(SubscriptionStatus.valueOf(rs.getString(1)), PlanLimits.Plan.valueOf(rs.getString(2)), Cycle.valueOf(rs.getString(3)),
                        rs.getTimestamp(4).toInstant(), ts(rs.getTimestamp(5)), FalStatus.valueOf(rs.getString(6)), ts(rs.getTimestamp(7))))
                .single();
    }

    /** A paid subscription invoice: switch plan and extend the paid period from whichever is later, now or the current end. */
    public void activate(PlanLimits.Plan plan, Cycle cycle, Instant now) {
        activateFor(plan, cycle, cycle.months, now);
    }

    /** Extends the paid period by {@code months} on {@code plan}, from the later of now, the current end and the trial end. */
    public void activateFor(PlanLimits.Plan plan, Cycle cycle, int months, Instant now) {
        State s = state();
        Instant from = now;
        if (s.paidUntil() != null && s.paidUntil().isAfter(from)) from = s.paidUntil();
        if (s.status() == SubscriptionStatus.TRIAL && s.trialEndsAt().isAfter(from)) from = s.trialEndsAt();
        jdbc.sql("""
                update offices set plan = ?, billing_cycle = ?,
                       counted_from = case when subscription_status = 'TRIAL' then now() else counted_from end, subscription_status = 'ACTIVE',
                       paid_until = cast(? as timestamptz) + make_interval(months => ?)""")
                .params(plan.name(), cycle.name(), Timestamp.from(from), months).update();
    }

    /** A refunded period: paid-until moves back by the months it bought, not before now. */
    public void takeBack(int months) {
        jdbc.sql("update offices set paid_until = greatest(now(), paid_until - make_interval(months => ?)) where paid_until is not null")
                .param(months).update();
    }

    public void setStatus(SubscriptionStatus status) {
        jdbc.sql("update offices set subscription_status = ?").param(status.name()).update();
    }

    /** What held the office back was paid (extra conversations), and its period has not ended: it is active again. */
    void settled() {
        State s = state();
        if (s.status() == SubscriptionStatus.PAST_DUE && s.paidUntil() != null && s.paidUntil().isAfter(Instant.now())) {
            setStatus(SubscriptionStatus.ACTIVE);
        }
    }

    private static Instant ts(Timestamp t) {
        return t == null ? null : t.toInstant();
    }
}
