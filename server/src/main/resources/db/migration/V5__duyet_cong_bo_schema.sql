-- Chạy sau database/csdl_quan_ly_thuc_tap_sv.sql và database/lop_hoc_phan.sql trong database quan_ly_thuc_tap.
-- Phân hệ TRA-01, TRA-02, TRA-03: Duyệt, công bố bảng điểm và thống kê kết quả học tập (Trương Văn Trà).
-- Chỉ yêu cầu quyền SELECT, INSERT, UPDATE trên database.
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS bang_diem_lop (
    id_bang_diem BIGINT NOT NULL AUTO_INCREMENT,
    id_lop_hoc_phan BIGINT NOT NULL,
    phien_ban INT NOT NULL,
    trang_thai ENUM('NHAP','CHO_DUYET','DA_DUYET','TRA_LAI','DA_CONG_BO') NOT NULL,
    co_cau_diem JSON NOT NULL,
    id_nguoi_gui BIGINT NOT NULL,
    thoi_gian_gui DATETIME NOT NULL,
    id_nguoi_duyet BIGINT NULL,
    thoi_gian_duyet DATETIME NULL,
    id_nguoi_cong_bo BIGINT NULL,
    thoi_gian_cong_bo DATETIME NULL,
    ly_do_tra_lai TEXT NOT NULL,
    ghi_chu TEXT NOT NULL,
    PRIMARY KEY (id_bang_diem),
    UNIQUE KEY uq_bang_diem_lop_phien_ban (id_lop_hoc_phan, phien_ban),
    KEY ix_bang_diem_trang_thai (trang_thai),
    CONSTRAINT fk_bang_diem_lop_hoc_phan FOREIGN KEY (id_lop_hoc_phan)
        REFERENCES lop_hoc_phan(id_lop_hoc_phan) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_bang_diem_nguoi_gui FOREIGN KEY (id_nguoi_gui)
        REFERENCES tai_khoan(id_tai_khoan) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_bang_diem_nguoi_duyet FOREIGN KEY (id_nguoi_duyet)
        REFERENCES tai_khoan(id_tai_khoan) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_bang_diem_nguoi_cong_bo FOREIGN KEY (id_nguoi_cong_bo)
        REFERENCES tai_khoan(id_tai_khoan) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CHECK (phien_ban > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS ket_qua_hoc_phan (
    id_ket_qua_hp BIGINT NOT NULL AUTO_INCREMENT,
    id_bang_diem BIGINT NOT NULL,
    id_dang_ky BIGINT NOT NULL,
    id_sinh_vien BIGINT NOT NULL,
    diem_thanh_phan JSON NOT NULL,
    diem_tong_ket DECIMAL(5,2) NULL,
    nhan_xet TEXT NOT NULL,
    PRIMARY KEY (id_ket_qua_hp),
    UNIQUE KEY uq_ket_qua_hp_bang_diem_sv (id_bang_diem, id_sinh_vien),
    KEY ix_ket_qua_hp_sinh_vien (id_sinh_vien),
    CONSTRAINT fk_ket_qua_hp_bang_diem FOREIGN KEY (id_bang_diem)
        REFERENCES bang_diem_lop(id_bang_diem) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_ket_qua_hp_dang_ky FOREIGN KEY (id_dang_ky)
        REFERENCES dang_ky_lop_hoc_phan(id_dang_ky) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_ket_qua_hp_sinh_vien FOREIGN KEY (id_sinh_vien)
        REFERENCES sinh_vien(id_sinh_vien) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS lich_su_bang_diem (
    id_lich_su_bd BIGINT NOT NULL AUTO_INCREMENT,
    id_bang_diem BIGINT NOT NULL,
    id_lop_hoc_phan BIGINT NOT NULL,
    phien_ban INT NOT NULL,
    id_nguoi_thao_tac BIGINT NOT NULL,
    hanh_dong VARCHAR(60) NOT NULL,
    trang_thai_cu VARCHAR(30) NOT NULL,
    trang_thai_moi VARCHAR(30) NOT NULL,
    ly_do TEXT NOT NULL,
    thoi_gian DATETIME NOT NULL,
    PRIMARY KEY (id_lich_su_bd),
    KEY ix_lich_su_bd_bang_diem (id_bang_diem),
    KEY ix_lich_su_bd_lop (id_lop_hoc_phan),
    CONSTRAINT fk_lich_su_bd_bang_diem FOREIGN KEY (id_bang_diem)
        REFERENCES bang_diem_lop(id_bang_diem) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_lich_su_bd_lop FOREIGN KEY (id_lop_hoc_phan)
        REFERENCES lop_hoc_phan(id_lop_hoc_phan) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_lich_su_bd_nguoi_thao_tac FOREIGN KEY (id_nguoi_thao_tac)
        REFERENCES tai_khoan(id_tai_khoan) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
