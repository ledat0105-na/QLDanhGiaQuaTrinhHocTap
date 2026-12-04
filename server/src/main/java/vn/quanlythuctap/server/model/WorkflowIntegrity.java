package vn.quanlythuctap.server.model;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.Set;
import vn.quanlythuctap.api.BusinessException;

/** Shared guards used inside the dossier transaction by both persistence adapters. */
public final class WorkflowIntegrity {
    private WorkflowIntegrity() {}
    public static void editable(WorkflowPipeline.State state) throws BusinessException {
        if (!state.get("managerSummary").isBlank() || !state.get("confirmation").isBlank() || !state.get("finalChecklistFor").isBlank()
                || Set.of("CHO_DAO_TAO_GHI_NHAN","DA_CONG_NHAN","TAM_DUNG","DA_DUNG").contains(state.get("stage")))
            throw new BusinessException("Hồ sơ đã xác nhận hoặc tạm dừng. Cần được trả lại hoặc cho phép tiếp tục trước khi sửa minh chứng.");
    }
    public static void editableEvidence(WorkflowPipeline.State state, String role, String category) throws BusinessException {
        String stage = state.get("stage");
        if (!state.get("finalChecklistFor").isBlank()
                || Set.of("CHO_PHO_KHOA_KET_QUA", "CHO_KHOA_PHE_DUYET_KET_QUA", "CHO_DAO_TAO_GHI_NHAN", "DA_CONG_NHAN", "TAM_DUNG", "DA_DUNG").contains(stage)) {
            throw new BusinessException("Hồ sơ đã kiểm tra cuối kỳ, hoàn tất hoặc tạm dừng. Cần được trả lại hoặc cho phép tiếp tục trước khi sửa minh chứng.");
        }
        if ("SINH_VIEN".equals(role) && "BAO_CAO".equals(category)
                && Set.of("DANG_THUC_TAP", "CHO_DON_VI_XAC_NHAN", "GIAO_VU_KIEM_TRA_CUOI_KY", "CHO_BO_SUNG_CUOI_KY").contains(stage)) {
            return;
        }
        if ("DON_VI_THUC_TAP".equals(role) && "XAC_NHAN_DON_VI".equals(category)
                && "CHO_DON_VI_XAC_NHAN".equals(stage) && state.get("confirmation").isBlank()) {
            return;
        }
        editable(state);
    }
    public static String outline(WorkflowStore store,long dossier) throws SQLException,BusinessException {
        var version=store.documents().read(dossier).stream().filter(v->v.type().equals("DE_CUONG"))
                .max(Comparator.comparingInt(v->v.revision())).orElseThrow(()->new BusinessException("Thiếu đề cương."));
        var state=store.pipeline().read(WorkflowPipeline.dossier(dossier));
        if(!state.get("outlineInvalidatedAtRevision").isBlank()&&version.revision()<=Integer.parseInt(state.get("outlineInvalidatedAtRevision")))throw new BusinessException("Đề cương thuộc phân công cũ; cần phiên bản mới.");
        if(!version.status().equals("DA_KY"))throw new BusinessException("Đề cương mới nhất chưa đủ chữ ký.");
        return version.revision()+":"+version.contentHash();
    }
    public static void finalSnapshot(WorkflowStore store,long dossier,WorkflowPipeline.State state)
            throws SQLException,BusinessException {
        if(state.get("finalOutline").isBlank()||!state.get("finalOutline").equals(outline(store,dossier)))
            throw new BusinessException("Phiên bản đề cương đã thay đổi. Đơn vị và Giáo vụ phải xác nhận lại.");
    }
    public static void editable(WorkflowStore store,Connection c,long dossier)throws SQLException,BusinessException {
        editable(store.pipeline().read(c,WorkflowPipeline.dossier(dossier)));
    }
}
