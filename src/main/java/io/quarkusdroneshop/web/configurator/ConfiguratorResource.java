package io.quarkusdroneshop.web.configurator;

import io.quarkus.qute.Template;
import io.quarkus.runtime.annotations.RegisterForReflection;
import io.quarkusdroneshop.web.infrastructure.RewardAvailability;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.eclipse.microprofile.reactive.messaging.Channel;
import org.eclipse.microprofile.reactive.messaging.Emitter;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** パーツを選んで組み立てる画面と注文。 */
@Path("/configure")
public class ConfiguratorResource {

    @ConfigProperty(name = "droneshop.configurator.enabled")
    boolean enabled;

    @ConfigProperty(name = "storeId")
    String storeId;

    @ConfigProperty(name = "streamUrl")
    String streamUrl;

    @ConfigProperty(name = "loyaltyStreamUrl")
    String loyaltyStreamUrl;

    @ConfigProperty(name = "rewardUrl")
    String rewardUrl;

    @ConfigProperty(name = "droneshop.order.send-timeout-seconds", defaultValue = "10")
    long sendTimeoutSeconds;

    /** 回答納期に持たせる余裕。処理にかかる数秒で、遅延の承認が出ないようにする。 */
    @ConfigProperty(name = "droneshop.configurator.promise-margin-seconds", defaultValue = "30")
    long promiseMarginSeconds;

    @Inject
    Catalog catalog;

    @Inject
    Configurator configurator;

    @Inject
    QuoteHolds holds;

    @Inject
    RewardAvailability rewardAvailability;

    @Inject
    ObjectMapper mapper;

    @Inject
    Template buildTemplate;

    @Inject
    @Channel("orders-up")
    Emitter<String> orders;

    @RegisterForReflection
    public record Order(String name, String base, List<String> partIds, int quantity, String deliveryOption,
                        long catalogVersion, String holdId) {
    }

    /** holdId は、前の見積りで受け取った取り置き。 */
    @RegisterForReflection
    public record QuoteRequest(String base, List<String> partIds, int quantity, String holdId) {
    }

    @GET
    @Produces(MediaType.TEXT_HTML)
    public String page() {
        check();
        return buildTemplate.data("storeId", storeId)
                .data("streamUrl", streamUrl)
                .data("loyaltyStreamUrl", loyaltyStreamUrl)
                .data("rewardUrl", rewardUrl)
                .data("rewardsEnabled", rewardAvailability.isEnabled()).render();
    }

    @GET
    @Path("/catalog")
    @Produces(MediaType.APPLICATION_JSON)
    public Map<String, Object> catalog() {
        check();
        return Map.of("catalogVersion", catalog.version(), "parts", catalog.parts());
    }

    @POST
    @Path("/quote")
    @Produces(MediaType.APPLICATION_JSON)
    public Map<String, Object> quote(QuoteRequest request) {
        check();
        Instant now = Instant.now();
        Configurator.Selection selection = new Configurator.Selection(request.base(), request.partIds(),
                request.quantity());
        Configurator.Quote quote = configurator.quote(selection, now);
        QuoteHolds.Hold hold = holds.find(request.holdId(), selection, now);
        if (hold == null) {
            hold = holds.hold(selection, quote, now);
        } else {
            quote = quote.held(hold, now);
        }
        Map<String, Object> body = mapper.convertValue(quote, new TypeReference<>() {
        });
        if (hold != null) {
            body.put("holdId", hold.id());
            body.put("holdSeconds", hold.remainingSeconds(now));
        }
        return body;
    }

    @POST
    @Path("/order")
    @Produces(MediaType.APPLICATION_JSON)
    public Response order(Order order) {
        check();
        String name = order.name() == null ? "" : order.name().trim();
        if (name.isEmpty() || name.length() > 60) {
            return error(400, "お名前を 60 文字以内で入力してください。");
        }
        Instant now = Instant.now();
        Configurator.Selection selection = new Configurator.Selection(order.base(), order.partIds(), order.quantity());
        Configurator.Quote quote = configurator.quote(selection, now);
        QuoteHolds.Hold hold = holds.find(order.holdId(), selection, now);
        if (hold != null) {
            quote = quote.held(hold, now);
        }
        if (order.catalogVersion() != quote.catalogVersion()) {
            return error(409, "部品カタログが更新されました。構成を選び直してください。");
        }
        if (!quote.errors().isEmpty()) {
            return error(400, String.join("、", quote.errors()));
        }
        boolean express = "EXPRESS".equals(order.deliveryOption());
        if (express && !quote.expressAvailable()) {
            return error(409, "特急は今は選べません。通常の発送を選んでください。");
        }
        BigDecimal price = express ? quote.price().add(quote.expressFee()) : quote.price();
        String orderId = UUID.randomUUID().toString();
        if (!send(orderId, name, order.base(), order.partIds(), order.quantity(), express, price, quote, false)) {
            return error(503, "注文を送信できませんでした。時間をおいてもう一度お試しください。");
        }
        return Response.accepted(Map.of("orderId", orderId,
                "total", price.multiply(BigDecimal.valueOf(order.quantity())))).build();
    }

    /** 注文を orders-in に送る。送れなければ false。audience は観客の QR コード注文。 */
    boolean send(String orderId, String name, String base, List<String> partIds, int quantity, boolean express,
                 BigDecimal price, Configurator.Quote quote, boolean audience) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int i = 0; i < quantity; i++) {
            Map<String, Object> line = new LinkedHashMap<>();
            line.put("itemId", UUID.randomUUID().toString());
            line.put("item", base);
            line.put("name", name);
            line.put("price", price);
            line.put("partIds", partIds);
            line.put("extraSeconds", quote.extraSeconds());
            lines.add(line);
        }
        boolean pro = "A10PRO".equals(quote.series());
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("id", orderId);
        message.put("orderSource", "WEB");
        message.put("location", storeId);
        message.put("deliveryOption", express ? "EXPRESS" : "NORMAL");
        message.put("catalogVersion", quote.catalogVersion());
        if (audience) {
            message.put("audience", true);
        }
        // 画面で答えた納期。見込みがないとき (確認中) は、納期を約束しない
        Long answered = express ? quote.expressDueAt() : quote.normalDueAt();
        if (answered != null) {
            message.put("promisedDueAt", answered + promiseMarginSeconds * 1000);
        }
        message.put("qdca10LineItems", pro ? List.of() : lines);
        message.put("qdca10proLineItems", pro ? lines : List.of());
        try {
            orders.send(mapper.writeValueAsString(message)).toCompletableFuture()
                    .get(sendTimeoutSeconds, TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (ExecutionException | TimeoutException e) {
            return false;
        }
    }

    private void check() {
        if (!enabled) {
            throw new NotFoundException();
        }
    }

    private static Response error(int status, String message) {
        return Response.status(status).type(MediaType.APPLICATION_JSON).entity(Map.of("message", message)).build();
    }
}
