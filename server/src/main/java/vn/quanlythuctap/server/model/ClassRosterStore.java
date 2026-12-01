package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;

import java.sql.SQLException;
import java.util.List;

public interface ClassRosterStore {
    record Enrollment(long registrationId, long studentId, String studentCode, String fullName,
                      String studentClass, String major, String status) {}

    List<Enrollment> list(long classId, boolean includeWithdrawn) throws SQLException;

    List<Enrollment> listActiveRegistrations(long classId) throws SQLException;

    List<Enrollment> addStudents(long classId, List<String> studentCodes)
            throws SQLException, BusinessException, ConflictException;

    Enrollment changeStatus(long classId, long studentId, String status)
            throws SQLException, BusinessException, ConflictException;
}
