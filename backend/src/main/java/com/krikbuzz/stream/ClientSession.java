package com.krikbuzz.stream;

import org.slf4j.LoggerFactory;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.function.Supplier;

/**
 * One socket. Only its own writer thread ever sends. Live events queue up from the moment the session is registered,
 * so the queue doubles as the buffer while the writer is still replaying history.
 */
public class ClientSession {
    /** seq is 0 for anything that is not a ball. */
    public record Frame(long seq, WebSocketMessage<?> message) {}

    /** Balls after a given seq, ascending, at most one page. */
    public interface Replay {
        List<Frame> after(long seq);
    }

    private static final long UNKNOWN = -1;

    private final WebSocketSession socket;
    private final Replay replay;
    private final BlockingQueue<Frame> queue;
    private final Supplier<List<TextMessage>> greeting;
    private long lastSent;
    private volatile boolean dead;
    private volatile Thread writer;
    volatile long lastHeard = System.currentTimeMillis();

    /** @param since null to receive live events only */
    public ClientSession(WebSocketSession socket, Long since, int queueSize, Replay replay,
                         Supplier<List<TextMessage>> greeting) {
        this.socket = socket;
        this.lastSent = since == null ? UNKNOWN : since;
        this.queue = new ArrayBlockingQueue<>(queueSize);
        this.replay = replay;
        this.greeting = greeting;
    }

    public void start() {
        writer = Thread.ofVirtual().name("ws-" + socket.getId()).start(this::run);
    }

    /** Never blocks. A client too far behind is disconnected so it cannot slow anyone else down. */
    public void offer(Frame frame) {
        if (!dead && !queue.offer(frame)) kill(CloseStatus.SESSION_NOT_RELIABLE.withReason("Too far behind"));
    }

    public boolean isDead() {
        return dead;
    }

    private void run() {
        try {
            if (lastSent != UNKNOWN) replay();
            for (TextMessage hello : greeting.get()) socket.sendMessage(hello);
            while (!dead) {
                Frame f = queue.take();
                if (f.seq() == 0) {
                    socket.sendMessage(f.message());
                    continue;
                }
                // A skipped number means a published ball never arrived: fetch it from the database.
                if (lastSent != UNKNOWN && f.seq() > lastSent + 1) replay();
                if (f.seq() > lastSent) {
                    socket.sendMessage(f.message());
                    lastSent = f.seq();
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            if (!dead) LoggerFactory.getLogger(ClientSession.class).debug("Socket {} failed: {}", socket.getId(), e.toString());
            kill(CloseStatus.SERVER_ERROR);
        }
    }

    private void replay() throws Exception {
        List<Frame> page;
        while (!dead && !(page = replay.after(lastSent)).isEmpty()) {
            for (Frame f : page) {
                socket.sendMessage(f.message());
                lastSent = f.seq();
            }
        }
    }

    public synchronized void kill(CloseStatus status) {
        if (dead) return;
        dead = true;
        queue.clear();
        if (writer != null && writer != Thread.currentThread()) writer.interrupt();
        // Closing can block behind a stuck send, so it never happens on the caller's thread.
        Thread.ofVirtual().start(() -> {
            try {
                socket.close(status);
            } catch (Exception ignored) {
                // Already gone.
            }
        });
    }
}
