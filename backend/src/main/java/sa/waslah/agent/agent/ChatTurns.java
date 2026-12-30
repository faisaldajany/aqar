package sa.waslah.agent.agent;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Component;

/** One reply at a time per chat; chats do not wait for each other. */
@Component
class ChatTurns {

    /** A lock is dropped when nobody holds or waits for it, so the map stays small. */
    private final ConcurrentHashMap<UUID, Turn> locks = new ConcurrentHashMap<>();

    private static final class Turn {
        final ReentrantLock lock = new ReentrantLock();
        int users;
    }

    void take(UUID conversation, Runnable reply) {
        Turn turn = locks.compute(conversation, (k, t) -> {
            Turn x = t == null ? new Turn() : t;
            x.users++;
            return x;
        });
        turn.lock.lock();
        try {
            reply.run();
        } finally {
            turn.lock.unlock();
            locks.computeIfPresent(conversation, (k, t) -> --t.users == 0 ? null : t);
        }
    }
}
