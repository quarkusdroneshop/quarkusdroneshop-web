package io.quarkusdroneshop.web.configurator;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 構成の検査と、費用と納期の計算。注文の受け付けでも同じ検査をする (E-10)。 */
@ApplicationScoped
public class Configurator {

    private static final List<String> NOT_SELECTABLE = List.of("FEE", "BASE");
    public static final int MAX_QUANTITY = 3;

    @Inject
    Catalog catalog;

    /** 機材の在庫がないときの、補充の目安。生産管理の production.machine-restock と合わせる。 */
    @ConfigProperty(name = "droneshop.configurator.machine-restock-seconds", defaultValue = "180")
    int machineRestockSeconds;

    /** 見込みがこの時間より古ければ「暫定」にする。 */
    @ConfigProperty(name = "droneshop.configurator.provisional-after-seconds", defaultValue = "45")
    long provisionalAfterSeconds;

    /** base はベース製品の部品 ID (品目名)。partIds はオプション部品。 */
    public record Selection(String base, List<String> partIds, int quantity) {
    }

    /**
     * @param disabled 選べない部品と、その理由
     * @param errors   注文できない理由
     * @param price    1 台の費用 (特急料金を除く)
     * @param stock    在庫数 (部品は partId、製品は partId)。届いていないものは含まない
     * @param waiting  在庫が足りず、補充を待つもの
     * @param waitSeconds 補充にかかる目安。待たなければ 0
     */
    public record Quote(Map<String, String> disabled, List<String> errors, BigDecimal price, BigDecimal expressFee,
                        int extraSeconds, Long normalDueAt, boolean expressAvailable, Long expressDueAt,
                        String series, long catalogVersion, Map<String, Long> stock, List<String> waiting,
                        int waitSeconds, String estimateState) {

        /** 取り置いた「発送までの時間」を、今を起点にした目安にする。特急を選べるかは、今の状況のまま。 */
        public Quote held(QuoteHolds.Hold hold, Instant now) {
            long at = now.toEpochMilli();
            Long normal = normalDueAt;
            if (normal != null) {
                normal = at + hold.normalLeadMillis();
            }
            Long express = expressDueAt;
            if (express != null && hold.expressLeadMillis() != null) {
                express = at + hold.expressLeadMillis();
            }
            return new Quote(disabled, errors, price, expressFee, extraSeconds, normal, expressAvailable, express,
                    series, catalogVersion, stock, waiting, waitSeconds, estimateState);
        }
    }

