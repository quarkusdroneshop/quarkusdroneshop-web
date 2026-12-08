package io.quarkusdroneshop.web.infrastructure;

import io.smallrye.mutiny.Multi;
import io.smallrye.mutiny.subscription.Cancellable;
import org.jboss.logging.Logger;

import jakarta.ws.rs.sse.OutboundSseEvent;
import jakarta.ws.rs.sse.SseEventSink;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Pipes a stream of SSE events into a {@link SseEventSink} on the Vert.x context the request
 * arrived on, and stops the subscription as soon as the client goes away.
 *
 * <p>Without this, the heartbeat timer and the broadcast channel keep emitting after the browser
 * disconnects, and every {@code sink.send} fails with {@code IllegalStateException: Already closed}
 * (logged as an uncaught Vert.x exception) while the dead subscription is never released.
 */
final class SseSubscriptions {

    private static final Logger LOG = Logger.getLogger(SseSubscriptions.class);

    private SseSubscriptions() {
    }

    static void pipe(Multi<OutboundSseEvent> events, SseEventSink sink) {
        io.vertx.core.Context vertxContext = io.vertx.core.Vertx.currentContext();
        AtomicReference<Cancellable> subscription = new AtomicReference<>();

        subscription.set(events.subscribe().with(
                evt -> runOnContext(vertxContext, () -> send(sink, evt, subscription)),
                err -> {
                    LOG.warn("SSE stream terminated by upstream error", err);
                    runOnContext(vertxContext, () -> closeQuietly(sink));
                },
                () -> runOnContext(vertxContext, () -> closeQuietly(sink))));

        // The subscription can already be dead if the first emission raced the assignment above.
        if (sink.isClosed()) {
            cancel(subscription);
        }
    }

    private static void send(SseEventSink sink, OutboundSseEvent evt, AtomicReference<Cancellable> subscription) {
        if (sink.isClosed()) {
            cancel(subscription);
            return;
        }
        try {
            sink.send(evt).exceptionally(failure -> {
                // client went away between the check and the write
                cancel(subscription);
                return null;
            });
        } catch (IllegalStateException closed) {
            cancel(subscription);
        }
    }

    private static void cancel(AtomicReference<Cancellable> subscription) {
        Cancellable c = subscription.get();
        if (c != null) {
            c.cancel();
        }
    }

    /** Jakarta REST 4: SseEventSink.close() declares IOException. */
    private static void closeQuietly(SseEventSink sink) {
        try {
            if (!sink.isClosed()) {
                sink.close();
            }
        } catch (java.io.IOException | IllegalStateException e) {
            // already closed / client gone: nothing to do
        }
    }

    private static void runOnContext(io.vertx.core.Context context, Runnable action) {
        if (context != null) {
            context.runOnContext(v -> action.run());
        } else {
            action.run();
        }
    }
}
