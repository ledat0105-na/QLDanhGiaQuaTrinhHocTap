package vn.quanlythuctap.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.*;

@SpringBootApplication
public class ThucTapApplication {
    private static final Logger LOG=LoggerFactory.getLogger(ThucTapApplication.class);
    public static void main(String[] args) {
        SpringApplication.run(ThucTapApplication.class, args);
    }

    @Bean
    WorkflowStore store(Environment env,AcademicCatalogStore catalog) throws Exception {
        return switch (env.getRequiredProperty("internship.mode")) {
            case "demo" -> new DemoStore(catalog);
            case "mysql" -> new MysqlStore(env.getRequiredProperty("internship.jdbc-url"),
                    env.getRequiredProperty("internship.jdbc-user"), env.getRequiredProperty("internship.jdbc-password"));
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }

    @Bean
    PublicContentStore publicContentStore(Environment env) {
        return switch (env.getRequiredProperty("internship.mode")) {
            case "demo" -> new DemoPublicContentStore();
            case "mysql" -> new MysqlPublicContentStore(env.getRequiredProperty("internship.jdbc-url"),
                    env.getRequiredProperty("internship.jdbc-user"), env.getRequiredProperty("internship.jdbc-password"));
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }

    @Bean
    ApplicationRunner mysqlConnectivityProbe(Environment env, WorkflowStore store) {
        return args -> {
            String appEnv = env.getProperty("INTERNSHIP_ENV", env.getProperty("APP_ENV", "DEVELOPMENT"));
            String mode = env.getRequiredProperty("internship.mode");
            boolean sslEnabled = Boolean.parseBoolean(env.getProperty("server.ssl.enabled", "false"));
            String dbUrl = env.getProperty("internship.jdbc-url", "");
            String webType = env.getProperty("spring.main.web-application-type", "servlet");
            boolean httpRestEnabled = !"none".equalsIgnoreCase(webType == null ? "" : webType.trim());
            String guardModeRaw = env.getProperty("REST_HTTP_GUARD_MODE", env.getProperty("rest.http.guard.mode", ""));
            ProductionSafetyGuard.RestHttpGuardMode guardMode = guardModeRaw == null || guardModeRaw.isBlank()
                    ? ProductionSafetyGuard.RestHttpGuardMode.fromEnvironment()
                    : ProductionSafetyGuard.RestHttpGuardMode.parse(guardModeRaw);
            ProductionSafetyGuard.validate(appEnv, mode, sslEnabled, dbUrl, store, httpRestEnabled, guardMode);
            if (!mode.equals("mysql") || !(store instanceof MysqlStore mysql)) return;
            try {
                mysql.checkConnection();
                LOG.info("MySQL đã kết nối thành công.");
            } catch (java.sql.SQLException error) {
                LOG.error("Không kết nối được MySQL. Server vẫn chạy để hiển thị lỗi thân thiện; kiểm tra DB_URL, DB_USER, DB_PASSWORD và quyền trên database.", error);
            }
        };
    }

    @Bean
    AcademicCatalogStore academicCatalogStore(Environment env) {
        return switch (env.getRequiredProperty("internship.mode")) {
            case "demo" -> new DemoAcademicCatalogStore();
            case "mysql" -> new MysqlAcademicCatalogStore(env.getRequiredProperty("internship.jdbc-url"),
                    env.getRequiredProperty("internship.jdbc-user"), env.getRequiredProperty("internship.jdbc-password"));
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }

    @Bean
    CourseClassStore courseClassStore(Environment env, AcademicCatalogStore catalog, WorkflowStore workflow) {
        return switch (env.getRequiredProperty("internship.mode")) {
            case "demo" -> new DemoCourseClassStore((DemoAcademicCatalogStore) catalog, workflow);
            case "mysql" -> new MysqlCourseClassStore(env.getRequiredProperty("internship.jdbc-url"),
                    env.getRequiredProperty("internship.jdbc-user"), env.getRequiredProperty("internship.jdbc-password"));
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }

    @Bean
    ClassRosterStore classRosterStore(Environment env, CourseClassStore classes, WorkflowStore workflow) {
        return switch (env.getRequiredProperty("internship.mode")) {
            case "demo" -> new DemoClassRosterStore((DemoCourseClassStore) classes, (DemoStore) workflow);
            case "mysql" -> new MysqlClassRosterStore(env.getRequiredProperty("internship.jdbc-url"),
                    env.getRequiredProperty("internship.jdbc-user"), env.getRequiredProperty("internship.jdbc-password"));
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }

    @Bean
    CourseGradeRepository courseGradeRepository(Environment env, ObjectMapper json) {
        boolean mysql = env.getRequiredProperty("internship.mode").equals("mysql");
        return new CourseGradeRepository(json,
                mysql ? env.getRequiredProperty("internship.jdbc-url") : null,
                mysql ? env.getRequiredProperty("internship.jdbc-user") : null,
                mysql ? env.getRequiredProperty("internship.jdbc-password") : null);
    }

    @Bean
    CourseGradeService courseGradeService(CourseGradeRepository repository, CourseClassStore classes,
                                          ClassRosterStore roster, WorkflowStore workflow) {
        return new CourseGradeService(repository, classes, roster, workflow);
    }

    @Bean
    DocumentRepository documentRepository(WorkflowStore store) { return store.documents(); }

    @Bean
    DocumentService documentService(WorkflowStore store, DocumentRepository repository) {
        return new DocumentService(store, repository);
    }

    @Bean
    InternshipController internshipController(WorkflowStore store) {
        return new InternshipController(store);
    }

    @Bean(destroyMethod = "close")
    RmiEndpoint endpoint(InternshipController controller, Environment env) throws Exception {
        int registryPort = env.getRequiredProperty("internship.registry-port", Integer.class);
        int servicePort = env.getRequiredProperty("internship.service-port", Integer.class);
        var endpoint = new RmiEndpoint(controller, registryPort, servicePort);
        System.out.printf("RMI sẵn sàng tại 127.0.0.1:%d (dịch vụ %d)%n", registryPort, servicePort);
        return endpoint;
    }
}
