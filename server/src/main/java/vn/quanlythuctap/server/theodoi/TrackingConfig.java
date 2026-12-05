package vn.quanlythuctap.server.theodoi;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import vn.quanlythuctap.server.model.WorkflowStore;

/** Cấu hình Spring độc lập cho phân hệ Theo dõi & Đánh giá (không sửa ThucTapApplication hay Store chung). */
@Configuration
public class TrackingConfig {
    @Bean
    TrackingStore trackingStore(Environment env, WorkflowStore workflowStore) {
        return switch (env.getRequiredProperty("internship.mode")) {
            case "demo" -> new DemoTrackingDao(workflowStore);
            case "mysql" -> new MysqlTrackingDao(
                    env.getRequiredProperty("internship.jdbc-url"),
                    env.getRequiredProperty("internship.jdbc-user"),
                    env.getRequiredProperty("internship.jdbc-password"));
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }

    public static TrackingStore create(
            String mode,
            WorkflowStore workflowStore,
            String jdbcUrl,
            String jdbcUser,
            String jdbcPassword
    ) {
        return switch (mode) {
            case "demo" -> new DemoTrackingDao(workflowStore);
            case "mysql" -> new MysqlTrackingDao(jdbcUrl, jdbcUser, jdbcPassword);
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }
}
