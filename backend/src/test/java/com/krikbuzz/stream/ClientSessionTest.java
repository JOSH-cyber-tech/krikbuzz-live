package com.krikbuzz.stream;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ClientSessionTest {
    private static ClientSession.Frame frame(long seq) {
        return new ClientSession.Frame(seq, new TextMessage(String.valueOf(seq)));
    }

    private static WebSocketSession socket(List<String> sent, CountDownLatch gate) throws Exception {
        var s = mock(WebSocketSession.class);
        when(s.getId()).thenReturn("s");
        doAnswer(call -> {
            if (gate != null) gate.await();
            sent.add(((WebSocketMessage<?>) call.getArgument(0)).getPayload().toString());
            return null;
        }).when(s).sendMessage(any());
        return s;
    }

    private static void await(java.util.function.BooleanSupplier done) throws InterruptedException {
        for (int i = 0; i < 300 && !done.getAsBoolean(); i++) Thread.sleep(10);
    }

    @Test
    void aBallLostOnTheWayIsBackfilledAndDuplicatesAreDropped() throws Exception {
        var sent = new CopyOnWriteArrayList<String>();
        var stored = LongStream.rangeClosed(1, 6).boxed().toList();
        var client = new ClientSession(socket(sent, null), 0L, 16,
                after -> stored.stream().filter(n -> n > after && n <= 4).map(ClientSessionTest::frame).toList(),
                () -> null);
        client.offer(frame(3));
        client.offer(frame(4));
        client.offer(frame(6)); // 5 was never published, 3 and 4 are already in the replay
        client.start();
        await(() -> sent.size() >= 5);
        // The fake database stops at 4, so 6 goes out after the backfill attempt finds nothing newer.
        assertThat(sent).containsExactly("1", "2", "3", "4", "6");
    }

    @Test
    void aClientThatFallsBehindIsDroppedWithoutBlockingTheSender() throws Exception {
        var stuck = new CountDownLatch(1);
        var slow = new ClientSession(socket(new ArrayList<>(), stuck), null, 4, after -> List.of(), () -> null);
        var fastSent = new CopyOnWriteArrayList<String>();
        var fast = new ClientSession(socket(fastSent, null), null, 1024, after -> List.of(), () -> null);
        slow.start();
        fast.start();
        long start = System.nanoTime();
        for (int i = 1; i <= 100; i++) {
            slow.offer(frame(i));
            fast.offer(frame(i));
        }
        assertThat((System.nanoTime() - start) / 1_000_000).isLessThan(1000);
        assertThat(slow.isDead()).isTrue();
        await(() -> fastSent.size() == 100);
        assertThat(fastSent).hasSize(100);
        stuck.countDown();
    }
}
