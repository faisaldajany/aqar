package sa.waslah.agent.billing;

import java.util.UUID;

/** What billing tells whoever brings offices to Hidaa and earns from them. Billing knows nothing else about them. */
public interface Referrals {

    /** The office used this marketer's code. Runs as the office. */
    void attribute(UUID promoCodeId, UUID affiliateId);

    /** The office removed the code before paying with it. */
    void detach(UUID promoCodeId);

    /** The code now belongs to another marketer, or to nobody. */
    void reassign(UUID promoCodeId, UUID affiliateId);

    void onPaid(UUID invoiceId);

    void onRefund(UUID invoiceId);
}
