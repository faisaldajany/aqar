package sa.waslah.agent.common;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import sa.waslah.agent.text.Words;

/**
 * An amount as people write it: «1,250,000», «مليون ومية», «مليون و250 ألف», «مليون ونص», «850 ألف». A message with anything
 * it does not understand gives nothing: a wrong price is worse than asking again.
 */
public final class Amounts {

    private static final Pattern PART = Pattern.compile("((?<!\\d)[1-9]\\d{0,2}(?:,\\d{3})+|(?<!\\d)[1-9]\\d*(?:\\.\\d+)?)\\s*(مليون|ملايين|الف|الاف)?|مليونين|مليون|الفين|(ميتين|مييتين|(?:ثلاث|اربع|خمس|ست|سبع|ثمان|تسع)(?:مي[هة]|(?:مائ|مئ)[هة])|مي[هة]|(?:مائ|مئ)[هة])\\s*(الف)?|نص|نصف|ربع");
    private static final Pattern FILLER = Pattern.compile("[\\s.،!]|ريال|ر\\.س|سعودي|يناسبني|ابي|ابغي|ابغى|حدي|السعر|سعري|اقبل|بس|(?<![\\p{L}])(?:و|ب|على|هو)(?![\\p{L}])");

    private Amounts() {
    }

    public static Optional<BigDecimal> read(String text) {
        if (text == null || text.isBlank() || text.length() > 80) return Optional.empty();
        String t = Digits.latin(Words.plain(text)).replaceAll("[أإآ]", "ا").replace("٬", ",").replace('٫', '.');
        // «ومية» and «و250»: the «و» joins, it is not part of the word.
        t = t.replaceAll("(?<![\\p{L}])و(?=(?:\\d|مي|مائ|مئ|نص|ربع|ثلاث|اربع|خمس|ست|سبع|ثمان|تسع|الف|مليون))", " ");
        BigDecimal total = BigDecimal.ZERO;
        boolean million = false, found = false;
        Matcher m = PART.matcher(t);
        StringBuilder rest = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(rest, " ");
            String word = m.group();
            BigDecimal n;
            if (m.group(1) != null) {
                n = new BigDecimal(m.group(1).replace(",", ""));
                String unit = m.group(2);
                if (unit == null) n = million && n.compareTo(BigDecimal.valueOf(1000)) < 0 ? n.multiply(THOUSAND) : n; // «مليون و250»
                else if (unit.startsWith("مل")) {
                    n = n.multiply(MILLION);
                    million = true;
                } else n = n.multiply(THOUSAND);
            } else if (m.group(3) != null) {
                if (!million && m.group(4) == null) return Optional.empty(); // «مية» alone: of what?
                n = BigDecimal.valueOf(hundreds(m.group(3))).multiply(THOUSAND);
            } else if (word.startsWith("نص") || word.equals("ربع")) {
                if (!million) return Optional.empty();
                n = BigDecimal.valueOf(word.equals("ربع") ? 250_000 : 500_000);
            } else if (word.equals("الفين")) {
                n = BigDecimal.valueOf(2_000);
            } else {
                n = word.equals("مليونين") ? MILLION.add(MILLION) : MILLION;
                million = true;
            }
            total = total.add(n);
            found = true;
        }
        m.appendTail(rest);
        if (!found || !FILLER.matcher(rest).replaceAll("").isEmpty()) return Optional.empty();
        return total.stripTrailingZeros().scale() <= 0 && total.signum() > 0 ? Optional.of(total.setScale(0)) : Optional.empty();
    }

    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1_000), MILLION = BigDecimal.valueOf(1_000_000);

    private static int hundreds(String w) {
        String[] from = {"ثلاث", "اربع", "خمس", "ست", "سبع", "ثمان", "تسع"};
        for (int i = 0; i < from.length; i++) if (w.startsWith(from[i])) return (i + 3) * 100;
        return w.endsWith("تين") ? 200 : 100;
    }
}
