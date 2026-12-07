-- Đã thay thế bởi db/migration (Flyway); giữ lại để tham khảo, không xóa.
-- Chạy sau database/csdl_quan_ly_thuc_tap_sv.sql và database/lop_hoc_phan.sql trong database quan_ly_thuc_tap.
-- Phân hệ TRA-01, TRA-02, TRA-03: Duyệt, công bố bảng điểm và thống kê kết quả học tập (Trương Văn Trà).
-- Chỉ yêu cầu quyền SELECT, INSERT, UPDATE trên database.
USE quan_ly_thuc_tap;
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

-- Dữ liệu mẫu idempotent cho lớp CS101-2026-01 (đang CHO_DUYET) và CS101-2026-02 (đã DA_CONG_BO)
INSERT INTO bang_diem_lop
  (id_lop_hoc_phan, phien_ban, trang_thai, co_cau_diem, id_nguoi_gui, thoi_gian_gui, ly_do_tra_lai, ghi_chu)
SELECT lh.id_lop_hoc_phan, 1, 'CHO_DUYET',
       JSON_ARRAY(
         JSON_OBJECT('name','Chuyên cần','maxScore',10.00,'weight',10.00),
         JSON_OBJECT('name','Bài tập','maxScore',10.00,'weight',20.00),
         JSON_OBJECT('name','Giữa kỳ','maxScore',10.00,'weight',30.00),
         JSON_OBJECT('name','Cuối kỳ','maxScore',10.00,'weight',40.00)
       ),
       t.id_tai_khoan, CURRENT_TIMESTAMP, '', 'Bảng điểm mẫu chờ Phòng Đào tạo duyệt'
FROM lop_hoc_phan lh
JOIN tai_khoan t ON t.ten_dang_nhap='demo_gv'
WHERE lh.ma_lop='CS101-2026-01'
  AND NOT EXISTS (SELECT 1 FROM bang_diem_lop b WHERE b.id_lop_hoc_phan=lh.id_lop_hoc_phan AND b.phien_ban=1)
LIMIT 1;

INSERT INTO ket_qua_hoc_phan (id_bang_diem, id_dang_ky, id_sinh_vien, diem_thanh_phan, diem_tong_ket, nhan_xet)
SELECT b.id_bang_diem, dk.id_dang_ky, dk.id_sinh_vien,
       JSON_ARRAY(8.00, 7.00, 6.00, 9.00), 7.60, 'Hoàn thành tốt học phần'
FROM bang_diem_lop b
JOIN lop_hoc_phan lh ON lh.id_lop_hoc_phan=b.id_lop_hoc_phan AND lh.ma_lop='CS101-2026-01'
JOIN dang_ky_lop_hoc_phan dk ON dk.id_lop_hoc_phan=lh.id_lop_hoc_phan AND dk.trang_thai='DANG_HOC'
WHERE b.phien_ban=1
  AND NOT EXISTS (SELECT 1 FROM ket_qua_hoc_phan k WHERE k.id_bang_diem=b.id_bang_diem AND k.id_sinh_vien=dk.id_sinh_vien);

INSERT INTO lich_su_bang_diem
  (id_bang_diem, id_lop_hoc_phan, phien_ban, id_nguoi_thao_tac, hanh_dong, trang_thai_cu, trang_thai_moi, ly_do, thoi_gian)
SELECT b.id_bang_diem, b.id_lop_hoc_phan, b.phien_ban, b.id_nguoi_gui,
       'GUI_DUYET', 'NHAP', 'CHO_DUYET', 'Giảng viên gửi bảng điểm chờ duyệt', b.thoi_gian_gui
FROM bang_diem_lop b
JOIN lop_hoc_phan lh ON lh.id_lop_hoc_phan=b.id_lop_hoc_phan AND lh.ma_lop='CS101-2026-01'
WHERE b.phien_ban=1
  AND NOT EXISTS (SELECT 1 FROM lich_su_bang_diem l WHERE l.id_bang_diem=b.id_bang_diem);
