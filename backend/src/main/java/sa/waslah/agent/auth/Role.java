package sa.waslah.agent.auth;

/** What someone may do in their office. */
public enum Role {
    OWNER, MANAGER,
    /** Sees only their own customers and listings ({@link MarketerAccess}), on plans with marketer logins. */
    MARKETER
}
