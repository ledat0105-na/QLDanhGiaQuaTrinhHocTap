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
}
