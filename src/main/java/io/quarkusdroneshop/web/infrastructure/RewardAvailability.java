package io.quarkusdroneshop.web.infrastructure;

import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * リワード機能 (メニュー・ポイント・/rewards) を、出すかどうかを決める。
 *
 * <ul>
 *   <li>{@code droneshop.rewards.enabled=true}: 常に出す (従来の固定の設定)。</li>
 *   <li>{@code droneshop.rewards.health-url} がある: reward サービスが動いている間だけ出す。
 *       その URL (例: {@code /q/health/ready}) が 200 を返せば「動いている」。応答が無い・200 以外なら出さない。</li>
 *   <li>どちらも無い: 出さない。</li>
 * </ul>
 *
 * 画面の表示のたびに他のクラスタを待たないよう、確認はバックグラウンドで行い、直近の結果 (既定 30 秒) を使う。
 * 最初の確認が終わるまでは「動いていない」として扱う。
 */
@ApplicationScoped
public class RewardAvailability {

    @ConfigProperty(name = "droneshop.rewards.enabled", defaultValue = "false")
    boolean forced;

    @ConfigProperty(name = "droneshop.rewards.health-url")
    Optional<String> healthUrl;

    @ConfigProperty(name = "droneshop.rewards.health-ttl-seconds", defaultValue = "30")
    long ttlSeconds;

    @ConfigProperty(name = "droneshop.rewards.health-timeout-seconds", defaultValue = "2")
    long timeoutSeconds;

    private final AtomicBoolean refreshing = new AtomicBoolean(false);
    private volatile boolean up = false;
    private volatile long checkedAtMillis = 0;
    private HttpClient client;

    /** 起動の直後に 1 回確認して、最初の画面から正しく出せるようにする。 */
    void onStart(@Observes StartupEvent event) {
        if (!forced && healthUrl.isPresent() && !healthUrl.get().isBlank()) {
            refreshAsync();
        }
    }

    public boolean isEnabled() {
        if (forced) {
            return true;
        }
        if (healthUrl.isEmpty() || healthUrl.get().isBlank()) {
            return false;
        }
        if (System.currentTimeMillis() - checkedAtMillis > ttlSeconds * 1000) {
            refreshAsync();
        }
        return up;
    }

    private synchronized HttpClient client() {
        if (client == null) {
            client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(timeoutSeconds)).build();
        }
        return client;
    }

    private void refreshAsync() {
        if (!refreshing.compareAndSet(false, true)) {
            return;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(healthUrl.get().trim()))
                    .timeout(Duration.ofSeconds(timeoutSeconds)).GET().build();
            client().sendAsync(request, HttpResponse.BodyHandlers.discarding())
                    .whenComplete((response, error) -> finish(error == null && response.statusCode() == 200));
        } catch (RuntimeException e) {
            finish(false);
        }
    }

    private void finish(boolean ok) {
        up = ok;
        checkedAtMillis = System.currentTimeMillis();
        refreshing.set(false);
    }

    /** テスト用: 確認の結果を直接入れる。 */
    void setStateForTest(boolean up, long checkedAtMillis) {
        this.up = up;
        this.checkedAtMillis = checkedAtMillis;
    }
}
