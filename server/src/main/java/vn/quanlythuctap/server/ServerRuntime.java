package vn.quanlythuctap.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.SQLException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import vn.quanlythuctap.api.SocketProtocol;
import vn.quanlythuctap.server.controller.*;
import vn.quanlythuctap.server.duyetcongbo.*;
import vn.quanlythuctap.server.model.*;
import vn.quanlythuctap.server.theodoi.*;

/** Pure Java dependency container assembling all stores, services, and unified Socket endpoints. */
public final class ServerRuntime {
    private static final Logger LOG = LoggerFactory.getLogger(ServerRuntime.class);

    public final ServerConfig config;
    public final ObjectMapper json;
    public final AcademicCatalogStore academicCatalogStore;
    public final WorkflowStore workflowStore;
    public final PublicContentStore publicContentStore;
    public final CourseClassStore courseClassStore;
    public final ClassRosterStore classRosterStore;
    public final CourseGradeRepository courseGradeRepository;
    public final CourseGradeService courseGradeService;
    public final DocumentRepository documentRepository;
    public final DocumentService documentService;
    public final GradeRepository gradeRepository;
    public final GradeService gradeService;
    public final TrackingStore trackingStore;
    public final GradeApprovalStore gradeApprovalStore;
    public final WorkflowProcessService workflowProcessService;
    public final WorkflowExtensions workflowExtensions;
    public final WorkflowEvidence workflowEvidence;
    public final InternshipController internshipController;
    public final SocketDispatcher dispatcher;

    public ServerRuntime(ServerConfig config) throws Exception {
        this(config, null);
    }

    public ServerRuntime(ServerConfig config, WorkflowStore customWorkflowStore) throws Exception {
        this.config = config;
        this.json = SocketProtocol.createMapper();
        boolean mysql = switch (config.mode()) {
            case "demo" -> false;
            case "mysql" -> true;
            default -> throw new IllegalArgumentException("INTERNSHIP_MODE phải là demo hoặc mysql.");
        };

        this.academicCatalogStore = mysql
                ? new MysqlAcademicCatalogStore(config.jdbcUrl(), config.jdbcUser(), config.jdbcPassword())
                : new DemoAcademicCatalogStore();

        this.workflowStore = customWorkflowStore != null ? customWorkflowStore
                : mysql
                ? new MysqlStore(config.jdbcUrl(), config.jdbcUser(), config.jdbcPassword())
                : new DemoStore(academicCatalogStore);

        if (mysql && workflowStore instanceof MysqlStore mysqlStore) {
            try {
                mysqlStore.checkConnection();
                LOG.info("MySQL đã kết nối thành công tại {}", config.jdbcUrl());
            } catch (SQLException error) {
                LOG.error("Không kết nối được MySQL tại {}. Server vẫn chạy để báo lỗi thân thiện cho Client.", config.jdbcUrl(), error);
            }
        }

        this.publicContentStore = mysql
                ? new MysqlPublicContentStore(config.jdbcUrl(), config.jdbcUser(), config.jdbcPassword())
                : new DemoPublicContentStore();

        this.courseClassStore = mysql
                ? new MysqlCourseClassStore(config.jdbcUrl(), config.jdbcUser(), config.jdbcPassword())
                : new DemoCourseClassStore((DemoAcademicCatalogStore) academicCatalogStore, workflowStore);

        this.classRosterStore = mysql
                ? new MysqlClassRosterStore(config.jdbcUrl(), config.jdbcUser(), config.jdbcPassword())
                : new DemoClassRosterStore((DemoCourseClassStore) courseClassStore, (DemoStore) workflowStore);

        this.courseGradeRepository = new CourseGradeRepository(json,
                mysql ? config.jdbcUrl() : null,
                mysql ? config.jdbcUser() : null,
                mysql ? config.jdbcPassword() : null);
        this.courseGradeService = new CourseGradeService(courseGradeRepository, courseClassStore, classRosterStore, workflowStore);

        this.documentRepository = workflowStore.documents();
        this.documentService = new DocumentService(workflowStore, documentRepository);

        this.gradeRepository = new GradeRepository(json,
                mysql ? config.jdbcUrl() : null,
                mysql ? config.jdbcUser() : null,
                mysql ? config.jdbcPassword() : null);
        this.gradeService = new GradeService(workflowStore, gradeRepository);

        this.trackingStore = mysql
                ? TrackingStores.mysql(config.jdbcUrl(), config.jdbcUser(), config.jdbcPassword())
                : TrackingStores.demo(workflowStore);

        this.gradeApprovalStore = mysql
                ? GradeApprovalStores.mysql(config.jdbcUrl(), config.jdbcUser(), config.jdbcPassword(),
                        courseClassStore, classRosterStore)
                : GradeApprovalStores.demo(academicCatalogStore, courseClassStore, classRosterStore, workflowStore);

        this.workflowProcessService = new WorkflowProcessService(workflowStore, documentRepository, trackingStore);
        this.workflowExtensions = new WorkflowExtensions(workflowStore, workflowProcessService);
        this.workflowEvidence = new WorkflowEvidence(workflowStore, workflowProcessService);
        this.internshipController = new InternshipController(workflowStore);

        List<Object> endpoints = List.of(
                new AuthApiController(internshipController),
                new WorkflowApiController(workflowStore, internshipController, courseGradeService),
                new WorkflowProcessController(workflowProcessService, internshipController, workflowExtensions),
                new WorkflowEvidenceController(workflowEvidence, internshipController),
                new DocumentApiController(documentService, internshipController),
                new PublicContentApiController(publicContentStore, internshipController),
                new AcademicCatalogController(academicCatalogStore, internshipController),
                new AcademicManagementController(workflowStore, academicCatalogStore, internshipController),
                new CourseClassController(courseClassStore, internshipController),
                new ClassRosterController(classRosterStore, courseClassStore, internshipController),
                new CourseGradeApiController(courseGradeService, courseClassStore, internshipController),
                new GradeApprovalController(gradeApprovalStore, internshipController),
                new TrackingApiController(trackingStore, internshipController)
        );

        this.dispatcher = new SocketDispatcher(
                config.mode(),
                json,
                internshipController,
                documentService,
                gradeService,
                endpoints
        );
    }
}
