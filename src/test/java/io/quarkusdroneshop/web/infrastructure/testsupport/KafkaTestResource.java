package io.quarkusdroneshop.web.infrastructure.testsupport;

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import io.smallrye.reactive.messaging.memory.TestingConnector;

import java.util.HashMap;
import java.util.Map;

public class KafkaTestResource  implements QuarkusTestResourceLifecycleManager {

    @Override
    public Map<String, String> start() {
        Map<String, String> env = new HashMap<>();
        env.putAll(TestingConnector.switchIncomingChannelsToTesting("web-updates"));
        env.putAll(TestingConnector.switchIncomingChannelsToTesting("loyalty-updates"));
        env.putAll(TestingConnector.switchIncomingChannelsToTesting("rewards"));
        env.putAll(TestingConnector.switchIncomingChannelsToTesting("rewards-ledger"));
        env.putAll(TestingConnector.switchIncomingChannelsToTesting("customer-360"));
        env.putAll(TestingConnector.switchIncomingChannelsToTesting("customer-360-history"));
        env.putAll(TestingConnector.switchOutgoingChannelsToTesting("orders-up"));
        return env;
    }

    @Override
    public void stop() {

        TestingConnector.clear();
    }
}
