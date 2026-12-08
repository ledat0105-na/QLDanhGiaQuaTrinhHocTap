package vn.quanlythuctap.server.report;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.WorkflowPipeline;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.WorkflowStore.DossierItem;
import vn.quanlythuctap.server.model.WorkflowStore.PlanRound;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Executive & Faculty Dashboard aggregation over socket 9443 ({@code EXECUTIVE_DASHBOARD}).
 * Strictly enforces role access and faculty scoping via {@link WorkflowStore}.
 */
public final class ExecutiveDashboardService {
    private static final Set<String> ALLOWED_ROLES = Set.of(
            "BAN_GIAM_HIEU", "TRUONG_KHOA", "PHO_KHOA", "GIAO_VU",
            "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI"
    );

    public record RoundMetric(long roundId, String roundName, String semester, String schoolYear,
                              int total, int inProgress, int completed, int pending) {}

    public record DashboardSnapshot(
            int totalDossiers,
            int pendingCount,
            int inProgressCount,
            int completedCount,
            int overdueCount,
            Map<String, Integer> byStage,
            List<RoundMetric> roundComparisons
    ) {}

    private final WorkflowStore store;

    public ExecutiveDashboardService(WorkflowStore store) {
        this.store = store;
    }

    public DashboardSnapshot build(Session actor) throws Exception {
        if (actor == null || !ALLOWED_ROLES.contains(actor.role())) {
            throw new BusinessException("Chỉ Ban Giám hiệu, Lãnh đạo Khoa hoặc Phòng Đào tạo mới được xem bảng điều khiển.");
        }
        List<DossierItem> dossiers = store.listWorkflowDossiers(actor.accountId());
        List<PlanRound> rounds = store.listPlanRounds(actor.accountId());

        Map<String, Integer> byStage = new LinkedHashMap<>();
        int pending = 0, inProgress = 0, completed = 0, overdue = 0;
        LocalDate today = LocalDate.now();

        for (DossierItem d : dossiers) {
            WorkflowPipeline.State st = store.pipeline().read(WorkflowPipeline.dossier(d.id()));
            String stStage = st.get("stage");
            String stage = (stStage != null && !stStage.isBlank()) ? stStage : (d.status() == null ? "KHAC" : d.status());
            byStage.merge(stage, 1, Integer::sum);

            if ("HOAN_THANH".equals(d.status())) completed++;
            else if ("DANG_THUC_TAP".equals(d.status())) inProgress++;
            else if (!"TU_CHOI".equals(d.status())) pending++;

            String deadlineStr = st.get("deadline");
            if (deadlineStr != null && !deadlineStr.isBlank()) {
                try {
                    if (LocalDate.parse(deadlineStr).isBefore(today) && !"HOAN_THANH".equals(d.status())) {
                        overdue++;
                    }
                } catch (Exception ignored) {}
            }
        }

        List<RoundMetric> comparisons = new ArrayList<>();
        for (PlanRound r : rounds) {
            int rTotal = 0, rInProg = 0, rDone = 0, rPend = 0;
            for (DossierItem d : dossiers) {
                if (d.roundId() != r.id()) continue;
                rTotal++;
                if ("HOAN_THANH".equals(d.status())) rDone++;
                else if ("DANG_THUC_TAP".equals(d.status())) rInProg++;
                else if (!"TU_CHOI".equals(d.status())) rPend++;
            }
            comparisons.add(new RoundMetric(r.id(), r.name(), r.semester(), r.schoolYear(), rTotal, rInProg, rDone, rPend));
        }

        return new DashboardSnapshot(dossiers.size(), pending, inProgress, completed, overdue,
                Map.copyOf(byStage), List.copyOf(comparisons));
    }
}
