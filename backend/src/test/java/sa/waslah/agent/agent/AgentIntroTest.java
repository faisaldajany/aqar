package sa.waslah.agent.agent;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The first reply always says it is the office's automated assistant, even when the model skipped it. */
class AgentIntroTest {

    @Test
    void addsTheIntroductionWhenTheFirstReplySkipsIt() {
        String out = AgentPrompt.withIntro("1. شقة للإيجار في حي الوادي، 151م، 95,000 ريال سنوياً", true, "غين", "1100012345");
        assertThat(out).startsWith("هلا بك، معك المساعد الآلي لمكتب «غين» (رخصة فال: 1100012345).\n");
        assertThat(out).endsWith("95,000 ريال سنوياً");
    }

    @Test
    void leavesAReplyThatAlreadyIntroducesItself() {
        String reply = "هلا بك، أنا المساعد الآلي لمكتب «غين». كيف أخدمك؟";
        assertThat(AgentPrompt.withIntro(reply, true, "غين", "1100012345")).isEqualTo(reply);
    }

    @Test
    void laterRepliesAreNotTouched() {
        assertThat(AgentPrompt.withIntro("أبشر", false, "غين", null)).isEqualTo("أبشر");
    }

    @Test
    void anEnglishReplyGetsAnEnglishIntroduction() {
        assertThat(AgentPrompt.withIntro("We have one apartment for rent in Al Wadi.", true, "Ghain", null))
                .startsWith("Hello, I'm the automated assistant of «Ghain» real estate office.\n");
    }
}
