package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.server.model.CourseClassStore.CourseClass;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class DemoClassRosterStore implements ClassRosterStore {
    private record Student(long id, String code, String name, String studentClass, String major,
                           String studyStatus, boolean accountActive) {}

    private final CourseClassStore classes;
    private final DemoCourseClassStore demoClasses;
    private final Map<String, Student> studentsByCode = new HashMap<>();
    private final Map<Long, Student> studentsById = new HashMap<>();
    private final Map<Long, Map<Long, Enrollment>> enrollments = new HashMap<>();
    private long nextRegistrationId = 1;

    public DemoClassRosterStore(DemoCourseClassStore classes, DemoStore demoStore) {
        this.classes = classes;
        this.demoClasses = classes;
        for (DemoStore.ClassRosterStudent student : demoStore.classRosterStudents()) {
            addStudent(new Student(student.studentId(), student.code(), student.fullName(), student.studentClass(),
                    student.major(), student.studyStatus(), student.accountActive()));
        }
        seed(1, 1);
        seed(2, 3);
    }

    @Override
    public synchronized List<Enrollment> list(long classId, boolean includeWithdrawn) {
        return enrollments.getOrDefault(classId, Map.of()).values().stream()
                .filter(row -> includeWithdrawn || row.status().equals("DANG_HOC"))
                .toList();
    }

    @Override
    public synchronized List<Enrollment> listActiveRegistrations(long classId) {
        return list(classId, false);
    }

    @Override
    public synchronized List<Enrollment> addStudents(long classId, List<String> studentCodes)
            throws java.sql.SQLException, BusinessException, ConflictException {
        CourseClass courseClass = activeClass(classId);
        validateCodes(studentCodes);
        List<Student> batch = new ArrayList<>();
        Set<String> normalizedCodes = new HashSet<>();
        for (String code : studentCodes) {
            String normalized = code.trim().toUpperCase(Locale.ROOT);
            if (!normalizedCodes.add(normalized))
                throw new BusinessException("Danh sách có mã sinh viên bị lặp: " + code.trim() + ".");
            Student student = studentsByCode.get(normalized);
            validateStudent(student, code);
            Enrollment existing = enrollments.getOrDefault(classId, Map.of()).get(student.id());
            if (existing != null && existing.status().equals("DANG_HOC"))
                throw duplicateInClass(student.code());
            ensureNoCourseConflict(courseClass, student, classId);
            batch.add(student);
        }

        for (Student student : batch) {
            Map<Long, Enrollment> classEnrollments =
                    enrollments.computeIfAbsent(classId, ignored -> new HashMap<>());
            Enrollment old = classEnrollments.get(student.id());
            if (old == null) {
                classEnrollments.put(student.id(), enrollment(nextRegistrationId++, student, "DANG_HOC"));
                demoClasses.adjustStudentCount(classId, 1);
            } else {
                classEnrollments.put(student.id(), enrollment(old.registrationId(), student, "DANG_HOC"));
                demoClasses.adjustStudentCount(classId, 1);
            }
        }
        return list(classId, false);
    }

    @Override
    public synchronized Enrollment changeStatus(long classId, long studentId, String status)
            throws java.sql.SQLException, BusinessException, ConflictException {
        CourseClass courseClass = activeClass(classId);
        if (!status.equals("DANG_HOC") && !status.equals("DA_RUT"))
            throw new BusinessException("Trạng thái đăng ký không hợp lệ.");
        Enrollment old = enrollments.getOrDefault(classId, Map.of()).get(studentId);
        if (old == null) throw new BusinessException("Sinh viên chưa có đăng ký trong lớp.");
        if (status.equals("DANG_HOC")) {
            Student student = studentsById.get(studentId);
            validateStudent(student, old.studentCode());
            ensureNoCourseConflict(courseClass, student, classId);
        }
        if (!old.status().equals(status)) {
            enrollments.get(classId).put(studentId, enrollment(old.registrationId(),
                    studentsById.get(studentId), status));
            demoClasses.adjustStudentCount(classId, status.equals("DANG_HOC") ? 1 : -1);
        }
        return enrollments.get(classId).get(studentId);
    }

    private CourseClass activeClass(long classId) throws java.sql.SQLException, BusinessException {
        CourseClass found = classes.find(classId);
        if (found == null) throw new BusinessException("Không tìm thấy lớp học phần.");
        if (!found.status().equals("HOAT_DONG"))
            throw new BusinessException("Không thể thêm hoặc rút sinh viên vì lớp đã đóng.");
        return found;
    }

    private static void validateCodes(List<String> codes) throws BusinessException {
        if (codes == null || codes.isEmpty())
            throw new BusinessException("Danh sách mã sinh viên không được để trống.");
        for (String code : codes) {
            if (code == null || code.isBlank())
                throw new BusinessException("Mã sinh viên không được để trống.");
        }
    }

    private static void validateStudent(Student student, String code) throws BusinessException {
        if (student == null)
            throw new BusinessException("Không tìm thấy sinh viên có mã " + code.trim() + ".");
        if (!student.studyStatus().equals("DANG_HOC"))
            throw new BusinessException("Sinh viên " + student.code() + " không ở trạng thái đang học.");
        if (!student.accountActive())
            throw new BusinessException("Tài khoản của sinh viên " + student.code() + " đã ngừng hoạt động.");
    }

    private void ensureNoCourseConflict(CourseClass target, Student student, long targetClassId)
            throws java.sql.SQLException, ConflictException {
        for (Map.Entry<Long, Map<Long, Enrollment>> entry : enrollments.entrySet()) {
            if (entry.getKey() == targetClassId) continue;
            Enrollment enrollment = entry.getValue().get(student.id());
            CourseClass existingClass = classes.find(entry.getKey());
            if (enrollment != null && enrollment.status().equals("DANG_HOC") && existingClass != null
                    && existingClass.semester().id() == target.semester().id()
                    && existingClass.course().id() == target.course().id())
                throw duplicateCourseSemester(student.code());
        }
    }

    private void addStudent(Student student) {
        studentsByCode.put(student.code().toUpperCase(Locale.ROOT), student);
        studentsById.put(student.id(), student);
    }

    private void seed(long classId, long studentId) {
        Student student = studentsById.get(studentId);
        enrollments.computeIfAbsent(classId, ignored -> new HashMap<>())
                .put(studentId, enrollment(nextRegistrationId++, student, "DANG_HOC"));
        demoClasses.adjustStudentCount(classId, 1);
    }

    private static Enrollment enrollment(long registrationId, Student student, String status) {
        return new Enrollment(registrationId, student.id(), student.code(), student.name(),
                student.studentClass(), student.major(), status);
    }

    private static ConflictException duplicateInClass(String code) {
        return new ConflictException("Sinh viên " + code + " đã có đăng ký đang học trong lớp này.");
    }

    private static ConflictException duplicateCourseSemester(String code) {
        return new ConflictException("Sinh viên " + code
                + " đang học học phần này trong cùng học kỳ ở lớp khác.");
    }
}
