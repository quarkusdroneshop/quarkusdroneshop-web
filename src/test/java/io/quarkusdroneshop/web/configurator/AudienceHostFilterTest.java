package io.quarkusdroneshop.web.configurator;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Optional;

class AudienceHostFilterTest {

    @Test
    void recognisesThePublicHost() {
        AudienceHostFilter filter = new AudienceHostFilter();
        filter.publicHost = Optional.of("order.example.com");
        filter.publicHostPrefix = "web-audience";

        Assertions.assertTrue(filter.isPublicHost("Order.Example.com:443"));
        Assertions.assertTrue(filter.isPublicHost("web-audience-demo.apps.example.com"));
        Assertions.assertFalse(filter.isPublicHost("web-demo.apps.example.com"));
        Assertions.assertFalse(filter.isPublicHost(null));
    }
}
