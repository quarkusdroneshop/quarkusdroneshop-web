package io.quarkusdroneshop.web.infrastructure;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RewardAvailabilityTest {

    private RewardAvailability with(boolean forced, String url) {
        RewardAvailability a = new RewardAvailability();
        a.forced = forced;
        a.healthUrl = Optional.ofNullable(url);
        a.ttlSeconds = 30;
        a.timeoutSeconds = 2;
        return a;
    }

    @Test
    void forcedFlagAlwaysShows() {
        assertTrue(with(true, null).isEnabled());
    }

    @Test
    void withoutFlagOrUrlItIsHidden() {
        assertFalse(with(false, null).isEnabled());
        assertFalse(with(false, " ").isEnabled());
    }

    @Test
    void usesTheLatestHealthResultWithinTtl() {
        RewardAvailability up = with(false, "http://127.0.0.1:1/q/health/ready");
        up.setStateForTest(true, System.currentTimeMillis());
        assertTrue(up.isEnabled());
        RewardAvailability down = with(false, "http://127.0.0.1:1/q/health/ready");
        down.setStateForTest(false, System.currentTimeMillis());
        assertFalse(down.isEnabled());
    }

    @Test
    void showsOnlyWhileTheServiceAnswers200() throws Exception {
        int[] status = {200};
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/q/health/ready", ex -> {
            ex.sendResponseHeaders(status[0], -1);
            ex.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/q/health/ready";
            RewardAvailability a = with(false, url);
            a.isEnabled();                      // 確認を始める。最初は「動いていない」扱い
            awaitState(a, true);
            status[0] = 503;
            a.setStateForTest(true, 0);         // 期限切れにして、再確認させる
            a.isEnabled();
            awaitState(a, false);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void unreachableMeansHidden() throws Exception {
        RewardAvailability a = with(false, "http://127.0.0.1:1/q/health/ready");
        a.isEnabled();
        awaitState(a, false);
    }

    private void awaitState(RewardAvailability a, boolean expected) throws Exception {
        long end = System.currentTimeMillis() + 5000;
        while (System.currentTimeMillis() < end) {
            if (a.isEnabled() == expected) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("状態が " + expected + " になりませんでした");
    }
}
