package sa.waslah.agent.common;

/** What people type, made ready to put inside a sentence of ours. */
public final class Words {

    private Words() {
    }

    /** No line breaks or runs of spaces: Meta refuses a template parameter with one. */
    public static String oneLine(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    /** The way Hidaa writes on its pages: no vowel marks, and nothing after the last word. */
    public static String plain(String s) {
        return s == null ? null : s.replaceAll("[\\u064b-\\u0652]", "").replaceAll("\\.\\s*$", "");
    }

    /** Trimmed, or null when nothing was written. */
    public static String orNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
