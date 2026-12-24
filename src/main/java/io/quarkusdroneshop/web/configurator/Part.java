package io.quarkusdroneshop.web.configurator;

import io.quarkus.runtime.annotations.RegisterForReflection;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** 部品カタログ (dataproduct-parts-catalog) の 1 件の、手元の写し。 */
@RegisterForReflection
public record Part(String partId, String name, String category, String series, BigDecimal price, int extraSeconds,
                   Map<String, String> attributes, List<String> requires, boolean active, long version) {
}
