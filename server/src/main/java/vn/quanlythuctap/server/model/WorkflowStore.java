package vn.quanlythuctap.server.model;

import java.sql.SQLException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;

/** Persistence contract for round planning, eligibility review and intake workflow. */
public interface WorkflowStore extends InternshipStore {
    record DossierChange(String status,Long organisationId,Long managerId,Long instructorId,LocalDate endDate,boolean resetUnit,Long advisorId) {public DossierChange(String status,Long organisationId,Long managerId,Long instructorId,LocalDate endDate,boolean resetUnit){this(status,organisationId,managerId,instructorId,endDate,resetUnit,null);}}
    void applyChange(java.sql.Connection connection,long dossierId,DossierChange change)throws SQLException,BusinessException;
    WorkflowPipeline pipeline();
    DocumentRepository documents();
    default ManagedAccount activeActor(long id)throws SQLException,BusinessException {
        var account=byId(id);
        var actor=listManagedAccounts().stream().filter(a->a.id()==id&&a.status().equals("HOAT_DONG")).findFirst().orElseThrow(()->new BusinessException("Tài khoản không còn hoạt động."));
        if(account==null||!account.role().equals(actor.role()))throw new BusinessException("Vai trò hoặc phạm vi của tài khoản không còn hiệu lực.");
        return actor;
    }
    default void requireFacultyScope(long actorId,long faculty)throws SQLException,BusinessException {
        var actor=activeActor(actorId);
        if(java.util.Set.of("GIAO_VU","PHO_KHOA","TRUONG_KHOA").contains(actor.role())&&!java.util.Objects.equals(actor.facultyId(),faculty))throw new BusinessException("Ngoài phạm vi Khoa được phân công.");
    }
    default long scopedFaculty(long actorId,long requested)throws SQLException,BusinessException {
        var actor=activeActor(actorId);
        if(!java.util.Set.of("GIAO_VU","PHO_KHOA","TRUONG_KHOA").contains(actor.role()))return requested;
        if(actor.facultyId()==null||requested>0&&requested!=actor.facultyId())throw new BusinessException("Ngoài phạm vi Khoa được phân công.");
        return actor.facultyId();
    }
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
    record PublicDossierStatus(String roundName, String status, LocalDateTime submittedAt) {}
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
    record UnitContactSummary(long accountId, String fullName, String role) {}
    record UnitDecisionDraft(boolean accepted, String reason, Long managerAccountId, Long instructorAccountId,
                             LocalDate startDate, LocalDate endDate, String location, String rules) {}
    record VerificationDraft(boolean passed, String reason, String evidence,String result,LocalDate deadline,LocalDate taskDeadline) {
        public VerificationDraft(boolean passed,String reason,String evidence){this(passed,reason,evidence,passed?"DAT":"CAN_BO_SUNG",null,null);}
        public VerificationDraft(boolean passed,String reason,String evidence,String result,LocalDate deadline){this(passed,reason,evidence,result,deadline,null);}
        public String outcome(){return result==null||result.isBlank()?(passed?"DAT":"CAN_BO_SUNG"):result;}
    }
    record DossierVerification(long id, String domain, String result, String reason, String evidence,
                               String verifierName, LocalDateTime verifiedAt) {}
    record CreditThreshold(String major, int requiredCredits, String updatedBy, LocalDateTime updatedAt) {}
    record StudentCreditRecord(long studentId, String studentCode, String fullName, String major, String className,
                               Integer credits, Integer requiredCredits, String result, String verificationStatus,
                               String note, String enteredBy, LocalDateTime enteredAt,
                               String verifiedBy, LocalDateTime verifiedAt, int version) {}
    record CreditHistoryEntry(long id, long studentId, String action, Integer oldCredits, Integer newCredits,
                              String result, String verificationStatus, String note, String actorName,
                              LocalDateTime at) {}
    record HandoffNotification(long id, long recipientAccountId, String recipientRole, long senderAccountId,
                               String senderName, String targetType, long targetId, String action,
                               String title, String message, boolean read, LocalDateTime createdAt) {}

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
    Optional<PublicDossierStatus> findPublicDossierByStudentCode(String studentCode) throws SQLException;
    List<UserSummary> listAdvisors() throws SQLException;
    List<ManagedAccount> listManagedAccounts() throws SQLException;
    default Optional<ManagedAccount> findManagedAccountByUsername(String username) throws SQLException {
        if (username == null || username.isBlank()) return Optional.empty();
        return listManagedAccounts().stream().filter(a -> a.username().equals(username)).findFirst();
    }
    ManagedAccount createManagedAccount(AccountDraft draft) throws SQLException, BusinessException, ConflictException;
    ManagedAccount updateManagedAccount(long id, AccountDraft draft)
            throws SQLException, BusinessException, ConflictException;
    void resetPassword(long accountId, String passwordHash) throws SQLException, BusinessException;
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
    void reviewDossier(long actorAccountId, long dossierId, String comment)
            throws SQLException, BusinessException;
    void receiveDossier(long actorAccountId, long dossierId) throws SQLException, BusinessException;
    List<UnitContactSummary> listUnitContacts(long actorAccountId, long dossierId) throws SQLException, BusinessException;
    void decideByHostUnit(long actorAccountId, long dossierId, UnitDecisionDraft decision) throws SQLException, BusinessException;
    List<DossierVerification> listDossierVerifications(long actorAccountId, long dossierId) throws SQLException, BusinessException;
    void verifyDossier(long actorAccountId, long dossierId, String domain, VerificationDraft verification)
            throws SQLException, BusinessException;
    void supplementDossier(long actorAccountId, long dossierId, String position, String description, String evidence)
            throws SQLException, BusinessException;
    List<CreditThreshold> listCreditThresholds() throws SQLException;
    CreditThreshold saveCreditThreshold(long actorAccountId, String major, int requiredCredits)
            throws SQLException, BusinessException;
    List<StudentCreditRecord> listStudentCredits(String major, String className) throws SQLException;
    StudentCreditRecord saveStudentCredit(long actorAccountId, long studentId, Integer credits, String note)
            throws SQLException, BusinessException;
    StudentCreditRecord verifyStudentCredit(long actorAccountId, long studentId, boolean approved, String reason)
            throws SQLException, BusinessException;
    List<CreditHistoryEntry> listCreditHistory(long studentId) throws SQLException;
    List<HandoffNotification> listNotifications(long accountId) throws SQLException;
    void markNotificationsRead(long accountId, Long notificationId) throws SQLException;
}
