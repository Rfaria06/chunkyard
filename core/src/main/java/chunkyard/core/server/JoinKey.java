package chunkyard.core.server;

import java.security.SecureRandom;
import java.util.Base64;

/** The secret part of a server's join link. Whoever has it may see the join page without signing in. */
public record JoinKey(String value) {

    private static final SecureRandom RANDOM = new SecureRandom();

    public static JoinKey random() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return new JoinKey(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }
}
