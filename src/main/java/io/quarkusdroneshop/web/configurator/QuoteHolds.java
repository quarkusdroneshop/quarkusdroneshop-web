package io.quarkusdroneshop.web.configurator;

import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 見積りの取り置き。一定の時間、「注文から発送までの時間」を固定する。
 * 時刻でなく時間を固定するので、取り置きの間に注文しても、目安が過去にならない。
 * メモリにだけ持つ。再起動で消えたら、次の見積りで取り直す。
 */
@ApplicationScoped
public class QuoteHolds {

    /** 古いものから捨てる上限。 */
    private static final int MAX = 10_000;

    @ConfigProperty(name = "droneshop.configurator.quote-hold-seconds", defaultValue = "300")
    long holdSeconds;

    /** expressLeadMillis は、特急を選べなかったときは null。 */
    public record Hold(String id, Configurator.Selection selection, long normalLeadMillis, Long expressLeadMillis,
                       Instant expiresAt) {

        public long remainingSeconds(Instant now) {
            return Math.max(0, expiresAt.getEpochSecond() - now.getEpochSecond());
        }
    }

    private final Map<String, Hold> holds = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Hold> eldest) {
            return size() > MAX;
        }
    };

    /** 期限内で構成が同じ取り置き。無ければ null。 */
    public synchronized Hold find(String id, Configurator.Selection selection, Instant now) {
        Hold hold = id == null ? null : holds.get(id);
        return hold != null && hold.expiresAt().isAfter(now) && hold.selection().equals(selection) ? hold : null;
    }

    /** 見積りを取り置く。目安が出ていないか注文できない構成は、取り置かない (null)。 */
    public synchronized Hold hold(Configurator.Selection selection, Configurator.Quote quote, Instant now) {
        if (quote.normalDueAt() == null || !quote.errors().isEmpty()) {
            return null;
        }
        Hold hold = new Hold(UUID.randomUUID().toString(), selection, quote.normalDueAt() - now.toEpochMilli(),
                quote.expressDueAt() == null ? null : quote.expressDueAt() - now.toEpochMilli(),
                now.plusSeconds(holdSeconds));
        holds.put(hold.id(), hold);
        return hold;
    }
}
