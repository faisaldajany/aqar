package sa.waslah.agent.ops;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import sa.waslah.agent.common.ApiException;

/**
 * Keeps the CPU while work runs after a response has gone out (agent replies after a webhook is acknowledged,
 * emails sent off the request thread).
 *
 * Cloud Run billed per request gives an instance its CPU only while it is handling a request. With
 * WORK_HOLD_URL set to the API's own public address, the first background task makes the API call its own
 * /internal/jobs/hold, and that request stays open until the work is finished. So the instance is billed for
 * the seconds it works and nothing while idle, instead of for every second it is up.
 *
 * Without WORK_HOLD_URL (a single server, local development, or CPU always allocated) this only counts tasks.
 */
@RestController
public class BackgroundWork {

    private static final Logger log = LoggerFactory.getLogger(BackgroundWork.class);
    /** A hold answers within this long even when work continues (then another is opened): under proxy timeouts. */
    static final long HOLD_MS = 25_000;
    /** How long the thread starting a task waits for the hold request to arrive, so CPU is not lost in between. */
    static final long ARRIVAL_MS = 1_500;

    private static final AtomicInteger RUNNING = new AtomicInteger();
    private static final AtomicBoolean HOLDING = new AtomicBoolean();
    private static volatile CountDownLatch arrived = new CountDownLatch(0);
    private static volatile BackgroundWork instance;

    private final String url;
    private final String token;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public BackgroundWork(@Value("${waslah.jobs.hold-url:}") String url, @Value("${waslah.jobs.token:}") String token) {
        this.url = url == null ? "" : url.trim().replaceAll("/+$", "");
        this.token = token == null ? "" : token;
        instance = this;
        if (enabled()) log.info("Background work holds a request open at {}/internal/jobs/hold", this.url);
    }

    boolean enabled() {
        return !url.isEmpty() && !token.isEmpty();
    }

    /** Wraps a task handed to another thread. Call it on the thread that hands the task over. */
    public static Runnable track(Runnable task) {
        RUNNING.incrementAndGet();
        BackgroundWork w = instance;
        if (w != null && w.enabled()) w.hold();
        return () -> {
            try {
                task.run();
            } finally {
                RUNNING.decrementAndGet();
            }
        };
    }

    static int running() {
        return RUNNING.get();
    }

    /** Opens a hold request unless one is open, and waits briefly for it to arrive. */
    private void hold() {
        CountDownLatch latch = arrived;
        if (HOLDING.compareAndSet(false, true)) {
            latch = arrived = new CountDownLatch(1);
            HttpRequest req = HttpRequest.newBuilder(URI.create(url + "/internal/jobs/hold"))
                    .timeout(Duration.ofMillis(HOLD_MS + 10_000)).header("X-Job-Token", token)
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
            http.sendAsync(req, HttpResponse.BodyHandlers.discarding()).whenComplete((res, err) -> {
                HOLDING.set(false);
                arrived.countDown();
                if (err != null) log.warn("Hold request failed: {}", err.toString());
                else if (res.statusCode() != 200) log.warn("Hold request answered {}", res.statusCode());
                // Work still going after a full hold: open the next one. Not after a failure, to avoid a loop.
                else if (RUNNING.get() > 0) hold();
            });
        }
        try {
            latch.await(ARRIVAL_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** The request that keeps the CPU: answers when no background task is running, or after 25 seconds. */
    @PostMapping("/internal/jobs/hold")
    Map<String, Object> holdOpen(@RequestHeader(value = "X-Job-Token", required = false) String given) throws InterruptedException {
        if (token.isBlank() || given == null
                || !MessageDigest.isEqual(token.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8))) {
            throw new ApiException(HttpStatus.NOT_FOUND, "not_found", "Not found");
        }
        arrived.countDown();
        long end = System.currentTimeMillis() + HOLD_MS;
        int quiet = 0;
        // Two quiet checks in a row: a task often hands over to the next one (reply, then an email).
        while (System.currentTimeMillis() < end && quiet < 2) {
            Thread.sleep(250);
            quiet = RUNNING.get() == 0 ? quiet + 1 : 0;
        }
        return Map.of("running", RUNNING.get());
    }
}
