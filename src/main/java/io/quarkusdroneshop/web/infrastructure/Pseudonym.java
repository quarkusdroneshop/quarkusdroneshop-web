package io.quarkusdroneshop.web.infrastructure;

import jakarta.enterprise.context.ApplicationScoped;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

/** お客様の名前の仮名。order-events の Flink SQL と同じ計算をする。 */
@ApplicationScoped
public class Pseudonym {

    /** 未設定なら、仮名化していない環境として、名前をそのまま使う。 */
    @ConfigProperty(name = "droneshop.pseudonym-secret")
    Optional<String> secret;

    public String of(String value) {
        String key = secret.orElse("");
        if (key.isEmpty() || value == null || value.isEmpty()) {
            return value;
        }
        return hash(key, value);
    }

    static String hash(String key, String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((key + value).getBytes(StandardCharsets.UTF_8));
            return "anon-" + HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
