package vn.quanlythuctap.server.model;

import java.sql.SQLException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;

/** Persistence contract for round planning, eligibility review and intake workflow. */
public interface WorkflowStore extends InternshipStore {
    record PlanRound(long id, long departmentId, String name, String semester, String schoolYear,
                     LocalDate startDate, LocalDate endDate, LocalDateTime opensAt, LocalDateTime closesAt,
                     LocalDateTime reportAt, String proposal, String status) {}
    record RoundDraft(long departmentId, String name, String semester, String schoolYear,
                      LocalDate startDate, LocalDate endDate, LocalDateTime opensAt,
                      LocalDateTime closesAt, LocalDateTime reportAt, String proposal) {}
    record StudentSummary(long studentId, long accountId, long departmentId, String username,
                          String fullName, String studentCode, String studyStatus) {}
    record DepartmentSummary(long id, String name) {}
    record CriterionDraft(String name, String threshold, String comparedValue, String evidence, boolean passed) {}
    record Criterion(long id, String name, String threshold, String comparedValue,
                     String evidence, boolean passed, LocalDateTime checkedAt) {}
    record EligibilityDraft(long studentId, boolean eligible, String reason, List<CriterionDraft> criteria) {}
    record EligibilityResult(long id, long roundId, long studentId, String studentCode, String fullName,
                             String conclusion, String reason, LocalDateTime checkedAt, List<Criterion> criteria) {}
    record DossierItem(long id, long roundId, long studentId, long studentAccountId, String studentName,
                       String studentCode, String roundName, Long organisationId, String organisationName,
                       String position, String description, String status, Long advisorAccountId,
                       String advisorName, LocalDateTime submittedAt) {}
    record UserSummary(long accountId, String fullName, String role) {}
    record PublishedGrade(long id, String semester, String schoolYear, String roundName,
                          BigDecimal score, String conclusion, String comments, LocalDateTime publishedAt) {}
    record ManagedAccount(long id, String username, String fullName, String email, String role,
                          String status, Long facultyId, Long internshipUnitId) {}
    record AccountDraft(String username, String password, String fullName, String email, String role,
                        Long facultyId, Long internshipUnitId, String status) {}
    record StudentProfile(long id, long accountId, String username, String fullName, String email,
                          String studentCode, long facultyId, String facultyName, String className,
                          String major, LocalDate birthDate, String studyStatus, String accountStatus) {}
    record StudentDraft(String username, String password, String fullName, String email,
                        String studentCode, long facultyId, String className, String major,
                        LocalDate birthDate, String studyStatus) {}
    record ManagedOrganisation(long id, String name, String address, String representative, String phone, String status) {}
    record OrganisationDraft(String name, String address, String representative, String phone) {}

    List<PlanRound> listPlanRounds(long accountId) throws SQLException;
    List<PublishedGrade> listPublishedGrades(long studentAccountId) throws SQLException;
    PlanRound createPlanRound(long actorAccountId, RoundDraft draft) throws SQLException, BusinessException;
    PlanRound changePlanRoundStatus(long actorAccountId, long roundId, String status)
            throws SQLException, BusinessException;
    List<StudentSummary> listStudents(long departmentId) throws SQLException;
    List<DepartmentSummary> listDepartments() throws SQLException;
    List<EligibilityResult> listEligibility(long roundId) throws SQLException;
    EligibilityResult saveEligibility(long actorAccountId, long roundId, EligibilityDraft draft)
            throws SQLException, BusinessException;
    List<DossierItem> listWorkflowDossiers(long accountId) throws SQLException;
    List<UserSummary> listAdvisors() throws SQLException;
    List<ManagedAccount> listManagedAccounts() throws SQLException;
    ManagedAccount createManagedAccount(AccountDraft draft) throws SQLException, BusinessException, ConflictException;
    ManagedAccount updateManagedAccount(long id, AccountDraft draft)
            throws SQLException, BusinessException, ConflictException;
    List<StudentProfile> listStudentProfiles(String search, Long facultyId) throws SQLException;
    StudentProfile createStudentProfile(StudentDraft draft) throws SQLException, BusinessException, ConflictException;
    StudentProfile updateStudentProfile(long id, StudentDraft draft)
            throws SQLException, BusinessException, ConflictException;
    List<ManagedOrganisation> listManagedOrganisations() throws SQLException;
    ManagedOrganisation createManagedOrganisation(OrganisationDraft draft) throws SQLException, ConflictException;
    ManagedOrganisation updateManagedOrganisation(long id, OrganisationDraft draft)
            throws SQLException, BusinessException, ConflictException;
    ManagedOrganisation changeManagedOrganisationStatus(long id, String status) throws SQLException, BusinessException;
    void assignAdvisor(long actorAccountId, long dossierId, long advisorAccountId)
            throws SQLException, BusinessException;
    void assignOrganisation(long actorAccountId, long dossierId, long organisationId)
            throws SQLException, BusinessException;
    void receiveDossier(long actorAccountId, long dossierId) throws SQLException, BusinessException;
}
