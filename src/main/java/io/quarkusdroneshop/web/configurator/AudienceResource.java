package io.quarkusdroneshop.web.configurator;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import io.quarkus.qute.Template;
import io.quarkus.runtime.annotations.RegisterForReflection;
import jakarta.inject.Inject;
import jakarta.ws.rs.CookieParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 観客の QR コード注文 (F-19)。受付中だけ、用意した構成を 1 端末 1 件まで注文できる。 */
@Path("/audience")
public class AudienceResource {

    private static final String COOKIE = "audience";
    private static final String OUT_OF_STOCK = "在庫が足りません";

    private record Menu(String id, String label, String base, List<String> partIds) {
    }

    private static final List<Menu> MENUS = List.of(
            new Menu("easy", "かんたん", "QDC_A101", List.of()),
            new Menu("camera", "空撮", "QDC_A104_AT", List.of("CAMERA_4K")),
            new Menu("pro", "プロ", "QDC_A105_Pro01", List.of()));

    @RegisterForReflection
    public record Request(String menu) {
    }

    @RegisterForReflection
    public record Switch(boolean open) {
    }

    @ConfigProperty(name = "droneshop.configurator.enabled")
    boolean enabled;

    /** 進行者の操作に要るトークン。未設定なら、受付は開けられない。 */
    @ConfigProperty(name = "droneshop.audience.admin-token")
    Optional<String> adminToken;

    /** 会場に出す注文ページの URL。未設定なら、会場画面を開いた URL から作る。 */
    @ConfigProperty(name = "droneshop.audience.public-url")
    Optional<String> publicUrl;

    @Inject
    Configurator configurator;

    @Inject
    ConfiguratorResource orders;

    @Inject
    AudienceStore store;

    @Inject
    Template audienceTemplate;

    @Inject
    Template audienceBoardTemplate;

    /** Cookie の署名の鍵。再起動すると、端末の記録と一緒に無効になる。 */
    private final byte[] secret = new SecureRandom().generateSeed(32);

    @GET
    @Produces(MediaType.TEXT_HTML)
    public String page() {
        check();
        return audienceTemplate.instance().render();
    }

    @GET
    @Path("/board")
    @Produces(MediaType.TEXT_HTML)
    public String board() {
        check();
        return audienceBoardTemplate.data("publicUrl", publicUrl.orElse("")).render();
    }

