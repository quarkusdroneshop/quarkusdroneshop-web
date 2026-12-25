package io.quarkusdroneshop.web.configurator;

import io.quarkus.runtime.annotations.RegisterForReflection;

/** 納期見込み (dataproduct-delivery-estimate) の 1 件。時刻はエポックミリ秒。 */
@RegisterForReflection
public record Estimate(int whiteQty, int redQty, boolean acceptable, Long earliestDueAt, boolean expressAvailable,
                       Long expressDueAt, long expiresAt,
                       long calculatedAt) {
}
