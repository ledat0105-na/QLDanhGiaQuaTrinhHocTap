package vn.quanlythuctap.server;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.MySQLContainer;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.monitoring.DbMonitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Step 1c verification on real MySQL 8.0.40:
 * Ensures HikariCP connections and DbMonitor permits are ALWAYS returned to the pool
 * when transactions fail with BusinessException or SQLException (> pool size iterations).
 */
class DbConnectionPoolTest {

    @Test
    void connectionsAreReturnedToHikariPoolWhenTransactionsThrowExceptions() throws Exception {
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
            int permitsBefore = DbMonitor.availablePermits();

            // Trigger 50 failing transactions (exceeds maximumPoolSize=32) -> must NOT exhaust pool!
            for (int i = 0; i < 50; i++) {
                assertThatThrownBy(() -> store.submit(1L, 999_999L, 1L, "Dev", "Desc"))
                        .isInstanceOf(BusinessException.class);
            }

            assertThat(DbMonitor.availablePermits()).isEqualTo(permitsBefore);
            assertThat(DbMonitor.activePoolConnections(mysql.getJdbcUrl(), mysql.getUsername())).isEqualTo(0);

            // Subsequent valid query must succeed immediately
            assertThat(store.byUsername("demo01")).isNotNull();
            assertThat(DbMonitor.activePoolConnections(mysql.getJdbcUrl(), mysql.getUsername())).isEqualTo(0);
        } finally {
            DbMonitor.closePools();
        }
    }
}