    public Quote quote(Selection selection, Instant now) {
        List<String> errors = new ArrayList<>();
        Part base = selection.base() == null ? null : catalog.part(selection.base());
        if (base == null || !base.active() || !"BASE".equals(base.category())) {
            base = null;
            errors.add("ベースの製品を選んでください");
        }
        String series = base == null ? null : base.series();
        if (selection.quantity() < 1 || selection.quantity() > MAX_QUANTITY) {
            errors.add("数量は 1 から " + MAX_QUANTITY + " です");
        }
        List<Part> selected = new ArrayList<>();
        for (String id : selection.partIds() == null ? List.<String>of() : selection.partIds()) {
            Part part = catalog.part(id);
            if (part == null || !part.active() || NOT_SELECTABLE.contains(part.category())) {
                errors.add("選べない部品です: " + id);
            } else if (selected.stream().anyMatch(p -> p.category().equals(part.category()))) {
                errors.add("同じ区分の部品は 1 つだけです: " + part.name());
            } else {
                selected.add(part);
            }
        }

        Map<String, String> disabled = new LinkedHashMap<>();
        for (Part part : catalog.parts()) {
            if (NOT_SELECTABLE.contains(part.category()) || !part.active()) {
                continue;
            }
            // この部品を選んだ場合の構成 (同じ区分は置き換える)
            List<Part> with = new ArrayList<>(selected.stream()
                    .filter(p -> !p.category().equals(part.category())).toList());
            with.add(part);
            if (base != null) {
                with.add(base);
            }
            String reason = !"BOTH".equals(part.series()) && !part.series().equals(series)
                    ? ("A10PRO".equals(part.series()) ? "Pro 専用です" : "A10 専用です")
                    : Rules.violation(part, with);
            if (reason != null) {
                disabled.put(part.partId(), reason);
            }
        }
        selected.stream().filter(p -> disabled.containsKey(p.partId()))
                .forEach(p -> errors.add(p.name() + ": " + disabled.get(p.partId())));

        catalog.parts().stream()
                .filter(p -> p.active() && !NOT_SELECTABLE.contains(p.category())
                        && !"true".equals(p.attributes().get("optional")))
                .map(Part::category).distinct()
                .filter(category -> selected.stream().noneMatch(p -> p.category().equals(category)))
                .forEach(category -> errors.add("必須の区分が未選択です: " + category));

        BigDecimal price = selected.stream().map(Part::price)
                .reduce(base == null ? BigDecimal.ZERO : base.price(), BigDecimal::add);
        int extra = selected.stream().mapToInt(Part::extraSeconds).sum();

        // 取り付けも取り寄せもない構成は、ラインを通さず、すぐ発送する (生産管理の production.ship-without-line と合わせる)
        boolean immediate = base != null && extra == 0;
        boolean red = "A10PRO".equals(series);
        Estimate estimate = catalog.estimate(red ? 0 : selection.quantity(), red ? selection.quantity() : 0);
        boolean fresh = estimate != null && estimate.expiresAt() > now.toEpochMilli();
        if (!immediate && fresh && !estimate.acceptable()) {
            errors.add("在庫が足りません");
        }
        Map<String, Long> current = catalog.stock();
        Map<String, Long> stock = new LinkedHashMap<>();
        catalog.parts().forEach(p -> {
            Long count = current.get(stockKey(p));
            if (count != null) {
                stock.put(p.partId(), count);
            }
        });
        // 在庫が足りないものがあっても注文はできる。納期に、いちばん長い補充の目安を足す
        List<String> waiting = new ArrayList<>();
        int wait = 0;
        for (Part part : selected) {
            Long count = current.get(part.partId());
            if (count != null && count < (long) selection.quantity() * perUnit(base, part)) {
                waiting.add(part.name());
                Integer seconds = catalog.restockSeconds(part.partId());
                wait = Math.max(wait, seconds == null ? 120 : seconds);
            }
        }
        // 製造ラインで作るときは、標準部品も使う。同じ区分の部品を選んでいれば、そちらを使う
        if (!immediate && base != null) {
            for (String entry : base.attributes().getOrDefault("bom", "").split(",")) {
                String[] pair = entry.trim().split(":");
                Part standard = pair.length == 2 ? catalog.part(pair[0]) : null;
                if (standard == null
                        || selected.stream().anyMatch(p -> p.category().equals(standard.category()))) {
                    continue;
                }
                Long count = current.get(standard.partId());
                if (count != null && count < (long) selection.quantity() * Integer.parseInt(pair[1])) {
                    waiting.add(standard.name());
                    Integer seconds = catalog.restockSeconds(standard.partId());
                    wait = Math.max(wait, seconds == null ? 120 : seconds);
                }
            }
        }
        if (base != null) {
            Long count = current.get(stockKey(base));
            if (count != null && count < selection.quantity()) {
                waiting.add(base.partId().replace('_', '-'));
                wait = Math.max(wait, machineRestockSeconds);
            }
        }
        // 取り寄せの部品は、いちばん長いものを待つ
        for (Part part : selected) {
            wait = Math.max(wait, Integer.parseInt(part.attributes().getOrDefault("leadSeconds", "0")));
        }
        // 生産管理は 30 秒ごとに見込みを送り直す。届かなくなったら、期限までは「暫定」にする
        String estimateState = !fresh ? "UNKNOWN"
                : now.toEpochMilli() - estimate.calculatedAt() > provisionalAfterSeconds * 1000 ? "PROVISIONAL"
                : "CURRENT";
        // 見込みに、部品の取り付けの時間 (模擬) を足す
        // 見込みの時刻は計算した時点のものなので、経過した時間も足す
        long age = fresh ? Math.max(0, now.toEpochMilli() - estimate.calculatedAt()) : 0;
        long added = ((long) extra * selection.quantity() + wait) * 1000 + age;
        // 補充を待つ注文は、特急にできない
        boolean express = !immediate && wait == 0 && fresh && estimate.acceptable() && estimate.expressAvailable();
        return new Quote(disabled, errors, price, catalog.expressFee(), extra,
                immediate ? Long.valueOf(now.toEpochMilli() + wait * 1000L)
                        : fresh && estimate.earliestDueAt() != null ? estimate.earliestDueAt() + added : null,
                express, express ? estimate.expressDueAt() + added : null,
                series, catalog.version(), stock, waiting, wait, estimateState);
    }

    /** 1 台で使う個数。標準部品と置き換える部品は、標準の個数を使う。 */
    private int perUnit(Part base, Part part) {
        if (base == null) {
            return 1;
        }
        for (String entry : base.attributes().getOrDefault("bom", "").split(",")) {
            String[] pair = entry.trim().split(":");
            Part standard = pair.length == 2 ? catalog.part(pair[0]) : null;
            if (standard != null && standard.category().equals(part.category())) {
                return Integer.parseInt(pair[1]);
            }
        }
        return 1;
    }

    /** 製品の在庫は品目名、部品の在庫は partId で持つ。 */
    private static String stockKey(Part part) {
        return "BASE".equals(part.category()) ? part.attributes().getOrDefault("item", part.partId()) : part.partId();
    }
}
