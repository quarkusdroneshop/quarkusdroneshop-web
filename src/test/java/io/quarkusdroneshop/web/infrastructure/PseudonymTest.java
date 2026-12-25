package io.quarkusdroneshop.web.infrastructure;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PseudonymTest {

    @Test
    void matchesTheFlinkExpression() {
        // SHA-256("abc") の先頭 16 桁 (秘密の値 "a" + 名前 "bc")
        Assertions.assertEquals("anon-ba7816bf8f01cfea", Pseudonym.hash("a", "bc"));
    }
}
