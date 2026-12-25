package io.quarkusdroneshop.web.configurator;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.RestAssured;
import org.junit.jupiter.api.Test;

@QuarkusTest
class AudienceHostRoutingTest {

    private static int status(String host, String method, String path) {
        return RestAssured.given().header("Host", host).contentType("application/json").body("{}")
                .request(method, path).statusCode();
    }

    @Test
    void publicHostSeesOnlyTheAudiencePage() {
        String host = "web-audience-demo.apps.example.com";
        for (String path : new String[] {"/css/audience.css", "/js/audience.js", "/js/audience-common.js"}) {
            org.junit.jupiter.api.Assertions.assertEquals(200, status(host, "GET", path), path);
        }
        for (String path : new String[] {"/", "/audience/board", "/audience/orders", "/audience/qr.svg",
                "/rewards", "/history?name=a", "/dashboard/stream", "/q/health", "/audience/../audience/board",
                "/%61udience/board", "//audience/board"}) {
            org.junit.jupiter.api.Assertions.assertEquals(404, status(host, "GET", path), path);
        }
        org.junit.jupiter.api.Assertions.assertEquals(404, status(host, "POST", "/audience/admin/open"));
        org.junit.jupiter.api.Assertions.assertEquals(404, status(host, "POST", "/order"));
    }

    @Test
    void otherHostsAreNotRestricted() {
        for (String path : new String[] {"/", "/q/health/live", "/css/audience.css"}) {
            org.junit.jupiter.api.Assertions.assertEquals(200, status("web-demo.apps.example.com", "GET", path), path);
        }
    }
}
