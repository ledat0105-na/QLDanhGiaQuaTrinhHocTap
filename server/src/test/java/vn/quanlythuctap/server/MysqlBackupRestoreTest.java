package vn.quanlythuctap.server;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.Container;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Testcontainers;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.model.WorkflowStore;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies real MySQL 8.0.40 logical backup ({@code mysqldump --single-transaction})
 * and full restore into a clean database, confirming data integrity via {@link MysqlStore}.
 */
@Tag("mysql")
@Testcontainers(disabledWithoutDocker = true)
class MysqlBackupRestoreTest {

    @org.testcontainers.junit.jupiter.Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.40")
            .withDatabaseName("ql_thuctap_src")
            .withUsername("qltt_ops")
            .withPassword("OpsTest@12345");

    @Test
    void mysqldumpBackupAndRestorePreservesSchemaAndAccounts() throws Exception {
        String srcUrl = MYSQL.getJdbcUrl();
        Flyway.configure()
                .dataSource(srcUrl, MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration", "classpath:db/demo")
                .load()
                .migrate();

        MysqlStore srcStore = new MysqlStore(srcUrl, MYSQL.getUsername(), MYSQL.getPassword());
        srcStore.createManagedAccount(new WorkflowStore.AccountDraft(
                "backup_sentinel", "SentinelPass1", "Tài khoản kiểm chứng backup",
                "backup_sentinel@example.invalid", "NHAN_VIEN_DAO_TAO", null, null, "HOAT_DONG"));
        int srcAccountCount = srcStore.listManagedAccounts().size();
        assertThat(srcStore.findManagedAccountByUsername("backup_sentinel")).isPresent();

        // 1. Run real mysqldump inside the MySQL 8 container (using MYSQL_PWD env, never on CLI)
        String rootPass = MYSQL.getPassword();
        Container.ExecResult dump = MYSQL.execInContainer(
                "sh", "-c",
                "MYSQL_PWD='" + rootPass + "' mysqldump -u root --single-transaction --routines --triggers ql_thuctap_src > /tmp/ql_thuctap_backup.sql");
        assertThat(dump.getExitCode())
                .as("mysqldump failed: %s", dump.getStderr())
                .isZero();

        // 2. Create clean restore database and grant privileges to app user
        try (Connection c = DriverManager.getConnection(
                "jdbc:mysql://" + MYSQL.getHost() + ":" + MYSQL.getFirstMappedPort() + "/",
                "root", rootPass);
             Statement s = c.createStatement()) {
            s.execute("CREATE DATABASE ql_thuctap_restored CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            s.execute("GRANT ALL PRIVILEGES ON ql_thuctap_restored.* TO '" + MYSQL.getUsername() + "'@'%'");
            s.execute("FLUSH PRIVILEGES");
        }

        // 3. Restore dump into clean database
        Container.ExecResult restore = MYSQL.execInContainer(
                "sh", "-c",
                "MYSQL_PWD='" + rootPass + "' mysql -u root ql_thuctap_restored < /tmp/ql_thuctap_backup.sql");
        assertThat(restore.getExitCode())
                .as("mysql restore failed: %s", restore.getStderr())
                .isZero();

        // 4. Verify restored database through MysqlStore
        String restoredUrl = srcUrl.replace("/ql_thuctap_src", "/ql_thuctap_restored");
        MysqlStore restoredStore = new MysqlStore(restoredUrl, MYSQL.getUsername(), MYSQL.getPassword());
        assertThat(restoredStore.findManagedAccountByUsername("backup_sentinel")).isPresent();
        assertThat(restoredStore.listManagedAccounts()).hasSize(srcAccountCount);
        assertThat(restoredStore.byUsername("demo01")).isNotNull();
    }
}
