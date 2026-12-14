package vn.quanlythuctap.server.socket;

import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.monitoring.MonitoringEngine;

import javax.net.ServerSocketFactory;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * Mục 3/4: Đo độ chênh thời gian phản hồi thực tế qua TCP Unified Socket giữa
 * "tên đăng nhập không tồn tại" và "đúng tên đăng nhập nhưng sai mật khẩu".
 * Dùng tối thiểu 30 cặp xen kẽ (sau 3 cặp làm nóng), so sánh theo median với ngưỡng nới
 * hợp lý để ổn định trên CI:
 * {@code timing.parity.samples} (mặc định 30, tối thiểu 30),
 * {@code timing.parity.max.ratio} (mặc định 1.75),
 * {@code timing.parity.max.diff.ms} (mặc định 120.0),
 * {@code timing.parity.min.bcrypt.ms} (mặc định 25.0).
 */
class LoginTimingParitySocketTest {

    @Test
    void measuresLoginTimingParityOverLiveUnifiedSocketWithinConfiguredThreshold() throws Exception {
        int samples = Math.max(30, Integer.parseInt(System.getProperty("timing.parity.samples", "30")));
        double maxRatio = Double.parseDouble(System.getProperty("timing.parity.max.ratio", "1.75"));
        double maxDiffMs = Double.parseDouble(System.getProperty("timing.parity.max.diff.ms", "120.0"));
        double minBcryptMs = Double.parseDouble(System.getProperty("timing.parity.min.bcrypt.ms", "25.0"));

        var store = new DemoStore();
        var logFile = Files.createTempDirectory("timing-parity-").resolve("mon.log");
        var monitoring = new MonitoringEngine(logFile);
        var sm = new ClientSessionManager();
        var highLimiter = new LoginRateLimiter(1000, 60_000, 60_000);
        var dispatcher = new RequestDispatcher(
                new InternshipController(store, new vn.quanlythuctap.server.model.InMemorySessionStore(), highLimiter),
                null, null, sm, monitoring, highLimiter)
                .withWorkflowServices(store, null, null, null, null);

        try (var server = new UnifiedSocketServer("127.0.0.1", 0, 20, 15_000,
                ProtocolEnvelope.DEFAULT_MAX_FRAME_BYTES, ServerSocketFactory.getDefault(), sm, dispatcher, monitoring);
             var client = new UnifiedSocketClient("127.0.0.1", server.port())) {
            client.connect();

            // Làm nóng JIT & BCrypt (3 cặp)
            for (int w = 0; w < 3; w++) {
                expectNeutralFailure(client, "demo01", "WarmupWrong#" + w);
                expectNeutralFailure(client, "khong_ton_tai_warmup_" + w, "WarmupWrong#" + w);
            }

            double[] wrongPwdMs = new double[samples];
            double[] missingUserMs = new double[samples];
            for (int i = 0; i < samples; i++) {
                if (i % 2 == 0) {
                    wrongPwdMs[i] = measureFailureMs(client, "demo01", "WrongPassword#" + i);
                    missingUserMs[i] = measureFailureMs(client, "ghost_user_timing_" + i, "WrongPassword#" + i);
                } else {
                    missingUserMs[i] = measureFailureMs(client, "ghost_user_timing_" + i, "WrongPassword#" + i);
                    wrongPwdMs[i] = measureFailureMs(client, "demo01", "WrongPassword#" + i);
                }
            }

            Stats wrongStats = Stats.of(wrongPwdMs);
            Stats missingStats = Stats.of(missingUserMs);
            double absMedianDiff = Math.abs(wrongStats.medianMs - missingStats.medianMs);
            double medianRatio = Math.max(wrongStats.medianMs, missingStats.medianMs)
                    / Math.max(1.0, Math.min(wrongStats.medianMs, missingStats.medianMs));

            System.out.printf(Locale.ROOT,
                    "LOGIN TIMING PARITY (live TCP socket, n=%d): "
                            + "wrong_password[min=%.1fms, median=%.1fms, mean=%.1fms, p95=%.1fms] | "
                            + "missing_user[min=%.1fms, median=%.1fms, mean=%.1fms, p95=%.1fms] | "
                            + "median_diff=%.1fms (threshold<=%.1fms) | ratio=%.2fx (threshold<=%.2fx)%n",
                    samples,
                    wrongStats.minMs, wrongStats.medianMs, wrongStats.meanMs, wrongStats.p95Ms,
                    missingStats.minMs, missingStats.medianMs, missingStats.meanMs, missingStats.p95Ms,
                    absMedianDiff, maxDiffMs, medianRatio, maxRatio);

            assertThat(wrongStats.medianMs).as("BCrypt cost 12 must run on wrong password").isGreaterThanOrEqualTo(minBcryptMs);
            assertThat(missingStats.medianMs).as("Dummy BCrypt cost 12 must run on missing user").isGreaterThanOrEqualTo(minBcryptMs);
            assertThat(medianRatio).as("Median ratio must stay <= %.2fx", maxRatio).isLessThanOrEqualTo(maxRatio);
            assertThat(absMedianDiff).as("Absolute median diff must stay <= %.1fms", maxDiffMs).isLessThanOrEqualTo(maxDiffMs);
        } finally {
            monitoring.close();
        }
    }

    private static double measureFailureMs(UnifiedSocketClient client, String username, String password) throws Exception {
        long start = System.nanoTime();
        expectNeutralFailure(client, username, password);
        return (System.nanoTime() - start) / 1_000_000.0;
    }

    private static void expectNeutralFailure(UnifiedSocketClient client, String username, String password) throws Exception {
        try {
            client.send("LOGIN", "", Map.of("username", username, "password", password));
            fail("Expected LOGIN failure for " + username);
        } catch (BusinessException expected) {
            assertThat(expected.getMessage()).isEqualTo("Thông tin đăng nhập không hợp lệ.");
        }
    }

    private record Stats(double minMs, double medianMs, double meanMs, double p95Ms) {
        static Stats of(double[] values) {
            double[] sorted = values.clone();
            Arrays.sort(sorted);
            double sum = 0;
            for (double v : sorted) sum += v;
            double med = sorted.length % 2 == 1
                    ? sorted[sorted.length / 2]
                    : (sorted[sorted.length / 2 - 1] + sorted[sorted.length / 2]) / 2.0;
            int p95Idx = Math.min(sorted.length - 1, (int) Math.ceil(sorted.length * 0.95) - 1);
            return new Stats(sorted[0], med, sum / sorted.length, sorted[p95Idx]);
        }
    }
}
