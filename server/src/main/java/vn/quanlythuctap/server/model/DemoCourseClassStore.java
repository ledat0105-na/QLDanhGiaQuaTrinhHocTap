package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.server.model.WorkflowStore.UserSummary;

import java.util.ArrayList;
import java.util.List;

public final class DemoCourseClassStore implements CourseClassStore {
    private final DemoAcademicCatalogStore catalog;
    private final WorkflowStore accounts;
    private final ArrayList<CourseClass> classes = new ArrayList<>();
    private long nextId = 1;

    public DemoCourseClassStore(DemoAcademicCatalogStore catalog, WorkflowStore accounts) {
        this.catalog = catalog;
        this.accounts = accounts;
        addSeed("CS101-2026-01", 1, 1, 11L);
        addSeed("CS101-2026-02", 1, 1, 16L);
        addSeed("KT101-2026-01", 1, 2, null);
    }

    @Override
    public synchronized List<CourseClass> list(Long semesterId, Long courseId, Long facultyId,
                                               Long teacherId, String query, Long assignedTeacherId) {
        String normalized = query == null ? null : query.trim().toLowerCase(java.util.Locale.ROOT);
        return classes.stream()
                .filter(item -> semesterId == null || item.semester().id() == semesterId)
                .filter(item -> courseId == null || item.course().id() == courseId)
                .filter(item -> facultyId == null || item.course().faculty().id() == facultyId)
                .filter(item -> assignedTeacherId == null
                        ? teacherId == null || item.teacher() != null && item.teacher().accountId() == teacherId
                        : item.teacher() != null && item.teacher().accountId() == assignedTeacherId)
                .filter(item -> normalized == null || item.code().toLowerCase(java.util.Locale.ROOT).contains(normalized)
                        || item.course().name().toLowerCase(java.util.Locale.ROOT).contains(normalized))
                .toList();
    }

    @Override
    public synchronized CourseClass find(long id) {
        return classes.stream().filter(item -> item.id() == id).findFirst().orElse(null);
    }

    @Override
    public List<Teacher> listTeachers() throws java.sql.SQLException {
        return accounts.listAdvisors().stream().map(DemoCourseClassStore::teacher).toList();
    }

    @Override
    public synchronized CourseClass create(Draft draft) throws BusinessException, ConflictException {
        unique(draft.code(), 0);
        Semester semester = semester(draft.semesterId());
        Course course = course(draft.courseId());
        CourseClass result = new CourseClass(nextId++, draft.code(), semester, course, null, "HOAT_DONG", 0);
        classes.add(result);
        catalog.adjustActiveClassCount(result.semester().id(), result.course().id(), 1);
        return result;
    }

    @Override
    public synchronized CourseClass update(long id, Draft draft)
            throws BusinessException, ConflictException {
        int index = index(id);
        if (index < 0) throw new BusinessException("Không tìm thấy lớp học phần.");
        unique(draft.code(), id);
        CourseClass old = classes.get(index);
        Semester semester = semester(draft.semesterId());
        Course course = course(draft.courseId());
        CourseClass result = new CourseClass(id, draft.code(), semester, course, old.teacher(), old.status(),
                old.siSo());
        if (old.status().equals("HOAT_DONG")) {
            catalog.adjustActiveClassCount(old.semester().id(), old.course().id(), -1);
            catalog.adjustActiveClassCount(semester.id(), course.id(), 1);
        }
        classes.set(index, result);
        return result;
    }

    @Override
    public synchronized CourseClass assignTeacher(long id, Long teacherId) throws BusinessException {
        int index = index(id);
        if (index < 0) throw new BusinessException("Không tìm thấy lớp học phần.");
        Teacher teacher = teacherId == null ? null : findTeacher(teacherId);
        if (teacherId != null && teacher == null)
            throw new BusinessException("Tài khoản không tồn tại, đã ngừng hoạt động hoặc không có vai trò giảng viên hướng dẫn.");
        CourseClass old = classes.get(index);
        CourseClass result = new CourseClass(old.id(), old.code(), old.semester(), old.course(), teacher,
                old.status(), old.siSo());
        classes.set(index, result);
        return result;
    }

