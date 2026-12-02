package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;

import java.sql.SQLException;
import java.util.List;

public interface CourseClassStore {
    record Semester(long id, String code, String name, String schoolYear) {
        public Semester(long id, String code, String name) { this(id, code, name, code); }
    }

    record Faculty(long id, String code, String name) {
    }

    record Course(long id, String code, String name, int credits, Faculty faculty) {
    }

    record Teacher(long accountId, String fullName) {
    }

    record CourseClass(long id, String code, Semester semester, Course course, Teacher teacher, String status,
                       long siSo) {
    }

    record Draft(String code, Long semesterId, Long courseId) {
    }

    List<CourseClass> list(Long semesterId, Long courseId, Long facultyId, Long teacherId, String query,
                           Long assignedTeacherId) throws SQLException;

    CourseClass find(long id) throws SQLException;

    List<Teacher> listTeachers() throws SQLException;

    CourseClass create(Draft draft) throws SQLException, BusinessException, ConflictException;

    CourseClass update(long id, Draft draft) throws SQLException, BusinessException, ConflictException;

    CourseClass assignTeacher(long id, Long teacherId) throws SQLException, BusinessException;

    CourseClass changeStatus(long id, String status) throws SQLException, BusinessException;
}
