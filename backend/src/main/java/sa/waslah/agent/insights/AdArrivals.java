package sa.waslah.agent.insights;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import sa.waslah.agent.conversation.IncomingText;
import sa.waslah.agent.listing.AdTag;

/** Credits a customer to the ad named in their message. The first one keeps them. */
@Component
class AdArrivals implements IncomingText {

    private final JdbcClient jdbc;

    AdArrivals(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void received(Text t) {
        AdTag.in(t.body()).ifPresent(code -> jdbc.sql("""
                        update conversations set source_id = s.id from ad_sources s
                        where s.code = ? and conversations.id = ? and conversations.source_id is null""")
                .params(code, t.conversation()).update());
    }
}
