package vn.quanlythuctap.server.duyetcongbo;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.ClassRosterStore;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.WorkflowStore;

/** Cấu hình Spring độc lập cho phân hệ Duyệt & Công bố (TRA-01..03), không sửa ThucTapApplication. */
@Configuration
public class GradeApprovalConfig {
    @Bean
    GradeApprovalStore gradeApprovalStore(Environment env, AcademicCatalogStore catalogStore,
                                          CourseClassStore courseClassStore, ClassRosterStore classRosterStore,
                                          WorkflowStore workflowStore) {
        return switch (env.getRequiredProperty("internship.mode")) {
            case "demo" -> new DemoGradeApprovalStore(catalogStore, courseClassStore, classRosterStore, workflowStore);
            case "mysql" -> new MysqlGradeApprovalStore(
                    env.getRequiredProperty("internship.jdbc-url"),
                    env.getRequiredProperty("internship.jdbc-user"),
                    env.getRequiredProperty("internship.jdbc-password"),
                    courseClassStore, classRosterStore);
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }
}
