package sa.waslah.agent.common;

/** Our types as the database keeps them: by name. */
public final class Stored {

    private Stored() {
    }

    /** Null stays null; a name the type does not have is a mistake in the data and fails here, not later. */
    public static <E extends Enum<E>> E as(Class<E> type, String name) {
        return name == null ? null : Enum.valueOf(type, name);
    }

    public static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }
}
