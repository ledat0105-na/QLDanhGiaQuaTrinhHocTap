package vn.quanlythuctap.server.duyetcongbo;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.duyetcongbo.GradeApprovalStore.GradeComponent;

/** Quy tắc tính điểm và thống kê dùng chung cho Demo và MySQL (TRA-01, TRA-02, TRA-03). */
final class GradeApprovalCalculations {
    static final BigDecimal HUNDRED = new BigDecimal("100.00");
    static final BigDecimal TEN = BigDecimal.TEN;
    static final BigDecimal EIGHT_FIVE = new BigDecimal("8.50");
    static final BigDecimal SEVEN = new BigDecimal("7.00");
    static final BigDecimal FIVE_FIVE = new BigDecimal("5.50");
    static final BigDecimal FOUR = new BigDecimal("4.00");

    record ScoreDistribution(
            int gradedCount, BigDecimal averageScore, BigDecimal minScore, BigDecimal maxScore,
            int excellentCount, int goodCount, int averageCount, int weakCount, int poorCount,
            Integer passedCount, Integer failedCount, BigDecimal passRate) {}

    private GradeApprovalCalculations() {}

    static void validateComponents(List<GradeComponent> components) throws BusinessException {
        if (components == null || components.isEmpty() || components.size() > 25) {
            throw new BusinessException("Cơ cấu điểm cần từ 1 đến 25 thành phần đánh giá.");
        }
        Set<String> names = new HashSet<>();
        BigDecimal totalWeight = BigDecimal.ZERO;
        for (GradeComponent c : components) {
            if (c == null || c.name() == null || c.name().isBlank()) {
                throw new BusinessException("Mỗi thành phần đánh giá phải có tên.");
            }
            if (!names.add(c.name().trim().toLowerCase(java.util.Locale.ROOT))) {
                throw new BusinessException("Tên thành phần đánh giá bị trùng: " + c.name().trim());
            }
            if (c.maxScore() == null || c.maxScore().compareTo(BigDecimal.ZERO) <= 0
                    || c.maxScore().compareTo(HUNDRED) > 0) {
                throw new BusinessException("Điểm tối đa của '" + c.name().trim() + "' phải lớn hơn 0 và không quá 100.");
            }
            if (c.weight() == null || c.weight().compareTo(BigDecimal.ZERO) <= 0
                    || c.weight().compareTo(HUNDRED) > 0) {
                throw new BusinessException("Trọng số của '" + c.name().trim() + "' phải lớn hơn 0 và không quá 100%.");
            }
            totalWeight = totalWeight.add(c.weight().setScale(2, RoundingMode.HALF_UP));
        }
        if (totalWeight.compareTo(HUNDRED) != 0) {
            throw new BusinessException("Tổng trọng số các thành phần đánh giá phải bằng đúng 100% (hiện tại: " + totalWeight + "%).");
        }
    }

    /**
     * Tính điểm tổng kết thang 10 làm tròn 2 chữ số (ví dụ 8, 7, 6, 9 với trọng số 10/20/30/40 = 7.60).
     * Phân biệt rõ null (chưa nhập) với 0 (điểm 0 hợp lệ); trả về null nếu thiếu bất kỳ thành phần nào.
     */
    static BigDecimal computeTotalScore(List<GradeComponent> components, List<BigDecimal> scores, boolean requireComplete)
            throws BusinessException {
        if (scores == null || scores.size() != components.size()) {
            throw new BusinessException("Số lượng điểm thành phần không khớp cơ cấu điểm của lớp.");
        }
        for (int i = 0; i < components.size(); i++) {
            GradeComponent c = components.get(i);
            BigDecimal val = scores.get(i);
            if (val == null) {
                if (requireComplete) {
                    throw new BusinessException("Còn ô điểm trống ở thành phần '" + c.name() + "' (không tự đổi ô trống thành 0).");
                }
                continue;
            }
            if (val.compareTo(BigDecimal.ZERO) < 0 || val.compareTo(c.maxScore()) > 0) {
                throw new BusinessException("Điểm thành phần '" + c.name() + "' phải nằm trong khoảng 0 đến " + c.maxScore() + ".");
            }
        }
        if (scores.stream().anyMatch(Objects::isNull)) return null;
        BigDecimal weighted = BigDecimal.ZERO;
        for (int i = 0; i < components.size(); i++) {
            GradeComponent c = components.get(i);
            BigDecimal normalizedTen = scores.get(i).multiply(TEN).divide(c.maxScore(), 10, RoundingMode.HALF_UP);
            weighted = weighted.add(normalizedTen.multiply(c.weight()).divide(HUNDRED, 10, RoundingMode.HALF_UP));
        }
        return weighted.setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Thống kê phổ điểm và chỉ tính tỷ lệ đạt khi có ngưỡng passThreshold (TRA-03).
     */
    static ScoreDistribution summarizeScores(List<BigDecimal> totals, BigDecimal passThreshold) {
        int graded = 0;
        BigDecimal sum = BigDecimal.ZERO;
        BigDecimal min = null;
        BigDecimal max = null;
        int excellent = 0, good = 0, average = 0, weak = 0, poor = 0;
        int passed = 0, failed = 0;

        for (BigDecimal score : totals) {
            if (score == null) continue;
            graded++;
            sum = sum.add(score);
            if (min == null || score.compareTo(min) < 0) min = score;
            if (max == null || score.compareTo(max) > 0) max = score;

            if (score.compareTo(EIGHT_FIVE) >= 0) excellent++;
            else if (score.compareTo(SEVEN) >= 0) good++;
            else if (score.compareTo(FIVE_FIVE) >= 0) average++;
            else if (score.compareTo(FOUR) >= 0) weak++;
            else poor++;

            if (passThreshold != null) {
                if (score.compareTo(passThreshold) >= 0) passed++;
                else failed++;
            }
        }
        BigDecimal avg = graded == 0 ? null : sum.divide(BigDecimal.valueOf(graded), 2, RoundingMode.HALF_UP);
        Integer passedOut = passThreshold == null ? null : passed;
        Integer failedOut = passThreshold == null ? null : failed;
        BigDecimal passRate = (passThreshold == null || graded == 0) ? null
                : BigDecimal.valueOf(passed).multiply(HUNDRED)
                        .divide(BigDecimal.valueOf(graded), 2, RoundingMode.HALF_UP);

        return new ScoreDistribution(graded, avg, min, max, excellent, good, average, weak, poor,
                passedOut, failedOut, passRate);
    }
}
