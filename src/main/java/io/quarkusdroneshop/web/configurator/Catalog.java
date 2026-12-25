package io.quarkusdroneshop.web.configurator;

import io.smallrye.reactive.messaging.annotations.Blocking;
import jakarta.enterprise.context.ApplicationScoped;
import org.apache.avro.Conversions;
import org.apache.avro.LogicalTypes;
import org.apache.avro.Schema;
import org.apache.avro.generic.GenericRecord;
import org.eclipse.microprofile.reactive.messaging.Incoming;

import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 部品カタログと納期見込みの手元の写し。Pod ごとに先頭から読み直して作る。 */
@ApplicationScoped
public class Catalog {

    private final Map<String, Part> parts = new ConcurrentHashMap<>();
    private final Map<String, Estimate> estimates = new ConcurrentHashMap<>();

    /** バックオフィス (inventory) の在庫数。部品は partId、機材は品目名で持つ。届いていないものは、持たない。 */
    private final Map<String, Long> stock = new ConcurrentHashMap<>();
    private final Map<String, Integer> restockSeconds = new ConcurrentHashMap<>();

    @Incoming("parts-stock")
    @Blocking
    public void onPartStock(GenericRecord record) {
        if (record != null) {
            putStock(text(record, "partId"), ((Number) record.get("quantity")).longValue(),
                    record.hasField("restockSeconds") ? (Integer) record.get("restockSeconds") : null);
        }
    }

    @Incoming("component-stock")
    @Blocking
    public void onMachineStock(GenericRecord record) {
        if (record != null) {
            putStock(text(record, "item"), ((Number) record.get("quantity")).longValue(), null);
        }
    }

    public void putStock(String id, long quantity, Integer seconds) {
        stock.put(id, quantity);
        if (seconds != null) {
            restockSeconds.put(id, seconds);
        }
    }

    public Map<String, Long> stock() {
        return Map.copyOf(stock);
    }

    public Integer restockSeconds(String id) {
        return restockSeconds.get(id);
    }

    @Incoming("parts-catalog")
    @Blocking
    public void onPart(GenericRecord record) {
        Schema price = record.getSchema().getField("price").schema();
        put(new Part(text(record, "partId"), text(record, "name"), text(record, "category"), text(record, "series"),
                new Conversions.DecimalConversion().fromBytes(((ByteBuffer) record.get("price")).duplicate(), price,
                        (LogicalTypes.Decimal) price.getLogicalType()),
                (Integer) record.get("extraSeconds"), strings((Map<?, ?>) record.get("attributes")),
                ((Collection<?>) record.get("requires")).stream().map(Object::toString).toList(),
                (Boolean) record.get("active"), (Long) record.get("version")));
    }

    @Incoming("delivery-estimate")
    @Blocking
    public void onEstimate(GenericRecord record) {
        put(new Estimate((Integer) record.get("whiteQty"), (Integer) record.get("redQty"),
                (Boolean) record.get("acceptable"), (Long) record.get("earliestDueAt"),
                (Boolean) record.get("expressAvailable"), (Long) record.get("expressDueAt"),
                (Long) record.get("expiresAt"), (Long) record.get("calculatedAt")));
    }

    public void put(Part part) {
        parts.merge(part.partId(), part, (old, next) -> next.version() >= old.version() ? next : old);
    }

    public void put(Estimate estimate) {
        estimates.put(estimate.whiteQty() + "/" + estimate.redQty(), estimate);
    }

    public void clear() {
        parts.clear();
        estimates.clear();
        stock.clear();
        restockSeconds.clear();
    }

    /** 区分の順、名前の順。 */
    public List<Part> parts() {
        return parts.values().stream()
                .sorted(Comparator.<Part>comparingInt(p -> Integer.parseInt(p.attributes().getOrDefault("order", "0")))
                        .thenComparing(Part::category).thenComparing(Part::partId))
                .toList();
    }

    public Part part(String partId) {
        return parts.get(partId);
    }

    /** カタログの版。どれかの部品が変わると大きくなる。 */
    public long version() {
        return parts.values().stream().mapToLong(Part::version).sum();
    }

    public Estimate estimate(int white, int red) {
        return estimates.get(white + "/" + red);
    }

    public BigDecimal expressFee() {
        Part fee = parts.get("EXPRESS_FEE");
        return fee == null ? BigDecimal.ZERO : fee.price();
    }

    private static String text(GenericRecord record, String field) {
        return record.get(field).toString();
    }

    private static Map<String, String> strings(Map<?, ?> map) {
        Map<String, String> strings = new LinkedHashMap<>();
        map.forEach((k, v) -> strings.put(k.toString(), v.toString()));
        return strings;
    }
}
