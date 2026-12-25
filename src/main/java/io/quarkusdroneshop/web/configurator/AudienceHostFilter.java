package io.quarkusdroneshop.web.configurator;

import io.quarkus.vertx.http.runtime.filters.Filters;
import io.vertx.ext.web.RoutingContext;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * 観客向けのホスト名で来たリクエストには、観客ページに要るものだけを返す (N-15)。
 * 進行者の画面、受付の操作、注文の一覧、店の画面と API は、404 にする。
 */
@ApplicationScoped
public class AudienceHostFilter {

    private static final Set<String> ALLOWED = Set.of(
            "GET /audience", "GET /audience/state", "POST /audience/order",
            "GET /css/audience.css", "GET /js/audience.js", "GET /js/audience-common.js");

    /** このホスト名は、観客向けとして扱う。 */
    @ConfigProperty(name = "droneshop.audience.public-host")
    Optional<String> publicHost;

    /** この文字で始まるホスト名も、観客向けとして扱う (Route web-audience の自動のホスト名)。 */
    @ConfigProperty(name = "droneshop.audience.public-host-prefix", defaultValue = "web-audience")
    String publicHostPrefix;

    void register(@Observes Filters filters) {
        // 静的ファイルや CORS より前に判定する
        filters.register(this::filter, 1000);
    }

    private void filter(RoutingContext context) {
        String method = context.request().method().name();
        if (isPublicHost(context.request().getHeader("Host"))
                && !ALLOWED.contains(("HEAD".equals(method) ? "GET" : method) + ' ' + context.normalizedPath())) {
            context.response().setStatusCode(404).end();
            return;
        }
        context.next();
    }

    boolean isPublicHost(String header) {
        if (header == null) {
            return false;
        }
        String host = header.toLowerCase(Locale.ROOT).replaceFirst(":\\d+$", "");
        return publicHost.filter(h -> h.equalsIgnoreCase(host)).isPresent()
                || (!publicHostPrefix.isBlank() && host.startsWith(publicHostPrefix.toLowerCase(Locale.ROOT)));
    }
}
