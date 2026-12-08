package vn.quanlythuctap.server;

import org.junit.jupiter.api.Test;
import vn.quanlythuctap.server.theodoi.TrackingPolicySmoke;

/**
 * Runs core end-to-end smoke suites under JUnit 5 so `gradlew test` verifies business flows
 * while legacy Gradle smoke task names remain preserved.
 */
class CoreSmokeJUnitTest {

    @Test
    void rmiSmokePasses() throws Exception {
        RmiSmoke.main(new String[]{"23899", "23900"});
    }

    @Test
    void trackingPolicySmokePasses() throws Exception {
        TrackingPolicySmoke.main(new String[0]);
    }

    @Test
    void documentSocketSmokePasses() throws Exception {
        DocumentSocketSmoke.main(new String[0]);
    }

    @Test
    void gradeSocketSmokePasses() throws Exception {
        GradeSocketSmoke.main(new String[0]);
    }

    @Test
    void unifiedSocketSmokePasses() throws Exception {
        UnifiedSocketSmoke.main(new String[0]);
    }

    @Test
    void academicSocketMigrationSmokePasses() throws Exception {
        AcademicSocketMigrationSmoke.main(new String[0]);
    }

    @Test
    void workflowSocketMigrationSmokePasses() throws Exception {
        WorkflowSocketMigrationSmoke.main(new String[0]);
    }

    @Test
    void step1And11CreditSmokePasses() throws Exception {
        Step1And11CreditEligibilitySmoke.main(new String[0]);
    }

    @Test
    void phase91AcceptanceSmokePasses() throws Exception {
        Phase91AcceptanceSmoke.main(new String[0]);
    }

    @Test
    void courseGradeSmokePasses() throws Exception {
        CourseGradeApiSmoke.main(new String[0]);
    }
}
