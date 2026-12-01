-- Run after csdl_quan_ly_thuc_tap_sv.sql. Requires SELECT/INSERT/UPDATE permissions.
USE quan_ly_thuc_tap;
CREATE TABLE IF NOT EXISTS hai_grade_state (
    id_dot BIGINT NOT NULL,
    id_gvhd BIGINT NOT NULL,
    payload JSON NOT NULL,
    PRIMARY KEY (id_dot, id_gvhd),
    FOREIGN KEY (id_dot) REFERENCES ke_hoach_va_dot_thuc_tap(id_dot),
    FOREIGN KEY (id_gvhd) REFERENCES tai_khoan(id_tai_khoan)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
