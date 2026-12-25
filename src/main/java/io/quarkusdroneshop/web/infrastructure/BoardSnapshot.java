package io.quarkusdroneshop.web.infrastructure;

import io.quarkusdroneshop.domain.OrderStatus;
import io.quarkusdroneshop.web.domain.DashboardUpdate;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.reactive.messaging.Incoming;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 注文状況の直近の状態。画面が接続したときに、まず送る。
 * 配信は接続した後の更新だけなので、これがないと、次の更新が来るまで注文が表に出ない。
 * メモリだけに持つ (再起動で消える)。
 */
@ApplicationScoped
public class BoardSnapshot {

    static final int MAX = 50;
    static final Duration ACTIVE = Duration.ofHours(1);
    /** 終わった注文は、画面でもすぐ消えるので、短くする。 */
    static final Duration DONE = Duration.ofSeconds(30);

    private record Stored(DashboardUpdate update, long at) {
    }

    private final Map<String, Stored> items = new LinkedHashMap<>();

    @Incoming("web-updates")
    void onUpdate(DashboardUpdate update) {
        record(update, System.currentTimeMillis());
    }

    synchronized void record(DashboardUpdate update, long now) {
        if (update == null || update.itemId == null) {
            return;
        }
        Stored old = items.get(update.itemId);
        items.put(update.itemId, new Stored(old == null ? update : merge(old.update(), update), now));
        if (items.size() > MAX) {
            items.remove(items.keySet().iterator().next());
        }
    }

    synchronized List<DashboardUpdate> recent(long now) {
        items.values().removeIf(s -> now - s.at() > (done(s.update().status) ? DONE : ACTIVE).toMillis());
        List<DashboardUpdate> list = new ArrayList<>();
        items.values().forEach(s -> list.add(s.update()));
        return list;
    }

    private static boolean done(OrderStatus status) {
        return status == OrderStatus.FULFILLED || status == OrderStatus.CANCELLED;
    }

    /** 段階のない通知が後から届いても、分かっている段階や納期を消さない (画面の mergeState と同じ)。 */
    private static DashboardUpdate merge(DashboardUpdate a, DashboardUpdate b) {
        return new DashboardUpdate(or(b.orderId, a.orderId), b.itemId, or(b.name, a.name), or(b.item, a.item),
                or(b.status, a.status), or(b.madeBy, a.madeBy), or(b.stage, a.stage), or(b.lineState, a.lineState),
                or(b.process, a.process), or(b.dueAt, a.dueAt), or(b.promisedDueAt, a.promisedDueAt),
                or(b.simulated, a.simulated));
    }

    private static <T> T or(T value, T fallback) {
        return value != null ? value : fallback;
    }
}
