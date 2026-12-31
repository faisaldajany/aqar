package sa.waslah.agent.conversation;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Something that wants to know what a customer just wrote, before the agent answers and even when it will not. Implement it
 * as a component and every new text, and every button pressed, reaches it, in the transaction that stores the message.
 */
public interface IncomingText {

    void received(Text text);

    /** @param answerTo WhatsApp's id of the message this one answers, by a button or a reply to it; null when it says none */
    record Text(UUID office, UUID conversation, UUID contact, UUID message, String from, String body, String answerTo) {

        /** «إيقاف» and the usual ways of saying stop. The whole message, so "ما أبي أوقف البحث" does not count. */
        private static final Pattern STOP = Pattern.compile(
                "^(ايقاف|إيقاف|وقف|اوقف|أوقف|توقف|الغاء|إلغاء|الغاء الاشتراك|إلغاء الاشتراك|لا ترسل|لا ترسلوا|stop|unsubscribe)[.!\\s]*$",
                Pattern.CASE_INSENSITIVE);

        public boolean asksToStop() {
            return asksToStop(body);
        }

        public static boolean asksToStop(String body) {
            return body != null && STOP.matcher(body.trim()).matches();
        }
    }
}
