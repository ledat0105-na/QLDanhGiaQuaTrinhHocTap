package vn.quanlythuctap.server.duyetcongbo;

import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.ClassRosterStore;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.WorkflowStore;

/** Pure Java factory creating GradeApprovalStore without Spring configuration. */
public final class GradeApprovalStores {
    private GradeApprovalStores() {}

    public static GradeApprovalStore demo(AcademicCatalogStore catalogStore, CourseClassStore courseClassStore,
                                          ClassRosterStore classRosterStore, WorkflowStore workflowStore) {
        return new DemoGradeApprovalStore(catalogStore, courseClassStore, classRosterStore, workflowStore);
    }

    public static GradeApprovalStore mysql(String jdbcUrl, String jdbcUser, String jdbcPassword,
                                           CourseClassStore courseClassStore, ClassRosterStore classRosterStore) {
        return new MysqlGradeApprovalStore(jdbcUrl, jdbcUser, jdbcPassword, courseClassStore, classRosterStore);
    }
}
