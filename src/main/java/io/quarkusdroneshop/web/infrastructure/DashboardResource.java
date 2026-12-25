package io.quarkusdroneshop.web.infrastructure;

import io.quarkusdroneshop.web.domain.Customer360;
import io.quarkusdroneshop.web.domain.DashboardUpdate;
import io.quarkusdroneshop.web.domain.RewardEvent;
import io.quarkus.runtime.annotations.RegisterForReflection;
import io.smallrye.mutiny.Multi;
import io.smallrye.reactive.messaging.annotations.Broadcast;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.jboss.logging.Logger;
import org.reactivestreams.FlowAdapters;
import org.reactivestreams.Publisher;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.sse.OutboundSseEvent;
import jakarta.ws.rs.sse.Sse;
import jakarta.ws.rs.sse.SseEventSink;

import java.time.Duration;

@RegisterForReflection
@Path("/dashboard")
public class DashboardResource {

    private static final Duration HEARTBEAT_INTERVAL = Duration.ofSeconds(15);

    Logger logger = Logger.getLogger(DashboardResource.class);

    @Inject
    Pseudonym pseudonym;

    @Inject
    @Channel("web-updates")
    @Broadcast
    Publisher<DashboardUpdate> updater;

    @Inject
    @Channel("rewards")
    @Broadcast
    Publisher<RewardEvent> rewards;

    @Inject
    @Channel("customer-360")
    @Broadcast
    Publisher<Customer360> customer360;

    @Inject
    BoardSnapshot board;

    @GET
    @Path("/stream")
    @Produces(MediaType.SERVER_SENT_EVENTS) // denotes that server side events (SSE) will be produced
    public void dashboardStream(@Context SseEventSink sink, @Context Sse sse) {
        // 接続したときは、直近の状態を先に送る (その後の更新は、そのまま続ける)
        Multi<DashboardUpdate> recent = Multi.createFrom()
                .deferred(() -> Multi.createFrom().iterable(board.recent(System.currentTimeMillis())));
        send(Multi.createBy().merging().streams(recent, multi(updater)), sink, sse);
    }

    @GET
    @Path("/rewards/stream")
    @Produces(MediaType.SERVER_SENT_EVENTS)
    public void streamRewards(@QueryParam("name") String name,
                              @Context SseEventSink sink, @Context Sse sse) {
        if (name == null || name.isBlank()) {
            stream(rewards, sink, sse);
            return;
        }
        // 会員の画面: その会員の通知だけを、入力された値に戻して送る (イベントは仮名で届く)
        String member = pseudonym.ofMember(name);
        send(multi(rewards)
                .select().where(event -> member.equalsIgnoreCase(event.customerName))
                .onItem().transform(event -> new RewardEvent(name, event.orderId, event.rewardAmount)), sink, sse);
    }

    @GET
    @Path("/customer360/stream")
    @Produces(MediaType.SERVER_SENT_EVENTS)
    public void streamCustomer360(@Context SseEventSink sink, @Context Sse sse) {
        stream(customer360, sink, sse);
    }

    private static <T> Multi<T> multi(Publisher<T> source) {
        return Multi.createFrom().publisher(FlowAdapters.toFlowPublisher(source));
    }

    private <T> void stream(Publisher<T> source, SseEventSink sink, Sse sse) {
        send(multi(source), sink, sse);
    }

    private <T> void send(Multi<T> source, SseEventSink sink, Sse sse) {
        Multi<OutboundSseEvent> data = source
                .onItem().transform(item -> sse.newEventBuilder()
                        .mediaType(MediaType.APPLICATION_JSON_TYPE)
                        .data(item)
                        .build());

        Multi<OutboundSseEvent> heartbeat = Multi.createFrom().ticks().every(HEARTBEAT_INTERVAL)
                .onItem().transform(tick -> sse.newEventBuilder().name("ping").data(String.class, "ping").build());

        // The data and heartbeat streams emit from different threads; SseSubscriptions routes every
        // send back onto the request's Vert.x context and cancels the subscription on disconnect.
        SseSubscriptions.pipe(Multi.createBy().merging().streams(data, heartbeat), sink);
    }
}
