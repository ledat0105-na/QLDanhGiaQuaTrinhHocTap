package vn.quanlythuctap.api;

import java.io.Serializable;
import java.rmi.Remote;
import java.rmi.RemoteException;

public interface InternshipRemote extends Remote {
    String NAME = "QuanLyThucTap";

    Session login(String username, char[] password) throws RemoteException, BusinessException;
    void logout(String token) throws RemoteException;
    Round[] rounds(String token) throws RemoteException, BusinessException;
    Organisation[] organisations(String token) throws RemoteException, BusinessException;
    Dossier[] dossiers(String token) throws RemoteException, BusinessException;
    void submit(String token, long roundId, long organisationId, String position, String description)
            throws RemoteException, BusinessException;
    void decide(String token, long dossierId, boolean approve, String reason)
            throws RemoteException, BusinessException;
    PlanRound[] planRounds(String token) throws RemoteException, BusinessException;
    DepartmentSummary[] departments(String token) throws RemoteException, BusinessException;
    StudentSummary[] students(String token, long departmentId) throws RemoteException, BusinessException;
    EligibilityResult[] eligibility(String token, long roundId) throws RemoteException, BusinessException;
    PlanRound createPlanRound(String token, RoundDraft draft) throws RemoteException, BusinessException;
    PlanRound changePlanRoundStatus(String token, long roundId, String status)
            throws RemoteException, BusinessException;
    EligibilityResult saveEligibility(String token, long roundId, EligibilityDraft draft)
            throws RemoteException, BusinessException;

    @com.fasterxml.jackson.annotation.JsonIgnoreProperties(ignoreUnknown = true)
    record Session(String token, long accountId, String name, String role, boolean student, boolean facultyHead)
            implements Serializable {}
    record Round(long id, String name, String eligibility) implements Serializable {
        @Override public String toString() { return name + " (" + eligibility + ")"; }
    }
    record Organisation(long id, String name) implements Serializable {
        @Override public String toString() { return name; }
    }
    record Dossier(long id, String student, String round, String organisation, String position,
                   String description, String status) implements Serializable {}
    record PlanRound(long id, long departmentId, String name, String semester, String schoolYear,
                     String startDate, String endDate, String opensAt, String closesAt,
                     String reportAt, String proposal, String status) implements Serializable {
        @Override public String toString() { return name + " — " + status; }
    }
    record RoundDraft(long departmentId, String name, String semester, String schoolYear,
                      String startDate, String endDate, String opensAt, String closesAt,
                      String reportAt, String proposal) implements Serializable {}
    record DepartmentSummary(long id, String name) implements Serializable {
        @Override public String toString() { return name; }
    }
    record StudentSummary(long studentId, long accountId, long departmentId, String username,
                          String fullName, String studentCode, String studyStatus) implements Serializable {
        @Override public String toString() { return studentCode + " — " + fullName; }
    }
    record CriterionDraft(String name, String threshold, String comparedValue, String evidence,
                          boolean passed) implements Serializable {}
    record EligibilityDraft(long studentId, boolean eligible, String reason,
                            CriterionDraft[] criteria) implements Serializable {
        public EligibilityDraft {
            criteria = criteria == null ? new CriterionDraft[0] : criteria.clone();
        }
        @Override public CriterionDraft[] criteria() { return criteria.clone(); }
    }
    record Criterion(long id, String name, String threshold, String comparedValue, String evidence,
                     boolean passed, String checkedAt) implements Serializable {}
    record EligibilityResult(long id, long roundId, long studentId, String studentCode, String fullName,
                             String conclusion, String reason, String checkedAt,
                             Criterion[] criteria) implements Serializable {
        public EligibilityResult {
            criteria = criteria == null ? new Criterion[0] : criteria.clone();
        }
        @Override public Criterion[] criteria() { return criteria.clone(); }
    }
}