    @Override
    public synchronized CourseClass changeStatus(long id, String status) throws BusinessException {
        int index = index(id);
        if (index < 0) throw new BusinessException("Không tìm thấy lớp học phần.");
        CourseClass old = classes.get(index);
        if (status.equals("HOAT_DONG") && !old.status().equals("HOAT_DONG"))
            requireActiveReferences(old.semester().id(), old.course().id());
        if (old.status().equals("HOAT_DONG") && !status.equals("HOAT_DONG"))
            catalog.adjustActiveClassCount(old.semester().id(), old.course().id(), -1);
        else if (!old.status().equals("HOAT_DONG") && status.equals("HOAT_DONG"))
            catalog.adjustActiveClassCount(old.semester().id(), old.course().id(), 1);
        CourseClass result = new CourseClass(old.id(), old.code(), old.semester(), old.course(), old.teacher(),
                status, old.siSo());
        classes.set(index, result);
        return result;
    }

    private void addSeed(String code, long semesterId, long courseId, Long teacherId) {
        try {
            CourseClass item = new CourseClass(nextId++, code, semester(semesterId), course(courseId),
                    teacherId == null ? null : findTeacher(teacherId), "HOAT_DONG", 0);
            classes.add(item);
            catalog.adjustActiveClassCount(semesterId, courseId, 1);
        } catch (BusinessException e) {
            throw new IllegalStateException("Không thể khởi tạo lớp học phần mẫu.", e);
        }
    }

    public synchronized void adjustStudentCount(long classId, int change) {
        int index = index(classId);
        if (index >= 0) {
            CourseClass old = classes.get(index);
            long count = old.siSo() + change;
            if (count < 0) throw new IllegalStateException("Sĩ số lớp không thể âm.");
            classes.set(index, new CourseClass(old.id(), old.code(), old.semester(), old.course(), old.teacher(),
                    old.status(), count));
        }
    }

    private Semester semester(Long id) throws BusinessException {
        if (id == null || id <= 0) throw new BusinessException("Học kỳ không tồn tại.");
        AcademicCatalogStore.Semester found = catalog.findSemester(id);
        if (found == null) throw new BusinessException("Học kỳ không tồn tại.");
        if (!found.status().equals("HOAT_DONG")) throw new BusinessException("Học kỳ đã ngừng hoạt động.");
        return new Semester(found.id(), found.code(), found.name(), found.schoolYear());
    }

    private Course course(Long id) throws BusinessException {
        if (id == null || id <= 0) throw new BusinessException("Học phần không tồn tại.");
        AcademicCatalogStore.Course found = catalog.findCourse(id);
        if (found == null) throw new BusinessException("Học phần không tồn tại.");
        if (!found.status().equals("HOAT_DONG")) throw new BusinessException("Học phần đã ngừng hoạt động.");
        AcademicCatalogStore.Faculty faculty = catalog.findFaculty(found.facultyId());
        if (faculty == null || !faculty.status().equals("HOAT_DONG"))
            throw new BusinessException("Khoa của học phần không tồn tại hoặc đã ngừng hoạt động.");
        return new Course(found.id(), found.code(), found.name(), found.credits(),
                new Faculty(faculty.id(), faculty.code(), faculty.name()));
    }

    private void requireActiveReferences(long semesterId, long courseId) throws BusinessException {
        semester(semesterId);
        course(courseId);
    }

    private Teacher findTeacher(long id) {
        try {
            return accounts.listAdvisors().stream().filter(item -> item.accountId() == id)
                    .map(DemoCourseClassStore::teacher).findFirst().orElse(null);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("Không thể đọc danh sách giảng viên demo.", e);
        }
    }

    private static Teacher teacher(UserSummary item) {
        return new Teacher(item.accountId(), item.fullName());
    }

    private void unique(String code, long exceptId) throws ConflictException {
        if (classes.stream().anyMatch(item -> item.id() != exceptId && item.code().equalsIgnoreCase(code)))
            throw new ConflictException("Mã lớp đã tồn tại.");
    }

    private int index(long id) {
        for (int i = 0; i < classes.size(); i++) if (classes.get(i).id() == id) return i;
        return -1;
    }
}
