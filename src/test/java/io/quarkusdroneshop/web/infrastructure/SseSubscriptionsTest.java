package io.quarkusdroneshop.web.infrastructure;

import io.smallrye.mutiny.Multi;
import jakarta.ws.rs.sse.OutboundSseEvent;
import jakarta.ws.rs.sse.SseEventSink;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SseSubscriptionsTest {

    /** Sink that throws like RESTEasy Reactive does once the client has gone away. */
    private static final class ClientSink implements SseEventSink {
        final AtomicInteger sent = new AtomicInteger();
        final AtomicInteger sendsAfterClose = new AtomicInteger();
        volatile boolean closed;

        @Override
        public boolean isClosed() {
            return closed;
        }

        @Override
        public CompletionStage<?> send(OutboundSseEvent event) {
            if (closed) {
                sendsAfterClose.incrementAndGet();
                throw new IllegalStateException("Already closed");
            }
            sent.incrementAndGet();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    private static OutboundSseEvent event() {
        return new OutboundSseEvent() {
            public Class<?> getType() { return String.class; }
            public java.lang.reflect.Type getGenericType() { return String.class; }
            public jakarta.ws.rs.core.MediaType getMediaType() { return null; }
            public String getName() { return "ping"; }
            public String getId() { return null; }
            public String getComment() { return null; }
            public long getReconnectDelay() { return -1; }
            public boolean isReconnectDelaySet() { return false; }
            public Object getData() { return "ping"; }
        };
    }

    @Test
    void stopsEmittingAfterClientDisconnects() throws Exception {
        ClientSink sink = new ClientSink();
        SseSubscriptions.pipe(Multi.createFrom().ticks().every(Duration.ofMillis(20)).map(t -> event()), sink);

        Thread.sleep(150);
        assertTrue(sink.sent.get() > 0, "events should flow while the client is connected");

        sink.closed = true; // browser tab closed
        Thread.sleep(150);
        int afterDisconnect = sink.sendsAfterClose.get();
        Thread.sleep(300);

        assertTrue(afterDisconnect <= 1, "at most one in-flight send may race the disconnect");
        assertEquals(afterDisconnect, sink.sendsAfterClose.get(),
                "the subscription must be cancelled once the sink is closed");
    }
}
