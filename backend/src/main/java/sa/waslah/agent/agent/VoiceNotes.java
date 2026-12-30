package sa.waslah.agent.agent;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.llm.Llm;
import sa.waslah.agent.whatsapp.WaAccounts;
import sa.waslah.agent.whatsapp.WhatsAppClient;

/** Listens to what customers record. */
@Component
class VoiceNotes {

    private static final Logger log = LoggerFactory.getLogger(VoiceNotes.class);
    /** At most this many voice notes are written out for one reply (a customer often sends several in a row). */
    static final int MAX_VOICE_NOTES = 5;

    private final JdbcClient jdbc;
    private final WaAccounts accounts;
    private final WhatsAppClient whatsapp;
    private final AgentBrain brain;

    VoiceNotes(JdbcClient jdbc, WaAccounts accounts, WhatsAppClient whatsapp, AgentBrain brain) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.whatsapp = whatsapp;
        this.brain = brain;
    }

    /**
     * Writes out the voice notes this reply answers: the ones since the office's last message. The text is kept as the
     * message's body, so the inbox shows it and later turns read it. One that cannot be fetched or understood stays without.
     */
    Llm.Usage writeOut(Incoming in) {
        List<ChatHistory.Msg> history = in.history();
        Llm.Usage usage = Llm.Usage.NONE;
        int done = 0;
        for (int i = history.size() - 1; i >= 0 && done < MAX_VOICE_NOTES && history.get(i).fromCustomer(); i--) {
            ChatHistory.Msg m = history.get(i);
            if (!m.unheard()) continue;
            done++;
            try {
                String media = jdbc.sql("select media_id from messages where id = ? and media_id is not null").param(m.id())
                        .query(String.class).optional().orElse(null);
                WaAccounts.Account account = in.chat.waAccountId() == null ? null : accounts.byId(in.chat.waAccountId()).orElse(null);
                if (media == null || account == null) continue;
                WhatsAppClient.Media audio = whatsapp.downloadMedia(accounts.credentials(account), media);
                Llm.Transcript t = brain.transcribe(audio.bytes(), audio.contentType());
                usage = usage.plus(t.usage());
                if (t.text().isBlank()) continue;
                String text = t.text().length() > 4000 ? t.text().substring(0, 4000) : t.text();
                jdbc.sql("update messages set body = ? where id = ?").params(text, m.id()).update();
                in.heard(m, text);
            } catch (RuntimeException ex) {
                log.warn("Voice note in conversation {} not written out: {}", in.conversation(), ex.getMessage());
            }
        }
        return usage;
    }
}
