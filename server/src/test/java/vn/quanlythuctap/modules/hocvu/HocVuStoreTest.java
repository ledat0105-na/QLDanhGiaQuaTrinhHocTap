package vn.quanlythuctap.modules.hocvu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class HocVuStoreTest {
    private final HocVuStore store = new HocVuStore();

    @Test
    void createsRecordsAndPreventsDeletingReferencedRecords() {
        HocVuStore.SchoolUnit faculty = store.saveSchoolUnit(null,
            new HocVuStore.SchoolUnitInput("Khoa Công nghệ", "KHOA", "HOAT_DONG"));
        HocVuStore.Account account = store.saveAccount(null,
            new HocVuStore.AccountInput("sv001", "Nguyễn An", "an@example.com", "HOAT_DONG"));
        HocVuStore.Student student = store.saveStudent(null, new HocVuStore.StudentInput(
            account.id(), faculty.id(), "SV001", "CNTT1", "Công nghệ thông tin",
            LocalDate.of(2004, 1, 2), "DANG_HOC"));

        assertEquals(1, store.students().size());
        assertEquals(student.id(), store.students().get(0).id());
        assertEquals(409, assertThrows(ResponseStatusException.class,
            () -> store.deleteSchoolUnit(faculty.id())).getStatusCode().value());
        assertEquals(409, assertThrows(ResponseStatusException.class,
            () -> store.deleteAccount(account.id())).getStatusCode().value());

        store.deleteStudent(student.id());
        store.deleteAccount(account.id());
        store.deleteSchoolUnit(faculty.id());
        assertEquals(0, store.schoolUnits().size());
    }

    @Test
    void rejectsDuplicateLoginNamesAndInvalidRoleScopes() {
        HocVuStore.Account account = store.saveAccount(null,
            new HocVuStore.AccountInput("admin", "Quản trị", "admin@example.com", "HOAT_DONG"));

        assertEquals(409, assertThrows(ResponseStatusException.class, () -> store.saveAccount(null,
            new HocVuStore.AccountInput("ADMIN", "Người khác", "other@example.com", "HOAT_DONG")))
            .getStatusCode().value());
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> store.saveScopedRole(null,
            new HocVuStore.ScopedRoleInput(account.id(), null, null, "QUAN_TRI",
                LocalDate.now(), null))).getStatusCode().value());
    }

    @Test
    void requiresExistingReferencesAndUniqueStudentCodes() {
        HocVuStore.SchoolUnit faculty = store.saveSchoolUnit(null,
            new HocVuStore.SchoolUnitInput("Khoa Kinh tế", "KHOA", "HOAT_DONG"));
        HocVuStore.Account firstAccount = store.saveAccount(null,
            new HocVuStore.AccountInput("sv001", "Sinh viên 1", "sv1@example.com", "HOAT_DONG"));
        HocVuStore.Account secondAccount = store.saveAccount(null,
            new HocVuStore.AccountInput("sv002", "Sinh viên 2", "sv2@example.com", "HOAT_DONG"));
        store.saveStudent(null, new HocVuStore.StudentInput(firstAccount.id(), faculty.id(),
            "SV001", "KT1", "Kinh tế", LocalDate.of(2003, 5, 6), "DANG_HOC"));

        assertEquals(409, assertThrows(ResponseStatusException.class, () -> store.saveStudent(null,
            new HocVuStore.StudentInput(secondAccount.id(), faculty.id(), "sv001", "KT2", "Kinh tế",
                LocalDate.of(2003, 5, 6), "DANG_HOC"))).getStatusCode().value());
        assertEquals(404, assertThrows(ResponseStatusException.class, () -> store.saveScopedRole(null,
            new HocVuStore.ScopedRoleInput(999, faculty.id(), null, "GIAO_VU",
                LocalDate.now(), null))).getStatusCode().value());
    }
}
