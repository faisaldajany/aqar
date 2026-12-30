package sa.waslah.agent.customers;

import sa.waslah.agent.common.ApiException;

/** A chat given to a person: waiting for one, with one, or done. */
enum HandoffStatus {
    OPEN, CLAIMED, CLOSED;

    static HandoffStatus of(String s) {
        for (HandoffStatus x : values()) if (x.name().equals(s)) return x;
        throw ApiException.badRequest("bad_status", "حالة غير صحيحة.");
    }
}
