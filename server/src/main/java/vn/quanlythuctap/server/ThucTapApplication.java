package vn.quanlythuctap.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.MysqlStore;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.MysqlAcademicCatalogStore;

@SpringBootApplication
public class ThucTapApplication {
    public static void main(String[] args) {
        SpringApplication.run(ThucTapApplication.class, args);
    }

    @Bean WorkflowStore store(Environment env) throws Exception {
        return switch (env.getRequiredProperty("internship.mode")) {
            case "demo" -> new DemoStore();
            case "mysql" -> new MysqlStore(env.getRequiredProperty("internship.jdbc-url"),
                    env.getRequiredProperty("internship.jdbc-user"), env.getRequiredProperty("internship.jdbc-password"));
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }

    @Bean AcademicCatalogStore academicCatalogStore(Environment env) {
        return switch (env.getRequiredProperty("internship.mode")) {
            case "demo" -> new DemoAcademicCatalogStore();
            case "mysql" -> new MysqlAcademicCatalogStore(env.getRequiredProperty("internship.jdbc-url"),
                    env.getRequiredProperty("internship.jdbc-user"), env.getRequiredProperty("internship.jdbc-password"));
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };
    }

    @Bean InternshipController internshipController(WorkflowStore store) {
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
