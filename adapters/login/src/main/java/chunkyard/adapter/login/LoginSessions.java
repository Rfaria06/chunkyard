package chunkyard.adapter.login;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Base64;
import java.util.Optional;

import javax.sql.DataSource;

import jakarta.enterprise.context.ApplicationScoped;

import io.quarkus.oidc.AuthorizationCodeTokens;

/** Keeps the tokens of everyone who is signed in, so that a browser never holds one. */
@ApplicationScoped
class LoginSessions {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final DataSource dataSource;

    LoginSessions(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Returns the id that goes into the browser's cookie. */
    String open(AuthorizationCodeTokens tokens, Duration lifetime) {
        String id = newId();
        run("delete from login_session where expires_at < now()", statement -> {
        });
        run("""
                insert into login_session (id_hash, id_token, access_token, access_token_expires_in,
                                           access_token_scope, refresh_token, expires_at)
                values (?, ?, ?, ?, ?, ?, now() + make_interval(secs => ?))
                """, statement -> {
            statement.setBytes(1, hash(id));
            statement.setString(2, tokens.getIdToken());
            statement.setString(3, tokens.getAccessToken());
            statement.setObject(4, tokens.getAccessTokenExpiresIn());
            statement.setString(5, tokens.getAccessTokenScope());
            statement.setString(6, tokens.getRefreshToken());
            statement.setDouble(7, lifetime.toSeconds());
        });
        return id;
    }

    Optional<AuthorizationCodeTokens> find(String id) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement("""
                        select id_token, access_token, refresh_token, access_token_expires_in, access_token_scope
                        from login_session
                        where id_hash = ? and expires_at > now()
                        """)) {
            statement.setBytes(1, hash(id));
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new AuthorizationCodeTokens(row.getString(1), row.getString(2), row.getString(3),
                        row.getObject(4, Long.class), row.getString(5)));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("The sign-in session could not be read", e);
        }
    }

    void close(String id) {
        run("delete from login_session where id_hash = ?", statement -> statement.setBytes(1, hash(id)));
    }

    void closeAfter(String id, Duration delay) {
        run("update login_session set expires_at = least(expires_at, now() + make_interval(secs => ?)) where id_hash = ?",
                statement -> {
                    statement.setDouble(1, delay.toSeconds());
                    statement.setBytes(2, hash(id));
                });
    }

    private void run(String sql, Parameters parameters) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(sql)) {
            parameters.set(statement);
            statement.executeUpdate();
        } catch (SQLException e) {
            throw new IllegalStateException("The sign-in session could not be saved", e);
        }
    }

    private static String newId() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] hash(String id) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(id.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @FunctionalInterface
    private interface Parameters {
        void set(PreparedStatement statement) throws SQLException;
    }
}
