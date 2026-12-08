package vn.quanlythuctap.server.duyetcongbo;

import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.duyetcongbo.GradeApprovalStore.GradeComponent;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GradeApprovalCalculationsTest {

    private static List<GradeComponent> standardFourComponents() {
        return List.of(
                new GradeComponent("Chuyên cần", new BigDecimal("10.00"), new BigDecimal("10.00")),
                new GradeComponent("Nhật ký", new BigDecimal("10.00"), new BigDecimal("20.00")),
                new GradeComponent("Đơn vị", new BigDecimal("10.00"), new BigDecimal("30.00")),
                new GradeComponent("Báo cáo", new BigDecimal("10.00"), new BigDecimal("40.00"))
        );
    }

    @Test
    void computesWeightedTotalScore760HalfUpTwoDecimals() throws Exception {
        var components = standardFourComponents();
        var scores = List.of(
                new BigDecimal("8"),
                new BigDecimal("7"),
                new BigDecimal("6"),
                new BigDecimal("9")
        );
        BigDecimal total = GradeApprovalCalculations.computeTotalScore(components, scores, true);
        assertThat(total).isEqualByComparingTo("7.60");
        assertThat(total.toPlainString()).isEqualTo("7.60");
    }

    @Test
    void roundsHalfUpToTwoDecimalPlaces() throws Exception {
        var components = List.of(
                new GradeComponent("Phần 1", new BigDecimal("10.00"), new BigDecimal("33.33")),
                new GradeComponent("Phần 2", new BigDecimal("10.00"), new BigDecimal("66.67"))
        );
        // 7 * 0.3333 + 8 * 0.6667 = 2.3331 + 5.3336 = 7.6667 -> 7.67
        BigDecimal total = GradeApprovalCalculations.computeTotalScore(
                components, List.of(new BigDecimal("7"), new BigDecimal("8")), true);
        assertThat(total.toPlainString()).isEqualTo("7.67");

        // Exact half-up boundary: 7.555 -> 7.56
        var single = List.of(new GradeComponent("Tổng", new BigDecimal("10.00"), new BigDecimal("100.00")));
        assertThat(GradeApprovalCalculations.computeTotalScore(single, List.of(new BigDecimal("7.555")), true)
                .toPlainString()).isEqualTo("7.56");
        assertThat(GradeApprovalCalculations.computeTotalScore(single, List.of(new BigDecimal("7.554")), true)
                .toPlainString()).isEqualTo("7.55");
    }

    @Test
    void distinguishesZeroScoreFromBlankNullCell() throws Exception {
        var components = standardFourComponents();

        // Zero is a valid numeric score
        BigDecimal allZero = GradeApprovalCalculations.computeTotalScore(
                components,
                List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO),
                true);
        assertThat(allZero.toPlainString()).isEqualTo("0.00");

        // Null (blank) returns null when not requiring complete
        var withBlank = Arrays.asList(new BigDecimal("8"), null, new BigDecimal("6"), new BigDecimal("9"));
        assertThat(GradeApprovalCalculations.computeTotalScore(components, withBlank, false)).isNull();

        // Null (blank) throws when requiring complete
        assertThatThrownBy(() -> GradeApprovalCalculations.computeTotalScore(components, withBlank, true))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("trống");
    }

    @Test
    void rejectsOutOfRangeScoresAndInvalidComponents() {
        var components = standardFourComponents();
        assertThatThrownBy(() -> GradeApprovalCalculations.computeTotalScore(
                components, List.of(new BigDecimal("-0.1"), BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE), false))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> GradeApprovalCalculations.computeTotalScore(
                components, List.of(new BigDecimal("10.5"), BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE), false))
                .isInstanceOf(BusinessException.class);

        // Weight sum != 100
        assertThatThrownBy(() -> GradeApprovalCalculations.validateComponents(List.of(
                new GradeComponent("A", new BigDecimal("10"), new BigDecimal("60")),
                new GradeComponent("B", new BigDecimal("10"), new BigDecimal("30"))
        ))).isInstanceOf(BusinessException.class).hasMessageContaining("100%");

        // Duplicate name
        assertThatThrownBy(() -> GradeApprovalCalculations.validateComponents(List.of(
                new GradeComponent("A", new BigDecimal("10"), new BigDecimal("50")),
                new GradeComponent("a", new BigDecimal("10"), new BigDecimal("50"))
        ))).isInstanceOf(BusinessException.class).hasMessageContaining("trùng");
    }

    @Test
    void summarizesScoresWithAndWithoutPassThreshold() {
        var totals = Arrays.asList(
                new BigDecimal("9.00"),
                new BigDecimal("7.60"),
                new BigDecimal("5.50"),
                new BigDecimal("4.50"),
                new BigDecimal("3.00"),
                null
        );

        var withoutThreshold = GradeApprovalCalculations.summarizeScores(totals, null);
        assertThat(withoutThreshold.gradedCount()).isEqualTo(5);
        assertThat(withoutThreshold.excellentCount()).isEqualTo(1);
        assertThat(withoutThreshold.goodCount()).isEqualTo(1);
        assertThat(withoutThreshold.averageCount()).isEqualTo(1);
        assertThat(withoutThreshold.weakCount()).isEqualTo(1);
        assertThat(withoutThreshold.poorCount()).isEqualTo(1);
        assertThat(withoutThreshold.passedCount()).isNull();
        assertThat(withoutThreshold.failedCount()).isNull();
        assertThat(withoutThreshold.passRate()).isNull();

        var withThreshold = GradeApprovalCalculations.summarizeScores(totals, new BigDecimal("5.00"));
        assertThat(withThreshold.passedCount()).isEqualTo(3);
        assertThat(withThreshold.failedCount()).isEqualTo(2);
        assertThat(withThreshold.passRate().toPlainString()).isEqualTo("60.00");
    }
}
