package vn.quanlythuctap.server.model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.WorkflowPipeline.Command;
import vn.quanlythuctap.server.model.WorkflowStore.VerificationDraft;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkflowFlowAndRbacTest {
    private DemoStore store;
    private InternshipController controller;

    @BeforeEach
    void setUp() {
        store = new DemoStore();
        controller = new InternshipController(store);
    }

    @Test
    void blocksSubmissionWhenStudentNotTransferredOrCreditNotQualified() throws Exception {
        // Student 2 (demo02) is intentionally not transferred in DemoStore
        assertThatThrownBy(() -> WorkflowFlow.requireQualified(store, 2L))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("bàn giao");

        // Student 1 (demo01) is transferred & DAT
        assertThat(WorkflowFlow.qualified(store, 1L))
                .extracting(WorkflowStore.StudentSummary::studentId)
                .contains(1L)
                .doesNotContain(2L);
    }

    @Test
    void enforcesStateTransitionsAndIndependentTwoLevelVerification() throws Exception {
        // Student 1 submits -> GIAO_VU_VONG_1
        var state = WorkflowFlow.submitted(store, 1L, 1L, "Minh chứng đăng ký");
        assertThat(state.get("stage")).isEqualTo("GIAO_VU_VONG_1");

        // Clerk (demo_giaovu = 23) runs round 1 checklist -> CHO_XAC_MINH
        var round1 = new Command("KIEM_TRA_VONG_1", "Đủ hồ sơ vòng 1", "Đơn + minh chứng",
                "DAT", null, List.of("DON_DANG_KY", "MINH_CHUNG"), Map.of());
        var dossier = new WorkflowStore.DossierItem(100L, 1L, 1L, 1L, "Đợt 1", "SV20250001", "Sinh viên 1",
                1L, "Đơn vị 1", "Dev", "Mô tả", "CHO_DUYET", null, null, null);
        state = WorkflowFlow.clerk(store, state, 23L, dossier, 1L, round1);
        assertThat(state.get("stage")).isEqualTo("CHO_XAC_MINH");

        // Deputy PDT (25) cannot approve DAT before employee PDT (12) checks first
        var sAtVerify = state;
        assertThatThrownBy(() -> WorkflowFlow.verified(
                store, sAtVerify, 25L, 1L, 1L, "DAO_TAO",
                new VerificationDraft(true, "Duyệt tắt", "Minh chứng")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Nhân viên phải kiểm tra trước");

        // Employee PDT (12) verifies -> CHO_PHE_DUYET_PHONG -> Deputy PDT (25) approves -> DAT
        state = WorkflowFlow.verified(store, state, 12L, 1L, 1L, "DAO_TAO",
                new VerificationDraft(true, "Đạt học vụ", "Bảng điểm"));
        assertThat(state.get("stage")).isEqualTo("CHO_PHO_PHONG_DAO_TAO");
        assertThat(state.get("DAO_TAO")).isEqualTo("CHO_PHE_DUYET_PHONG");

        state = WorkflowFlow.verified(store, state, 25L, 1L, 1L, "DAO_TAO",
                new VerificationDraft(true, "Phó phòng duyệt đạt", "Xác nhận"));
        assertThat(state.get("DAO_TAO")).isEqualTo("DAT");

        // Employee CTSV (13) + Deputy CTSV (26) -> GIAO_VU_VONG_2
        state = WorkflowFlow.verified(store, state, 13L, 1L, 1L, "CTSV",
                new VerificationDraft(true, "Đạt CTSV", "Rèn luyện"));
        state = WorkflowFlow.verified(store, state, 26L, 1L, 1L, "CTSV",
                new VerificationDraft(true, "Phó phòng CTSV duyệt", "Xác nhận"));
        assertThat(state.get("CTSV")).isEqualTo("DAT");
        assertThat(state.get("stage")).isEqualTo("GIAO_VU_VONG_2");
    }

    @Test
    void enforcesSupplementDeadlineAndRoleRbac() throws Exception {
        var studentSession = controller.login("demo01", "Demo@12345".toCharArray());
        var pdtSession = controller.login("demo_pdt", "Demo@12345".toCharArray());
        var headSession = controller.login("demo_truongkhoa", "Demo@12345".toCharArray());

        // Non-student cannot submit dossier
        assertThatThrownBy(() -> controller.submit(pdtSession.token(), 1, 1, "Dev", "Test"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("sinh viên");

        // Student submits, then cannot self-approve
        controller.submit(studentSession.token(), 1, 1, "Dev", "Test");
        long dossierId = controller.dossiers(studentSession.token())[0].id();
        assertThatThrownBy(() -> controller.decide(studentSession.token(), dossierId, true, ""))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Trưởng khoa");

        // Head cannot reject without reason
        assertThatThrownBy(() -> controller.decide(headSession.token(), dossierId, false, "   "))
                .isInstanceOf(BusinessException.class);

        // Past supplement deadline rejected
        var submitted = WorkflowFlow.submitted(store, 1L, 1L, "MC");
        var dossier = new WorkflowStore.DossierItem(dossierId, 1L, 1L, 1L, "Đợt 1", "SV20250001", "SV 1",
                1L, "Đơn vị 1", "Dev", "Mô tả", "CHO_DUYET", null, null, null);
        var checking = WorkflowFlow.clerk(store, submitted, 23L, dossier, 1L,
                new Command("KIEM_TRA_VONG_1", "OK", "MC", "DAT", null, List.of("DON_DANG_KY", "MINH_CHUNG"), Map.of()));
        assertThatThrownBy(() -> WorkflowFlow.verified(store, checking, 12L, 1L, 1L, "DAO_TAO",
                new VerificationDraft(false, "Thiếu giấy", "MC", "CAN_BO_SUNG", LocalDate.now().minusDays(1))))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("hạn bổ sung");
    }
}
