package sa.waslah.agent.customers;

import sa.waslah.agent.common.ApiException;

/** How far a customer has come, in order. */
public enum Stage {
    NEW("جديد"), CONTACTED("تواصلنا"), VIEWING("عاين"), WON("تمت الصفقة"), LOST("لم تتم");

    public final String arabic;

    Stage(String arabic) {
        this.arabic = arabic;
    }

    /** What the office set, or further along if what happened says so; a closed deal (won or lost) stays as set. */
    Stage atLeast(boolean contacted, boolean viewed) {
        if (this == WON || this == LOST) return this;
        Stage seen = viewed ? VIEWING : contacted ? CONTACTED : NEW;
        return seen.compareTo(this) > 0 ? seen : this;
    }

    static Stage chosen(String s) {
        for (Stage x : values()) if (x.name().equals(s)) return x;
        throw ApiException.badRequest("bad_stage", "اختر مرحلة العميل.");
    }
}
