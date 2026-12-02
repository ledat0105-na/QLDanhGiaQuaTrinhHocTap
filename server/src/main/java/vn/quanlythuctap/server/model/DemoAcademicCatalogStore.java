package vn.quanlythuctap.server.model;

import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class DemoAcademicCatalogStore implements AcademicCatalogStore {
    private final ArrayList<Semester> semesters = new ArrayList<>();
    private final ArrayList<Course> courses = new ArrayList<>();
    private final ArrayList<Faculty> faculties = new ArrayList<>();
    private final ArrayList<CampusUnit> otherUnits = new ArrayList<>();
    private final Map<Long, Integer> activeClassesBySemester = new HashMap<>();
    private final Map<Long, Integer> activeClassesByCourse = new HashMap<>();
    private long nextSemesterId = 1;
    private long nextCourseId = 1;
    private long nextFacultyId = 1;
    private long nextUnitId = 1000;

    public DemoAcademicCatalogStore() {
        LocalDate today = LocalDate.now();
        faculties.add(new Faculty(nextFacultyId++, "CNTT", "Khoa Công nghệ thông tin", "HOAT_DONG"));
        faculties.add(new Faculty(nextFacultyId++, "KINHTE", "Khoa Kinh tế", "HOAT_DONG"));
        faculties.add(new Faculty(nextFacultyId++, "DIENTU", "Khoa Điện - Điện tử", "HOAT_DONG"));
        otherUnits.add(new CampusUnit(nextUnitId++, "PDT", "Phòng Đào tạo", "PHONG_DAO_TAO", "HOAT_DONG"));
        otherUnits.add(new CampusUnit(nextUnitId++, "CTSV", "Phòng Công tác sinh viên", "PHONG_CTSV", "HOAT_DONG"));
        semesters.add(new Semester(nextSemesterId++, "HK1-2026", "Học kỳ 1", "2026-2027",
                today, today.plusMonths(5), "HOAT_DONG"));
        semesters.add(new Semester(nextSemesterId++, "HK2-2026", "Học kỳ 2", "2026-2027",
                today.plusMonths(6), today.plusMonths(11), "HOAT_DONG"));
        courses.add(new Course(nextCourseId++, "CS101", "Nhập môn Công nghệ thông tin", 3,
                1, faculties.get(0).name(), "HOAT_DONG"));
        courses.add(new Course(nextCourseId++, "KT101", "Kinh tế đại cương", 2,
                2, faculties.get(1).name(), "HOAT_DONG"));
    }

    @Override
    public synchronized List<Semester> listSemesters() {
        return List.copyOf(semesters);
    }

    @Override
    public synchronized Semester findSemester(long id) {
        return semester(id);
    }

    @Override
    public synchronized Semester createSemester(SemesterDraft draft) throws ConflictException {
        unique(semesters.stream().anyMatch(x -> x.code().equalsIgnoreCase(draft.code())), "Mã học kỳ đã tồn tại.");
        Semester result = new Semester(nextSemesterId++, draft.code(), draft.name(), draft.schoolYear(),
                draft.startDate(), draft.endDate(), "HOAT_DONG");
        semesters.add(result);
        return result;
    }

    @Override
    public synchronized Semester updateSemester(long id, SemesterDraft draft)
            throws BusinessException, ConflictException {
        int index = semesterIndex(id);
        if (index < 0) throw new BusinessException("Không tìm thấy học kỳ.");
        unique(semesters.stream().anyMatch(x -> x.id() != id && x.code().equalsIgnoreCase(draft.code())),
                "Mã học kỳ đã tồn tại.");
        Semester old = semesters.get(index);
        Semester result = new Semester(id, draft.code(), draft.name(), draft.schoolYear(),
                draft.startDate(), draft.endDate(), old.status());
        semesters.set(index, result);
        return result;
    }

    @Override
    public synchronized Semester changeSemesterStatus(long id, String status) throws BusinessException {
        int index = semesterIndex(id);
        if (index < 0) throw new BusinessException("Không tìm thấy học kỳ.");
        if (status.equals("NGUNG_HOAT_DONG") && activeClassesBySemester.getOrDefault(id, 0) > 0)
            throw new BusinessException("Không thể ngừng học kỳ vì vẫn còn lớp học phần đang hoạt động.");
        Semester old = semesters.get(index);
        Semester result = new Semester(id, old.code(), old.name(), old.schoolYear(),
                old.startDate(), old.endDate(), status);
        semesters.set(index, result);
        return result;
    }

    @Override
    public synchronized List<Course> listCourses() {
        return List.copyOf(courses);
    }

    @Override
    public synchronized Course findCourse(long id) {
        return course(id);
    }

    @Override
    public synchronized Course createCourse(CourseDraft draft)
            throws BusinessException, ConflictException {
        unique(courses.stream().anyMatch(x -> x.code().equalsIgnoreCase(draft.code())), "Mã học phần đã tồn tại.");
        Faculty faculty = activeFaculty(draft.facultyId());
        Course result = new Course(nextCourseId++, draft.code(), draft.name(), draft.credits(),
                faculty.id(), faculty.name(), "HOAT_DONG");
        courses.add(result);
        return result;
    }

    @Override
    public synchronized Course updateCourse(long id, CourseDraft draft)
            throws BusinessException, ConflictException {
        int index = courseIndex(id);
        if (index < 0) throw new BusinessException("Không tìm thấy học phần.");
        unique(courses.stream().anyMatch(x -> x.id() != id && x.code().equalsIgnoreCase(draft.code())),
                "Mã học phần đã tồn tại.");
        Faculty faculty = activeFaculty(draft.facultyId());
        Course old = courses.get(index);
        Course result = new Course(id, draft.code(), draft.name(), draft.credits(), faculty.id(),
                faculty.name(), old.status());
        courses.set(index, result);
        return result;
    }

    @Override
    public synchronized Course changeCourseStatus(long id, String status) throws BusinessException {
        int index = courseIndex(id);
        if (index < 0) throw new BusinessException("Không tìm thấy học phần.");
        if (status.equals("NGUNG_HOAT_DONG") && activeClassesByCourse.getOrDefault(id, 0) > 0)
            throw new BusinessException("Không thể ngừng học phần vì vẫn còn lớp học phần đang hoạt động.");
        Course old = courses.get(index);
        if (status.equals("HOAT_DONG")) activeFaculty(old.facultyId());
        Course result = new Course(id, old.code(), old.name(), old.credits(), old.facultyId(),
                old.facultyName(), status);
        courses.set(index, result);
        return result;
    }

    @Override
    public synchronized List<Faculty> listFaculties() {
        return List.copyOf(faculties);
    }

    @Override
    public synchronized Faculty findFaculty(long id) {
        return faculty(id);
    }

    @Override
    public synchronized Faculty createFaculty(FacultyDraft draft) throws ConflictException {
        unique(faculties.stream().anyMatch(x -> x.code().equalsIgnoreCase(draft.code())), "Mã khoa đã tồn tại.");
        Faculty result = new Faculty(nextFacultyId++, draft.code(), draft.name(), "HOAT_DONG");
        faculties.add(result);
        return result;
    }

    @Override
    public synchronized Faculty updateFaculty(long id, FacultyDraft draft)
            throws BusinessException, ConflictException {
        int index = facultyIndex(id);
        if (index < 0) throw new BusinessException("Không tìm thấy khoa.");
        unique(faculties.stream().anyMatch(x -> x.id() != id && x.code().equalsIgnoreCase(draft.code())),
                "Mã khoa đã tồn tại.");
        Faculty old = faculties.get(index);
        Faculty result = new Faculty(id, draft.code(), draft.name(), old.status());
        faculties.set(index, result);
        for (int i = 0; i < courses.size(); i++) {
            Course course = courses.get(i);
            if (course.facultyId() == id) courses.set(i, new Course(course.id(), course.code(), course.name(),
                    course.credits(), id, result.name(), course.status()));
        }
        return result;
    }

    @Override
    public synchronized Faculty changeFacultyStatus(long id, String status) throws BusinessException {
        int index = facultyIndex(id);
        if (index < 0) throw new BusinessException("Không tìm thấy khoa.");
        if (status.equals("NGUNG_HOAT_DONG") && courses.stream()
                .anyMatch(x -> x.facultyId() == id && x.status().equals("HOAT_DONG")))
            throw new BusinessException("Không thể ngừng khoa vì vẫn còn học phần đang hoạt động.");
        Faculty old = faculties.get(index);
        Faculty result = new Faculty(id, old.code(), old.name(), status);
        faculties.set(index, result);
        return result;
    }

    @Override public synchronized List<CampusUnit> listCampusUnits() {
        var result=new ArrayList<CampusUnit>();
        faculties.forEach(f->result.add(new CampusUnit(f.id(),f.code(),f.name(),"KHOA",f.status())));
        result.addAll(otherUnits); return List.copyOf(result);
    }

    @Override public synchronized CampusUnit createCampusUnit(CampusUnitDraft draft)
            throws BusinessException, ConflictException {
        if (draft.type().equals("KHOA")) {
            Faculty faculty=createFaculty(new FacultyDraft(draft.code(),draft.name()));
            return new CampusUnit(faculty.id(),faculty.code(),faculty.name(),"KHOA",faculty.status());
        }
        unique(otherUnits.stream().anyMatch(u->u.name().equalsIgnoreCase(draft.name())),"Tên đơn vị đã tồn tại.");
        CampusUnit unit=new CampusUnit(nextUnitId++,draft.code(),draft.name(),draft.type(),"HOAT_DONG");
        otherUnits.add(unit); return unit;
    }

    @Override public synchronized CampusUnit updateCampusUnit(long id, CampusUnitDraft draft)
            throws BusinessException, ConflictException {
        Faculty faculty=faculty(id);
        if (faculty!=null) {
            if (!draft.type().equals("KHOA")) throw new BusinessException("Không thể đổi loại khoa sau khi tạo; hãy ngừng hoạt động và tạo đơn vị mới.");
            Faculty changed=updateFaculty(id,new FacultyDraft(draft.code(),draft.name()));
            return new CampusUnit(changed.id(),changed.code(),changed.name(),"KHOA",changed.status());
        }
        for(int i=0;i<otherUnits.size();i++) if(otherUnits.get(i).id()==id) {
            unique(otherUnits.stream().anyMatch(u->u.id()!=id&&u.name().equalsIgnoreCase(draft.name())),"Tên đơn vị đã tồn tại.");
            CampusUnit old=otherUnits.get(i);
            if(draft.type().equals("KHOA")) throw new BusinessException("Không thể đổi loại đơn vị thành khoa; hãy tạo khoa mới.");
            CampusUnit changed=new CampusUnit(id,draft.code(),draft.name(),draft.type(),old.status());otherUnits.set(i,changed);return changed;
        }
        throw new BusinessException("Không tìm thấy đơn vị.");
    }

    @Override public synchronized CampusUnit changeCampusUnitStatus(long id, String status) throws BusinessException {
        Faculty faculty=faculty(id);
        if(faculty!=null) { Faculty changed=changeFacultyStatus(id,status);return new CampusUnit(id,changed.code(),changed.name(),"KHOA",changed.status()); }
        for(int i=0;i<otherUnits.size();i++) if(otherUnits.get(i).id()==id) {
            CampusUnit old=otherUnits.get(i);CampusUnit changed=new CampusUnit(id,old.code(),old.name(),old.type(),status);
            otherUnits.set(i,changed);return changed;
        }
        throw new BusinessException("Không tìm thấy đơn vị.");
    }

    private Semester semester(long id) {
        int i = semesterIndex(id);
        return i < 0 ? null : semesters.get(i);
    }

    private Course course(long id) {
        int i = courseIndex(id);
        return i < 0 ? null : courses.get(i);
    }

    private Faculty faculty(long id) {
        int i = facultyIndex(id);
        return i < 0 ? null : faculties.get(i);
    }

    private int semesterIndex(long id) {
        return index(semesters, id, Semester::id);
    }

    private int courseIndex(long id) {
        return index(courses, id, Course::id);
    }

    private int facultyIndex(long id) {
        return index(faculties, id, Faculty::id);
    }

    public synchronized void adjustActiveClassCount(long semesterId, long courseId, int change) {
        adjust(activeClassesBySemester, semesterId, change);
        adjust(activeClassesByCourse, courseId, change);
    }

    private static void adjust(Map<Long, Integer> counts, long id, int change) {
        int next = counts.getOrDefault(id, 0) + change;
        if (next <= 0) counts.remove(id);
        else counts.put(id, next);
    }

    private static <T> int index(List<T> values, long id, java.util.function.ToLongFunction<T> idOf) {
        for (int i = 0; i < values.size(); i++) if (idOf.applyAsLong(values.get(i)) == id) return i;
        return -1;
    }

    private Faculty activeFaculty(long id) throws BusinessException {
        Faculty faculty = faculty(id);
        if (faculty == null) throw new BusinessException("Khoa được chọn không tồn tại.");
        if (!faculty.status().equals("HOAT_DONG")) throw new BusinessException("Khoa được chọn đã ngừng hoạt động.");
        return faculty;
    }

    private static void unique(boolean duplicate, String message) throws ConflictException {
        if (duplicate) throw new ConflictException(message);
    }
}
