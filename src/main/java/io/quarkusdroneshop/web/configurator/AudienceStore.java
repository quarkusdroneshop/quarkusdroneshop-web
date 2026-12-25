package io.quarkusdroneshop.web.configurator;

import io.quarkusdroneshop.web.domain.DashboardUpdate;
import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.reactive.messaging.Incoming;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 観客の注文の受付状態と進み具合。メモリに持つので、web のレプリカは 1 が前提。
 * 受付を開始し直すと、前の回の記録は消える。
 */
@ApplicationScoped
public class AudienceStore {

    public static final class Entry {
        public final String orderId;
        public final String nickname;
        public final String menu;
        public volatile DashboardUpdate last;

        Entry(String orderId, String nickname, String menu) {
            this.orderId = orderId;
            this.nickname = nickname;
            this.menu = menu;
        }
    }

    private static final List<String> ADJECTIVES = List.of("青い", "赤い", "速い", "静かな", "元気な", "丸い", "光る", "陽気な");
    private static final List<String> ANIMALS = List.of("ハヤブサ", "ツバメ", "ペンギン", "キツネ", "イルカ", "フクロウ", "リス", "クジラ");

    private final Map<String, Entry> byDevice = new ConcurrentHashMap<>();
    private final Map<String, Entry> byOrder = new ConcurrentHashMap<>();
    private volatile boolean open;
    private int count;

    public boolean isOpen() {
        return open;
    }

    public synchronized void setOpen(boolean value) {
        if (value && !open) {
            byDevice.clear();
            byOrder.clear();
            count = 0;
        }
        open = value;
    }

    /** この端末の 1 件目なら記録して返す。2 件目は null。 */
    public synchronized Entry reserve(String device, String orderId, String menu) {
        if (byDevice.containsKey(device)) {
            return null;
        }
        int n = count++;
        String nickname = ADJECTIVES.get(n % ADJECTIVES.size())
                + ANIMALS.get((n / ADJECTIVES.size() + n) % ANIMALS.size()) + " " + (n + 1);
        Entry entry = new Entry(orderId, nickname, menu);
        byDevice.put(device, entry);
        byOrder.put(orderId, entry);
        return entry;
    }

    /** 送信に失敗したときは、記録を取り消してやり直せるようにする。 */
    public synchronized void cancel(String device) {
        Entry entry = byDevice.remove(device);
        if (entry != null) {
            byOrder.remove(entry.orderId);
        }
    }

    public Entry byDevice(String device) {
        return byDevice.get(device);
    }

    public Entry byOrder(String orderId) {
        return byOrder.get(orderId);
    }

    public List<Entry> entries() {
        return new ArrayList<>(byOrder.values());
    }

    @Incoming("web-updates")
    void onUpdate(DashboardUpdate update) {
        if (update == null || update.orderId == null) {
            return;
        }
        Entry entry = byOrder.get(update.orderId);
        // 段階のない通知 (counter の元の通知) で、工程や納期を消さない
        if (entry != null && (update.stage != null || entry.last == null)) {
            entry.last = update;
        }
    }
}
