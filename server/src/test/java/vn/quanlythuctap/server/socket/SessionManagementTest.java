package vn.quanlythuctap.server.socket;

import com.fasterxml.jackson.databind.JsonNode;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.InMemorySessionStore;
import vn.quanlythuctap.server.model.JdbcSessionStore;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.model.SessionStore;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionManagementTest {

    @Test
    void demoSessionListRevokeAndAdminRbacNeverExposeRawToken() throws Exception {
        DemoStore store = new DemoStore(new DemoAcademicCatalogStore());
        InMemorySessionStore sessionStore = new InMemorySessionStore();
        InternshipController core = new InternshipController(store, sessionStore, new LoginRateLimiter());
        RequestDispatcher dispatcher = new RequestDispatcher(
                core, null, null, new ClientSessionManager(), SocketEventListener.NOOP, new LoginRateLimiter()
        ).withSessionStore(sessionStore);

        // User logs in twice (2 devices)
        Session sv1 = core.login("demo01", "Demo@12345".toCharArray());
        Session sv2 = core.login("demo01", "Demo@12345".toCharArray());
        Session admin = core.login("demo_admin", "Demo@12345".toCharArray());

        Response listResp = dispatcher.dispatch("c1", "127.0.0.1",
                Request.of("SESSIONS_LIST", sv1.token(), Map.of()));
        assertTrue(listResp.success(), listResp.message());
        JsonNode data = listResp.payload();
        assertEquals(2, data.path("count").asInt());

        // Ensure raw tokens AND full 64-char hashes NEVER appear in serialized response
        String rawJson = ProtocolEnvelope.mapper().writeValueAsString(listResp);
        assertFalse(rawJson.contains(sv1.token()), "Raw token 1 must never appear in response");
        assertFalse(rawJson.contains(sv2.token()), "Raw token 2 must never appear in response");
        assertFalse(rawJson.contains(SessionStore.hashToken(sv1.token())), "Full SHA-256 hash must never appear");
        assertFalse(rawJson.contains(SessionStore.hashToken(sv2.token())), "Full SHA-256 hash must never appear");

        // Find the non-current sessionId and revoke it
        String otherSessionId = null;
        int currentCount = 0;
        for (JsonNode item : data.path("items")) {
            assertEquals(12, item.path("sessionId").asText().length());
            if (item.path("current").asBoolean()) {
                currentCount++;
            } else {
                otherSessionId = item.path("sessionId").asText();
            }
        }
        assertEquals(1, currentCount);
        assertNotEquals(null, otherSessionId);

        Response revokeOther = dispatcher.dispatch("c1", "127.0.0.1",
                Request.of("SESSION_REVOKE", sv1.token(), Map.of("sessionId", otherSessionId)));
        assertTrue(revokeOther.success());
        assertTrue(revokeOther.payload().path("revoked").asBoolean());

        // sv2 must now be revoked, sv1 still active
        assertTrue(sessionStore.resolveAccountId(sv2.token()).isEmpty());
        assertTrue(sessionStore.resolveAccountId(sv1.token()).isPresent());

        // Non-admin cannot view or revoke admin's sessions
        Response forbiddenList = dispatcher.dispatch("c1", "127.0.0.1",
                Request.of("SESSIONS_LIST", sv1.token(), Map.of("accountId", admin.accountId())));
        assertFalse(forbiddenList.success());
        assertEquals("FORBIDDEN", forbiddenList.errorCode());

        // Admin can view & revoke all sessions of sv1
        Response adminList = dispatcher.dispatch("c2", "127.0.0.1",
                Request.of("SESSIONS_LIST", admin.token(), Map.of("accountId", sv1.accountId())));
        assertTrue(adminList.success());
        assertEquals(1, adminList.payload().path("count").asInt());

        Response adminRevokeAll = dispatcher.dispatch("c2", "127.0.0.1",
                Request.of("SESSION_REVOKE_ALL", admin.token(), Map.of("accountId", sv1.accountId())));
        assertTrue(adminRevokeAll.success());
        assertTrue(sessionStore.resolveAccountId(sv1.token()).isEmpty());
    }

    @Test
    void mysqlJdbcSessionStoreListsAndRevokesByShortId() throws Exception {
        try (MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0.40")
                .withDatabaseName("quan_ly_thuc_tap")
                .withUsername("test_user")
                .withPassword("test_pass")) {
            mysql.start();
            Flyway.configure()
                    .dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())
                    .locations("classpath:db/migration", "classpath:db/demo")
                    .load()
                    .migrate();

            MysqlStore store = new MysqlStore(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
            JdbcSessionStore jdbcSessions = new JdbcSessionStore(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
            InternshipController core = new InternshipController(store, jdbcSessions, new LoginRateLimiter());

            Session s1 = core.login("demo01", "Demo@12345".toCharArray());
            Session s2 = core.login("demo01", "Demo@12345".toCharArray());

            var list = jdbcSessions.listActiveSessions(s1.accountId(), s1.token());
            assertEquals(2, list.size());
            var other = list.stream().filter(i -> !i.current()).findFirst().orElseThrow();
            assertEquals(12, other.sessionId().length());
            assertFalse(other.sessionId().contains(s2.token()));

            assertTrue(jdbcSessions.revokeBySessionId(s1.accountId(), other.sessionId()));
            assertTrue(jdbcSessions.resolveAccountId(s2.token()).isEmpty());
            assertTrue(jdbcSessions.resolveAccountId(s1.token()).isPresent());
        }
    }
}
