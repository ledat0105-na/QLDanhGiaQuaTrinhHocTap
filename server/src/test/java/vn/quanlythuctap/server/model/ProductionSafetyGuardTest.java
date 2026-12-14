package vn.quanlythuctap.server.model;

import org.junit.jupiter.api.Test;
import vn.quanlythuctap.server.model.ProductionSafetyGuard.RestHttpGuardMode;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductionSafetyGuardTest {

    @Test
    void refusesStartupInProductionWhenHttpRestIsEnabledByDefault() {
        assertThatThrownBy(() -> ProductionSafetyGuard.validate(
                "PRODUCTION", "mysql", true, "jdbc:mysql://db:3306/app?sslMode=REQUIRED",
                null, true, RestHttpGuardMode.FAIL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HTTP/REST")
                .hasMessageContaining("8080");
    }

    @Test
    void emitsProminentWarningInProductionWhenConfiguredToWarnMode() throws Exception {
        List<String> warnings = ProductionSafetyGuard.validate(
                "PRODUCTION", "mysql", true, "jdbc:mysql://db:3306/app?sslMode=REQUIRED",
                null, true, RestHttpGuardMode.WARN);

        assertThat(warnings).hasSize(1);
        assertThat(warnings.get(0)).contains("HTTP/REST").contains("8080").contains("9443");
    }

    @Test
    void permitsProductionWhenSocketOnlyAndDevelopmentWhenHttpRestEnabled() throws Exception {
        // UnifiedServerMain (chỉ mở TLS 9443, httpRestEnabled=false) vượt qua sạch sẽ ở PRODUCTION
        List<String> prodSocketOnly = ProductionSafetyGuard.validate(
                "PRODUCTION", "mysql", true, "jdbc:mysql://db:3306/app?sslMode=REQUIRED",
                null, false, RestHttpGuardMode.FAIL);
        assertThat(prodSocketOnly).isEmpty();

        // DEVELOPMENT / TEST cho phép HTTP REST bình thường
        List<String> devRest = ProductionSafetyGuard.validate(
                "DEVELOPMENT", "demo", false, "", null, true, RestHttpGuardMode.FAIL);
        assertThat(devRest).isEmpty();

        assertThat(RestHttpGuardMode.parse("FAIL")).isEqualTo(RestHttpGuardMode.FAIL);
        assertThat(RestHttpGuardMode.parse("WARN")).isEqualTo(RestHttpGuardMode.WARN);
        assertThat(RestHttpGuardMode.parse("")).isEqualTo(RestHttpGuardMode.FAIL);
        assertThatThrownBy(() -> RestHttpGuardMode.parse("INVALID"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
