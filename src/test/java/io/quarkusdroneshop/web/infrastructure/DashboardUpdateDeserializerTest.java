package io.quarkusdroneshop.web.infrastructure;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class DashboardUpdateDeserializerTest {

    @Test
    void testInstantiation() {
        DashboardUpdateDeserializer deserializer = new DashboardUpdateDeserializer();
        assertNotNull(deserializer);
    }

    @org.junit.jupiter.api.Test
    void keepsTheFactoryProgressFields() {
        String json = "{\"orderId\":\"o\",\"itemId\":\"i\",\"status\":\"IN_PROGRESS\",\"stage\":\"IN_PRODUCTION\","
                + "\"lineState\":\"IN_PRODUCTION\",\"process\":\"PROCESS\",\"dueAt\":2,\"promisedDueAt\":1,\"simulated\":true}";
        var update = new DashboardUpdateDeserializer().deserialize("web-updates", json.getBytes());
        org.junit.jupiter.api.Assertions.assertEquals("PROCESS", update.process);
        org.junit.jupiter.api.Assertions.assertEquals(1L, update.promisedDueAt);
    }
}
