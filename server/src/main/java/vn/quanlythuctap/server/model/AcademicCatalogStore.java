package vn.quanlythuctap.server.model;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;

public interface AcademicCatalogStore {
    record Semester(long id, String code, String name, String schoolYear, LocalDate startDate,
                    LocalDate endDate, String status) {}
    record SemesterDraft(String code, String name, String schoolYear, LocalDate startDate, LocalDate endDate) {}
    record Course(long id, String code, String name, int credits, long facultyId, String facultyName,
                  String status) {}
    record CourseDraft(String code, String name, Integer credits, long facultyId) {}
    record Faculty(long id, String code, String name, String status) {}
    record FacultyDraft(String code, String name) {}
    record CampusUnit(long id, String code, String name, String type, String status) {}
    record CampusUnitDraft(String code, String name, String type) {}

    List<Semester> listSemesters() throws SQLException;
    Semester findSemester(long id) throws SQLException;
    Semester createSemester(SemesterDraft draft) throws SQLException, ConflictException;
    Semester updateSemester(long id, SemesterDraft draft) throws SQLException, BusinessException, ConflictException;
    Semester changeSemesterStatus(long id, String status) throws SQLException, BusinessException;

    List<Course> listCourses() throws SQLException;
    Course findCourse(long id) throws SQLException;
    Course createCourse(CourseDraft draft) throws SQLException, BusinessException, ConflictException;
    Course updateCourse(long id, CourseDraft draft) throws SQLException, BusinessException, ConflictException;
    Course changeCourseStatus(long id, String status) throws SQLException, BusinessException;

    List<Faculty> listFaculties() throws SQLException;
    Faculty findFaculty(long id) throws SQLException;
    Faculty createFaculty(FacultyDraft draft) throws SQLException, ConflictException;
    Faculty updateFaculty(long id, FacultyDraft draft) throws SQLException, BusinessException, ConflictException;
    Faculty changeFacultyStatus(long id, String status) throws SQLException, BusinessException;

    List<CampusUnit> listCampusUnits() throws SQLException;
    CampusUnit createCampusUnit(CampusUnitDraft draft) throws SQLException, BusinessException, ConflictException;
    CampusUnit updateCampusUnit(long id, CampusUnitDraft draft) throws SQLException, BusinessException, ConflictException;
    CampusUnit changeCampusUnitStatus(long id, String status) throws SQLException, BusinessException;
}
