package sa.waslah.agent.ops;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import sa.waslah.agent.common.ApiException;

/** Background tasks are counted from hand-over to finish, and the hold request stays open while one runs. */
class BackgroundWorkTest {

    @Test
    void countsATaskFromHandOverUntilItFinishesEvenWhenItThrows() {
        int before = BackgroundWork.running();
        Runnable ok = BackgroundWork.track(() -> { });
        Runnable bad = BackgroundWork.track(() -> { throw new IllegalStateException("boom"); });
        assertThat(BackgroundWork.running()).isEqualTo(before + 2);
        ok.run();
        assertThatThrownBy(bad::run).isInstanceOf(IllegalStateException.class);
        assertThat(BackgroundWork.running()).isEqualTo(before);
    }

    @Test
    void theHoldRequestWaitsForRunningWorkAndNeedsTheJobToken() throws Exception {
        BackgroundWork work = new BackgroundWork("", "secret-token");
        assertThat(work.enabled()).as("no address, no self-calls").isFalse();
        assertThatThrownBy(() -> work.holdOpen("wrong")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> work.holdOpen(null)).isInstanceOf(ApiException.class);

        CountDownLatch release = new CountDownLatch(1);
        Runnable task = BackgroundWork.track(() -> {
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        Thread t = new Thread(task);
        t.start();
        long start = System.currentTimeMillis();
        new Thread(() -> {
            try {
                Thread.sleep(1200);
            } catch (InterruptedException ignored) {
            }
            release.countDown();
        }).start();
        assertThat(work.holdOpen("secret-token")).containsEntry("running", 0);
        assertThat(System.currentTimeMillis() - start).as("held while the task ran").isGreaterThanOrEqualTo(1200);
        t.join();
    }
}
