package vn.quanlythuctap.server;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mục 2b: Kiểm tra tự động đóng gói:
 * 1) Script & lớp AdminRecoveryMain KHÔNG có trong bộ cài client (jpackage / client.jar / common.jar).
 * 2) Dockerfile mặc định KHÔNG đưa script hay lớp AdminRecoveryMain vào image production
 *    (INCLUDE_ADMIN_RECOVERY=false), chỉ đưa vào khi cấu hình bật tường minh.
 * 3) Script .ps1/.sh đọc DB từ biến môi trường, không nhận mật khẩu qua dòng lệnh và không in mật khẩu ra màn hình.
 */
class PackagingSecurityAuditTest {

    private static Path repoRoot() {
        Path cwd = Path.of("").toAbsolutePath();
        if (Files.exists(cwd.resolve("Dockerfile")) && Files.exists(cwd.resolve("settings.gradle"))) {
            return cwd;
        }
        Path parent = cwd.getParent();
        if (parent != null && Files.exists(parent.resolve("Dockerfile"))) {
            return parent;
        }
        throw new IllegalStateException("Không xác định được thư mục gốc repo từ: " + cwd);
    }

    @Test
    void dockerProductionImageExcludesAdminRecoveryByDefaultAndClientDoesNotPackageIt() throws Exception {
        Path root = repoRoot();

        // 1. Dockerfile mặc định INCLUDE_ADMIN_RECOVERY=false và loại bỏ AdminRecoveryMain khỏi server.jar
        String dockerfile = Files.readString(root.resolve("Dockerfile"), StandardCharsets.UTF_8);
        assertThat(dockerfile)
                .contains("ARG INCLUDE_ADMIN_RECOVERY=false")
                .contains("-PincludeAdminRecovery=${INCLUDE_ADMIN_RECOVERY}")
                .contains("if [ \"${INCLUDE_ADMIN_RECOVERY}\" = \"true\" ]");

        String serverGradle = Files.readString(root.resolve("server/build.gradle"), StandardCharsets.UTF_8);
        assertThat(serverGradle)
                .contains("includeAdminRecovery")
                .contains("exclude '**/AdminRecoveryMain*.class'");

        // 2. Client build & jpackage script KHÔNG phụ thuộc runtime vào :server và có kiểm tra chặn đóng gói
        String clientGradle = Files.readString(root.resolve("client/build.gradle"), StandardCharsets.UTF_8);
        assertThat(clientGradle).doesNotContain("implementation project(':server')");
        assertThat(clientGradle).doesNotContain("runtimeOnly project(':server')");

        String jpackageScript = Files.readString(root.resolve("scripts/build-client-installer.ps1"), StandardCharsets.UTF_8);
        assertThat(jpackageScript).contains("admin-recovery|AdminRecovery");

        // Nếu client.jar / common.jar đã được build, kiểm tra trực tiếp bên trong file ZIP/JAR
        for (String jarRel : new String[]{"client/build/libs/client.jar", "common/build/libs/common.jar"}) {
            Path jarPath = root.resolve(jarRel);
            if (Files.isRegularFile(jarPath)) {
                try (ZipFile zip = new ZipFile(jarPath.toFile())) {
                    boolean hasRecovery = zip.stream()
                            .anyMatch(e -> e.getName().toLowerCase().contains("adminrecovery")
                                    || e.getName().toLowerCase().contains("admin-recovery"));
                    assertThat(hasRecovery).as("%s must not contain AdminRecovery artifacts", jarRel).isFalse();
                }
            }
        }
    }

    @Test
    void recoveryScriptsEnforceEnvCredentialsAndNeverEchoPasswords() throws Exception {
        Path root = repoRoot();

        String ps1 = Files.readString(root.resolve("scripts/admin-recovery.ps1"), StandardCharsets.UTF_8);
        assertThat(ps1)
                .contains("$env:DB_URL")
                .contains("$env:DB_USER")
                .contains("-PasswordOut")
                .doesNotContain("[string]$DbPassword")
                .doesNotContain("--db-password")
                .doesNotContain("--jdbc-url")
                .doesNotContain("Write-Host $env:DB_PASSWORD")
                .doesNotContain("Write-Output $env:DB_PASSWORD");

        String sh = Files.readString(root.resolve("scripts/admin-recovery.sh"), StandardCharsets.UTF_8);
        assertThat(sh)
                .contains("DB_URL")
                .contains("DB_USER")
                .contains("--db-*|--jdbc-*|--password=*|-p*|--secret=*")
                .doesNotContain("echo \"$DB_PASSWORD\"")
                .doesNotContain("echo $DB_PASSWORD");
    }
}
