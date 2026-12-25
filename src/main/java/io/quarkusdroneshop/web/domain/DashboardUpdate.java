package io.quarkusdroneshop.web.domain;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.quarkusdroneshop.domain.OrderStatus;
import io.quarkus.runtime.annotations.RegisterForReflection;

@RegisterForReflection
public class DashboardUpdate {

    // counter 側 (発行元) の orderId/itemId は自由形式の String (UUID とは限らない。
    // このセッションのテストで実際に "aggregator-test-0001" のような非UUID文字列が
    // 送られ、UUID 型だと JSON デシリアライズに失敗して web-updates チャンネル全体が
    // 恒久的にブロックされクラッシュループする不具合が発生した)。counter 側の
    // DashboardUpdate と同じく String で受ける。
    public final String orderId;

    public final String itemId;

    public final String name;

    public final String item;

    public final OrderStatus status;

    public final String madeBy;

    // ここから下は、工場で作る注文だけに入る (ない通知もある)
    public final String stage;

    public final String lineState;

    public final String process;

    public final Long dueAt;

    public final Long promisedDueAt;

    public final Boolean simulated;

    /** 工場の項目がない通知。 */
    public DashboardUpdate(String orderId, String itemId, String name, String item, OrderStatus status,
                           String madeBy) {
        this(orderId, itemId, name, item, status, madeBy, null, null, null, null, null, null);
    }

    @JsonCreator(mode = JsonCreator.Mode.PROPERTIES)
    public DashboardUpdate(
            @JsonProperty("orderId") final String orderId,
            @JsonProperty("itemId") String itemId,
            @JsonProperty("name") String name,
            @JsonProperty("item") String item,
            @JsonProperty("status") OrderStatus status,
            @JsonProperty("madeBy") String madeBy,
            @JsonProperty("stage") String stage,
            @JsonProperty("lineState") String lineState,
            @JsonProperty("process") String process,
            @JsonProperty("dueAt") Long dueAt,
            @JsonProperty("promisedDueAt") Long promisedDueAt,
            @JsonProperty("simulated") Boolean simulated) {
        this.stage = stage;
        this.lineState = lineState;
        this.process = process;
        this.dueAt = dueAt;
        this.promisedDueAt = promisedDueAt;
        this.simulated = simulated;
        this.orderId = orderId;
        this.itemId = itemId;
        this.name = name;
        this.item = item;
        this.status = status;
        this.madeBy = madeBy;
    }
}
