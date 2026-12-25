package io.quarkusdroneshop.web.configurator;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.smallrye.reactive.messaging.memory.TestOutgoing;
import io.smallrye.reactive.messaging.memory.TestingConnector;
import jakarta.inject.Inject;
import org.eclipse.microprofile.reactive.messaging.spi.Connector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
@TestProfile(ConfiguratorTest.Profile.class)
public class ConfiguratorTest {

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            Map<String, String> config = new HashMap<>();
            config.put("droneshop.configurator.enabled", "true");
            config.putAll(TestingConnector.switchIncomingChannelsToTesting("parts-catalog", "delivery-estimate",
                    "parts-stock", "component-stock",
                    "web-updates", "loyalty-updates", "rewards", "rewards-ledger", "customer-360",
                    "customer-360-history"));
            config.putAll(TestingConnector.switchOutgoingChannelsToTesting("orders-up"));
            config.put("droneshop.audience.admin-token", "test-token");
            return config;
        }
    }

    @Inject
    Catalog catalog;

    @Inject
    @Connector("smallrye-testing")
    TestingConnector connector;

    @BeforeEach
    void fill() {
        catalog.clear();
        part("QDC_A101", "BASE", "A10", "135.50", Map.of("size", "S", "payload", "150"));
        part("QDC_A105_Pro02", "BASE", "A10PRO", "633.25", Map.of("size", "L", "payload", "1200"));
        part("EXPRESS_FEE", "FEE", "BOTH", "50", Map.of());
        part("CAMERA", "CAMERA", "BOTH", "220", Map.of("weight", "380", "optional", "true"),
                "sum(CAMERA,SENSOR).weight<=BASE.payload");
        part("LIDAR", "SENSOR", "A10PRO", "300", Map.of("weight", "450", "optional", "true"),
                "BASE.item=QDC_A105_Pro02");
        long soon = System.currentTimeMillis() + 30_000;
        catalog.put(new Estimate(1, 0, true, soon, false, null, soon + 60_000, System.currentTimeMillis()));
        catalog.put(new Estimate(0, 1, true, soon, true, soon - 10_000, soon + 60_000, System.currentTimeMillis()));
    }

    @Test
    void theShopPageSendsEachProductToTheEstimatePage() {
        given().get("/").then().statusCode(200)
                .body(containsString("href=\"/configure?base=QDC_A101\""))
                .body(containsString("href=\"/configure?base=QDC_A105_Pro04\""))
                .body(not(containsString("data-whatever=\"QDC_A101\"")));
    }

    @Test
    void partsThatDoNotFitTheBaseProductAreDisabledWithAReason() {
        quote("QDC_A101", List.of()).then().statusCode(200)
                .body("disabled.CAMERA", containsString("超えます"))
                .body("disabled.LIDAR", is("Pro 専用です"))
                .body("errors", empty())
                .body("expressAvailable", is(false));
        quote("QDC_A105_Pro02", List.of("CAMERA", "LIDAR")).then()
                .body("disabled", anEmptyMap())
                .body("errors", empty())
                .body("price", is(1153.25f))
                .body("expressAvailable", is(true));
        quote("QDC_A101", List.of("CAMERA")).then().body("errors", not(empty()));
    }

    @Test
    void aConfigurationWithoutFittingShipsAtOnceAndLeadTimePartsWait() {
        quote("QDC_A105_Pro02", List.of()).then()
                .body("extraSeconds", is(0))
                .body("waitSeconds", is(0))
                .body("expressAvailable", is(false))
                .body("normalDueAt", lessThanOrEqualTo(System.currentTimeMillis() + 1_000));
        part("GOGGLES", "GOGGLES", "BOTH", "480", Map.of("optional", "true", "leadSeconds", "90"));
        quote("QDC_A105_Pro02", List.of("GOGGLES")).then()
                .body("waitSeconds", is(90))
                .body("waiting", empty())
                .body("expressAvailable", is(false));
    }

    @Test
    void thePageRenders() {
        given().get("/configure").then().statusCode(200).body(containsString("build.js"));
    }

    @Test
    void theServerRejectsWrongConfigurationsAndStaleCatalogs() {
        order("QDC_A101", List.of("CAMERA"), "NORMAL", catalog.version()).then().statusCode(400);
        order("QDC_A101", List.of(), "NORMAL", catalog.version() - 1).then().statusCode(409);
        order("QDC_A101", List.of(), "EXPRESS", catalog.version()).then().statusCode(409);
    }

    @Test
    void acceptedOrderCarriesTheOptionsAndTheExpressPrice() {
        TestOutgoing<String> sink = connector.sink("orders-up");
        sink.clear();
        order("QDC_A105_Pro02", List.of("LIDAR"), "EXPRESS", catalog.version()).then().statusCode(202)
                .body("total", is(983.25f));
        String sent = sink.sent().get(0).getPayload();
        assertTrue(sent.contains("\"deliveryOption\":\"EXPRESS\""), sent);
        assertTrue(sent.contains("\"item\":\"QDC_A105_Pro02\""), sent);
        assertTrue(sent.contains("\"partIds\":[\"LIDAR\"]"), sent);
    }

    @Test
    void outOfStockPartsCanBeOrderedWithALaterDueDate() {
        catalog.putStock("LIDAR", 0, 90);
        catalog.putStock("QDC_A105_Pro02", 4, null);
        quote("QDC_A105_Pro02", List.of("LIDAR")).then().statusCode(200)
                .body("errors", empty())
                .body("waiting", is(List.of("LIDAR")))
                .body("waitSeconds", is(90))
                .body("stock.QDC_A105_Pro02", is(4))
                .body("expressAvailable", is(false));
        order("QDC_A105_Pro02", List.of("LIDAR"), "NORMAL", catalog.version()).then().statusCode(202);
    }

    @Test
    void theOrderCarriesTheDueDateShownOnTheScreen() {
        TestOutgoing<String> sink = connector.sink("orders-up");
        sink.clear();
        order("QDC_A105_Pro02", List.of("LIDAR"), "NORMAL", catalog.version()).then().statusCode(202);
        org.junit.jupiter.api.Assertions.assertTrue(
                sink.sent().get(0).getPayload().contains("\"promisedDueAt\":"));
    }

    @Test
    void anEstimateThatStoppedArrivingIsShownAsProvisional() {
        quote("QDC_A105_Pro02", List.of()).then().body("estimateState", is("CURRENT"));
        long now = System.currentTimeMillis();
        catalog.put(new Estimate(0, 1, true, now + 30_000, false, null, now + 10_000, now - 50_000));
        quote("QDC_A105_Pro02", List.of()).then().body("estimateState", is("PROVISIONAL"));
        catalog.put(new Estimate(0, 1, true, now + 30_000, false, null, now - 1_000, now - 70_000));
        quote("QDC_A105_Pro02", List.of()).then().body("estimateState", is("UNKNOWN"));
    }

    @Test
    void theAudienceCanOrderOncePerDeviceWhileOpen() {
        TestOutgoing<String> sink = connector.sink("orders-up");
        String body = "{\"menu\":\"easy\"}";
        given().contentType("application/json").header("X-Admin-Token", "wrong").body("{\"open\":true}")
                .post("/audience/admin/open").then().statusCode(401);
        given().contentType("application/json").body(body).post("/audience/order").then().statusCode(409);
        given().contentType("application/json").header("X-Admin-Token", "test-token").body("{\"open\":true}")
                .post("/audience/admin/open").then().statusCode(200);
        sink.clear();
        String cookie = given().contentType("application/json").body(body).post("/audience/order").then()
                .statusCode(202).extract().cookie("audience");
        org.junit.jupiter.api.Assertions.assertTrue(
                sink.sent().get(0).getPayload().contains("\"audience\":true"));
        given().contentType("application/json").cookie("audience", cookie).body(body).post("/audience/order")
                .then().statusCode(409);
        given().cookie("audience", cookie).get("/audience/state").then().body("mine.menu", is("かんたん"));
        given().get("/audience/orders").then().body("orders.size()", is(1));
        given().get("/audience").then().statusCode(200);
        given().get("/audience/board").then().statusCode(200);
        given().get("/audience/qr.svg").then().statusCode(200).body(containsString("<svg"));
        given().contentType("application/json").header("X-Admin-Token", "test-token").body("{\"open\":false}")
                .post("/audience/admin/open").then().statusCode(200);
    }

    private static io.restassured.response.Response quote(String base, List<String> parts) {
        return given().contentType("application/json")
                .body(Map.of("base", base, "partIds", parts, "quantity", 1)).post("/configure/quote");
    }

    private static io.restassured.response.Response order(String base, List<String> parts, String delivery,
                                                         long version) {
        return given().contentType("application/json").body(Map.of("name", "a", "base", base, "partIds", parts,
                "quantity", 1, "deliveryOption", delivery, "catalogVersion", version)).post("/configure/order");
    }

    private void part(String id, String category, String series, String price, Map<String, String> attributes,
                      String... requires) {
        Map<String, String> all = new HashMap<>(attributes);
        all.put("item", id);
        catalog.put(new Part(id, id, category, series, new BigDecimal(price),
                // オプション部品は取り付けに時間がかかる
                "BASE".equals(category) || "FEE".equals(category) ? 0 : 40, all, List.of(requires), true, 1));
    }

    @Test
    void 見積りを取り置くと_見込みが変わっても_発送までの時間は変わらない() {
        Map<String, Object> request = new HashMap<>(Map.of("base", "QDC_A101", "partIds", List.of(), "quantity", 1));
        var first = given().contentType("application/json").body(request).post("/configure/quote")
                .then().statusCode(200).body("holdId", notNullValue()).body("holdSeconds", greaterThan(290))
                .extract().jsonPath();
        String holdId = first.getString("holdId");
        long lead = first.getLong("normalDueAt") - System.currentTimeMillis();

        long later = System.currentTimeMillis() + 600_000;
        catalog.put(new Estimate(1, 0, true, later, false, null, later, System.currentTimeMillis()));
        request.put("holdId", holdId);
        var held = given().contentType("application/json").body(request).post("/configure/quote")
                .then().statusCode(200).body("holdId", equalTo(holdId)).extract().jsonPath();
        assertEquals(lead, held.getLong("normalDueAt") - System.currentTimeMillis(), 5_000);

        // 構成を変えたら、取り置きは引き継がない
        request.put("quantity", 2);
        given().contentType("application/json").body(request).post("/configure/quote")
                .then().statusCode(200).body("holdId", not(equalTo(holdId)));
    }
}