    /** 注文ページの QR コード。URL は public-url、なければ開いた URL から作る。 */
    @GET
    @Path("/qr.svg")
    @Produces("image/svg+xml")
    public String qr(@Context UriInfo uri) throws WriterException {
        check();
        String url = publicUrl.filter(u -> !u.isBlank())
                .orElseGet(() -> uri.getBaseUriBuilder().path("audience").build().toString());
        BitMatrix matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, 0, 0);
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < matrix.getHeight(); y++) {
            for (int x = 0; x < matrix.getWidth(); x++) {
                if (matrix.get(x, y)) {
                    path.append('M').append(x).append(' ').append(y).append("h1v1h-1z");
                }
            }
        }
        return "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + matrix.getWidth() + ' '
                + matrix.getHeight() + "\" shape-rendering=\"crispEdges\"><rect width=\"100%\" height=\"100%\" "
                + "fill=\"#fff\"/><path d=\"" + path + "\"/></svg>";
    }

    @GET
    @Path("/state")
    @Produces(MediaType.APPLICATION_JSON)
    public Map<String, Object> state(@CookieParam(COOKIE) String cookie) {
        check();
        String device = device(cookie);
        AudienceStore.Entry mine = device == null ? null : store.byDevice(device);
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("open", store.isOpen());
        state.put("menus", MENUS.stream().map(m -> {
            Configurator.Quote quote = quote(m);
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", m.id());
            view.put("label", m.label());
            view.put("base", m.base().replace('_', '-'));
            view.put("price", quote.price());
            view.put("available", errors(quote).isEmpty());
            return view;
        }).toList());
        state.put("mine", mine == null ? null : view(mine));
        return state;
    }

    @POST
    @Path("/order")
    @Produces(MediaType.APPLICATION_JSON)
    public Response order(Request request, @CookieParam(COOKIE) String cookie) {
        check();
        if (!store.isOpen()) {
            return error(409, "今は受け付けていません。");
        }
        Menu menu = MENUS.stream().filter(m -> m.id().equals(request.menu())).findFirst().orElse(null);
        if (menu == null) {
            return error(400, "構成を選んでください。");
        }
        Configurator.Quote quote = quote(menu);
        if (!errors(quote).isEmpty()) {
            return error(409, "この構成は今は注文できません。");
        }
        String known = device(cookie);
        String device = known == null ? UUID.randomUUID().toString() : known;
        String orderId = UUID.randomUUID().toString();
        AudienceStore.Entry entry = store.reserve(device, orderId, menu.label());
        if (entry == null) {
            return error(409, "注文は 1 台につき 1 件までです。");
        }
        if (!orders.send(orderId, entry.nickname, menu.base(), menu.partIds(), 1, false, quote.price(), quote, true)) {
            store.cancel(device);
            return error(503, "注文を送信できませんでした。もう一度お試しください。");
        }
        return Response.accepted(view(entry))
                .cookie(new NewCookie.Builder(COOKIE).value(device + "." + sign(device)).path("/audience")
                        .httpOnly(true).sameSite(NewCookie.SameSite.LAX).maxAge(6 * 60 * 60).build())
                .build();
    }

    @GET
    @Path("/status")
    @Produces(MediaType.APPLICATION_JSON)
    public Map<String, Object> status(@QueryParam("token") String orderId) {
        check();
        AudienceStore.Entry entry = orderId == null ? null : store.byOrder(orderId);
        if (entry == null) {
            throw new NotFoundException();
        }
        return view(entry);
    }

    @GET
    @Path("/orders")
    @Produces(MediaType.APPLICATION_JSON)
    public Map<String, Object> list() {
        check();
        List<Map<String, Object>> list = new ArrayList<>();
        store.entries().stream().sorted(Comparator.comparing(e -> Integer.parseInt(
                e.nickname.substring(e.nickname.lastIndexOf(' ') + 1)))).forEach(e -> list.add(view(e)));
        return Map.of("open", store.isOpen(), "orders", list);
    }

    @POST
    @Path("/admin/open")
    @Produces(MediaType.APPLICATION_JSON)
    public Response open(Switch request, @HeaderParam("X-Admin-Token") String token) {
        check();
        String expected = adminToken.orElse("");
        if (expected.isEmpty() || token == null || !MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8))) {
            return error(401, "進行者のトークンが違います。");
        }
        store.setOpen(request.open());
        return Response.ok(Map.of("open", store.isOpen())).build();
    }

    private Configurator.Quote quote(Menu menu) {
        return configurator.quote(new Configurator.Selection(menu.base(), menu.partIds(), 1), Instant.now());
    }

    /** 棚の在庫が足りなくても、観客の注文は模擬の製造ラインで作るので受け付ける。 */
    private static List<String> errors(Configurator.Quote quote) {
        return quote.errors().stream().filter(e -> !OUT_OF_STOCK.equals(e)).toList();
    }

    private static Map<String, Object> view(AudienceStore.Entry entry) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("orderId", entry.orderId);
        view.put("nickname", entry.nickname);
        view.put("menu", entry.menu);
        view.put("update", entry.last);
        return view;
    }

    private String device(String cookie) {
        if (cookie == null || cookie.indexOf('.') < 0) {
            return null;
        }
        String id = cookie.substring(0, cookie.indexOf('.'));
        return MessageDigest.isEqual(sign(id).getBytes(StandardCharsets.UTF_8),
                cookie.substring(id.length() + 1).getBytes(StandardCharsets.UTF_8)) ? id : null;
    }

    private String sign(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private void check() {
        if (!enabled) {
            throw new NotFoundException();
        }
    }

    private static Response error(int status, String message) {
        return Response.status(status).type(MediaType.APPLICATION_JSON).entity(Map.of("message", message)).build();
    }
}
