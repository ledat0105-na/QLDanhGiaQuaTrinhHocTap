-- Đã thay thế bởi db/migration (Flyway); giữ lại để tham khảo, không xóa.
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

-- Bang diem hoc phan (HAI-01..03, TRA-01..03), chay sau lop_hoc_phan.sql.
CREATE TABLE IF NOT EXISTS bang_diem_hoc_phan (
    id_lop_hoc_phan BIGINT NOT NULL,
    phien_ban BIGINT NOT NULL DEFAULT 0,
    trang_thai VARCHAR(20) NOT NULL DEFAULT 'NHAP',
    payload MEDIUMTEXT NOT NULL,
    nguoi_cap_nhat BIGINT NOT NULL,
    cap_nhat_luc TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    cong_bo_luc TIMESTAMP NULL,
    PRIMARY KEY (id_lop_hoc_phan),
    CONSTRAINT fk_bang_diem_lop FOREIGN KEY (id_lop_hoc_phan)
        REFERENCES lop_hoc_phan(id_lop_hoc_phan) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT ck_bang_diem_trang_thai CHECK (trang_thai IN
        ('NHAP','CHO_DUYET','TRA_LAI','DA_DUYET','DA_CONG_BO',
         'DIEU_CHINH_NHAP','TRA_LAI_DIEU_CHINH','CHO_DUYET_DIEU_CHINH','DA_DUYET_DIEU_CHINH'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Update the state check on databases where the earlier version already exists.
SET @drop_grade_state_check = IF(
    EXISTS (SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
            WHERE CONSTRAINT_SCHEMA = DATABASE() AND TABLE_NAME = 'bang_diem_hoc_phan'
              AND CONSTRAINT_NAME = 'ck_bang_diem_trang_thai'),
    'ALTER TABLE bang_diem_hoc_phan DROP CHECK ck_bang_diem_trang_thai',
    'SELECT 1'
);
PREPARE drop_grade_state_check_stmt FROM @drop_grade_state_check;
EXECUTE drop_grade_state_check_stmt;
DEALLOCATE PREPARE drop_grade_state_check_stmt;
ALTER TABLE bang_diem_hoc_phan ADD CONSTRAINT ck_bang_diem_trang_thai CHECK (trang_thai IN
    ('NHAP','CHO_DUYET','TRA_LAI','DA_DUYET','DA_CONG_BO',
     'DIEU_CHINH_NHAP','TRA_LAI_DIEU_CHINH','CHO_DUYET_DIEU_CHINH','DA_DUYET_DIEU_CHINH'));

CREATE TABLE IF NOT EXISTS lich_su_bang_diem_hoc_phan (
    id_lich_su BIGINT NOT NULL AUTO_INCREMENT,
    id_lop_hoc_phan BIGINT NOT NULL,
    phien_ban BIGINT NOT NULL,
    hanh_dong VARCHAR(40) NOT NULL,
    id_nguoi_thuc_hien BIGINT NOT NULL,
    thoi_gian TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    du_lieu_json MEDIUMTEXT NOT NULL,
    PRIMARY KEY (id_lich_su),
    KEY ix_lich_su_bang_diem_lop (id_lop_hoc_phan,phien_ban),
    CONSTRAINT fk_lich_su_bang_diem_lop FOREIGN KEY (id_lop_hoc_phan)
        REFERENCES lop_hoc_phan(id_lop_hoc_phan) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
