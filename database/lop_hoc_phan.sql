-- Đã thay thế bởi db/migration (Flyway); giữ lại để tham khảo, không xóa.
-- Chạy sau database/csdl_quan_ly_thuc_tap_sv.sql trong database quan_ly_thuc_tap.
USE quan_ly_thuc_tap;
SET NAMES utf8mb4;

SET @ddl = IF(
    (SELECT COUNT(*) FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='don_vi_nha_truong' AND COLUMN_NAME='ma_khoa') = 0,
    'ALTER TABLE don_vi_nha_truong ADD COLUMN ma_khoa VARCHAR(30) NULL',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF(
    (SELECT COUNT(*) FROM information_schema.STATISTICS
     WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME='don_vi_nha_truong' AND INDEX_NAME='uq_don_vi_nha_truong_ma_khoa') = 0,
    'ALTER TABLE don_vi_nha_truong ADD UNIQUE KEY uq_don_vi_nha_truong_ma_khoa (ma_khoa)',
    'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

UPDATE don_vi_nha_truong d
LEFT JOIN don_vi_nha_truong existing
  ON existing.ma_khoa=CONCAT('KHOA', LPAD(d.id_don_vi, 3, '0'))
 AND existing.id_don_vi<>d.id_don_vi
SET d.ma_khoa=CONCAT('KHOA', LPAD(d.id_don_vi, 3, '0'))
WHERE d.loai_don_vi='KHOA' AND d.ma_khoa IS NULL
  AND existing.id_don_vi IS NULL;

CREATE TABLE IF NOT EXISTS hoc_ky (
    id_hoc_ky BIGINT NOT NULL AUTO_INCREMENT,
    ma_hoc_ky VARCHAR(30) NOT NULL,
    ten_hoc_ky VARCHAR(200) NOT NULL,
    nam_hoc VARCHAR(20) NOT NULL,
    ngay_bat_dau DATE NOT NULL,
    ngay_ket_thuc DATE NOT NULL,
    trang_thai ENUM('HOAT_DONG','NGUNG_HOAT_DONG') NOT NULL,
    PRIMARY KEY (id_hoc_ky),
    UNIQUE KEY uq_hoc_ky_ma (ma_hoc_ky),
    CHECK (ngay_ket_thuc > ngay_bat_dau)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS hoc_phan (
    id_hoc_phan BIGINT NOT NULL AUTO_INCREMENT,
    ma_hoc_phan VARCHAR(30) NOT NULL,
    ten_hoc_phan VARCHAR(200) NOT NULL,
    so_tin_chi INT NOT NULL,
    id_khoa BIGINT NOT NULL,
    trang_thai ENUM('HOAT_DONG','NGUNG_HOAT_DONG') NOT NULL,
    PRIMARY KEY (id_hoc_phan),
    UNIQUE KEY uq_hoc_phan_ma (ma_hoc_phan),
    FOREIGN KEY (id_khoa) REFERENCES don_vi_nha_truong(id_don_vi)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CHECK (so_tin_chi > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO don_vi_nha_truong(ma_khoa,ten_don_vi,loai_don_vi,trang_thai)
SELECT 'CNTT','Khoa Công nghệ thông tin','KHOA','HOAT_DONG'
WHERE NOT EXISTS (SELECT 1 FROM don_vi_nha_truong WHERE loai_don_vi='KHOA' AND ten_don_vi='Khoa Công nghệ thông tin');
INSERT INTO don_vi_nha_truong(ma_khoa,ten_don_vi,loai_don_vi,trang_thai)
SELECT 'KINHTE','Khoa Kinh tế','KHOA','HOAT_DONG'
WHERE NOT EXISTS (SELECT 1 FROM don_vi_nha_truong WHERE loai_don_vi='KHOA' AND ten_don_vi='Khoa Kinh tế');
INSERT INTO don_vi_nha_truong(ma_khoa,ten_don_vi,loai_don_vi,trang_thai)
SELECT 'DIENTU','Khoa Điện - Điện tử','KHOA','HOAT_DONG'
WHERE NOT EXISTS (SELECT 1 FROM don_vi_nha_truong WHERE loai_don_vi='KHOA' AND ten_don_vi='Khoa Điện - Điện tử');

INSERT INTO hoc_ky(ma_hoc_ky,ten_hoc_ky,nam_hoc,ngay_bat_dau,ngay_ket_thuc,trang_thai)
SELECT 'HK1-2026','Học kỳ 1','2026-2027','2026-09-01','2027-01-31','HOAT_DONG'
WHERE NOT EXISTS (SELECT 1 FROM hoc_ky WHERE ma_hoc_ky='HK1-2026');
INSERT INTO hoc_ky(ma_hoc_ky,ten_hoc_ky,nam_hoc,ngay_bat_dau,ngay_ket_thuc,trang_thai)
SELECT 'HK2-2026','Học kỳ 2','2026-2027','2027-02-01','2027-06-30','HOAT_DONG'
WHERE NOT EXISTS (SELECT 1 FROM hoc_ky WHERE ma_hoc_ky='HK2-2026');
INSERT INTO hoc_ky(ma_hoc_ky,ten_hoc_ky,nam_hoc,ngay_bat_dau,ngay_ket_thuc,trang_thai)
SELECT 'HKHE-2027','Học kỳ hè','2026-2027','2027-07-01','2027-08-31','HOAT_DONG'
WHERE NOT EXISTS (SELECT 1 FROM hoc_ky WHERE ma_hoc_ky='HKHE-2027');

INSERT INTO hoc_phan(ma_hoc_phan,ten_hoc_phan,so_tin_chi,id_khoa,trang_thai)
SELECT 'CS101','Nhập môn Công nghệ thông tin',3,id_don_vi,'HOAT_DONG'
FROM don_vi_nha_truong WHERE loai_don_vi='KHOA' AND ma_khoa='CNTT'
  AND NOT EXISTS (SELECT 1 FROM hoc_phan WHERE ma_hoc_phan='CS101') LIMIT 1;
INSERT INTO hoc_phan(ma_hoc_phan,ten_hoc_phan,so_tin_chi,id_khoa,trang_thai)
SELECT 'KT101','Kinh tế đại cương',2,id_don_vi,'HOAT_DONG'
FROM don_vi_nha_truong WHERE loai_don_vi='KHOA' AND ma_khoa='KINHTE'
  AND NOT EXISTS (SELECT 1 FROM hoc_phan WHERE ma_hoc_phan='KT101') LIMIT 1;
INSERT INTO hoc_phan(ma_hoc_phan,ten_hoc_phan,so_tin_chi,id_khoa,trang_thai)
SELECT 'DT101','Mạch điện cơ bản',3,id_don_vi,'HOAT_DONG'
FROM don_vi_nha_truong WHERE loai_don_vi='KHOA' AND ma_khoa='DIENTU'
  AND NOT EXISTS (SELECT 1 FROM hoc_phan WHERE ma_hoc_phan='DT101') LIMIT 1;

CREATE TABLE IF NOT EXISTS lop_hoc_phan (
    id_lop_hoc_phan BIGINT NOT NULL AUTO_INCREMENT,
    ma_lop VARCHAR(30) NOT NULL,
    id_hoc_ky BIGINT NOT NULL,
    id_hoc_phan BIGINT NOT NULL,
    id_giang_vien BIGINT NULL,
    trang_thai ENUM('HOAT_DONG','NGUNG_HOAT_DONG') NOT NULL DEFAULT 'HOAT_DONG',
    PRIMARY KEY (id_lop_hoc_phan),
    UNIQUE KEY uq_lop_hoc_phan_ma (ma_lop),
    KEY ix_lop_hoc_phan_hoc_ky (id_hoc_ky),
    KEY ix_lop_hoc_phan_hoc_phan (id_hoc_phan),
    KEY ix_lop_hoc_phan_giang_vien (id_giang_vien),
    CONSTRAINT fk_lop_hoc_phan_hoc_ky FOREIGN KEY (id_hoc_ky) REFERENCES hoc_ky(id_hoc_ky)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_lop_hoc_phan_hoc_phan FOREIGN KEY (id_hoc_phan) REFERENCES hoc_phan(id_hoc_phan)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_lop_hoc_phan_giang_vien FOREIGN KEY (id_giang_vien) REFERENCES tai_khoan(id_tai_khoan)
        ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO tai_khoan(ten_dang_nhap,mat_khau_bam,ma_vai_tro,ho_ten,email,trang_thai)
SELECT 'demo_gv2','$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG',
       'GIANG_VIEN_HUONG_DAN','Giảng viên hướng dẫn mẫu 2','demo-gv2@example.invalid','HOAT_DONG'
WHERE NOT EXISTS (SELECT 1 FROM tai_khoan WHERE ten_dang_nhap='demo_gv2');

INSERT INTO vai_tro_theo_pham_vi(id_tai_khoan,id_don_vi,id_don_vi_tt,ma_vai_tro,hieu_luc_tu,hieu_luc_den)
SELECT t.id_tai_khoan,1,NULL,'GIANG_VIEN_HUONG_DAN',CURRENT_DATE,NULL
FROM tai_khoan t
WHERE t.ten_dang_nhap='demo_gv2'
  AND NOT EXISTS (SELECT 1 FROM vai_tro_theo_pham_vi v
                  WHERE v.id_tai_khoan=t.id_tai_khoan AND v.ma_vai_tro='GIANG_VIEN_HUONG_DAN');

INSERT INTO lop_hoc_phan(ma_lop,id_hoc_ky,id_hoc_phan,id_giang_vien,trang_thai)
SELECT 'CS101-2026-01',hk.id_hoc_ky,hp.id_hoc_phan,t.id_tai_khoan,'HOAT_DONG'
FROM hoc_ky hk
JOIN hoc_phan hp ON hp.ma_hoc_phan='CS101'
JOIN tai_khoan t ON t.ten_dang_nhap='demo_gv'
WHERE hk.ma_hoc_ky='HK1-2026'
  AND NOT EXISTS (SELECT 1 FROM lop_hoc_phan WHERE ma_lop='CS101-2026-01')
LIMIT 1;

INSERT INTO lop_hoc_phan(ma_lop,id_hoc_ky,id_hoc_phan,id_giang_vien,trang_thai)
SELECT 'CS101-2026-02',hk.id_hoc_ky,hp.id_hoc_phan,t.id_tai_khoan,'HOAT_DONG'
FROM hoc_ky hk
JOIN hoc_phan hp ON hp.ma_hoc_phan='CS101'
JOIN tai_khoan t ON t.ten_dang_nhap='demo_gv2'
WHERE hk.ma_hoc_ky='HK1-2026'
  AND NOT EXISTS (SELECT 1 FROM lop_hoc_phan WHERE ma_lop='CS101-2026-02')
LIMIT 1;

INSERT INTO lop_hoc_phan(ma_lop,id_hoc_ky,id_hoc_phan,id_giang_vien,trang_thai)
SELECT 'KT101-2026-01',hk.id_hoc_ky,hp.id_hoc_phan,NULL,'HOAT_DONG'
FROM hoc_ky hk
JOIN hoc_phan hp ON hp.ma_hoc_phan='KT101'
WHERE hk.ma_hoc_ky='HK1-2026'
  AND NOT EXISTS (SELECT 1 FROM lop_hoc_phan WHERE ma_lop='KT101-2026-01')
LIMIT 1;

CREATE TABLE IF NOT EXISTS dang_ky_lop_hoc_phan (
    id_dang_ky BIGINT NOT NULL AUTO_INCREMENT,
    id_lop_hoc_phan BIGINT NOT NULL,
    id_sinh_vien BIGINT NOT NULL,
    trang_thai ENUM('DANG_HOC','DA_RUT') NOT NULL DEFAULT 'DANG_HOC',
    ngay_them DATE NOT NULL,
    PRIMARY KEY (id_dang_ky),
    UNIQUE KEY uq_dang_ky_lop_sinh_vien (id_lop_hoc_phan,id_sinh_vien),
    KEY ix_dang_ky_sinh_vien_trang_thai (id_sinh_vien,trang_thai),
    CONSTRAINT fk_dang_ky_lop_hoc_phan FOREIGN KEY (id_lop_hoc_phan)
        REFERENCES lop_hoc_phan(id_lop_hoc_phan) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_dang_ky_sinh_vien FOREIGN KEY (id_sinh_vien)
        REFERENCES sinh_vien(id_sinh_vien) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO tai_khoan(ten_dang_nhap,mat_khau_bam,ma_vai_tro,ho_ten,email,trang_thai)
SELECT 'demo_baoluu','$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG',
       'SINH_VIEN','Sinh viên bảo lưu mẫu','demo-baoluu@example.invalid','HOAT_DONG'
WHERE NOT EXISTS (SELECT 1 FROM tai_khoan WHERE ten_dang_nhap='demo_baoluu');

INSERT INTO vai_tro_theo_pham_vi(id_tai_khoan,id_don_vi,id_don_vi_tt,ma_vai_tro,hieu_luc_tu,hieu_luc_den)
SELECT t.id_tai_khoan,d.id_don_vi,NULL,'SINH_VIEN',CURRENT_DATE,NULL
FROM tai_khoan t
JOIN don_vi_nha_truong d ON d.ma_khoa='CNTT'
WHERE t.ten_dang_nhap='demo_baoluu'
  AND NOT EXISTS (SELECT 1 FROM vai_tro_theo_pham_vi v
                  WHERE v.id_tai_khoan=t.id_tai_khoan AND v.ma_vai_tro='SINH_VIEN');

INSERT INTO sinh_vien(id_tai_khoan,id_khoa,ma_sinh_vien,lop,nganh,ngay_sinh,trang_thai_hoc)
SELECT t.id_tai_khoan,d.id_don_vi,'SV20259999','CTK-BL','Công nghệ thông tin',
       '2003-01-01','BAO_LUU'
FROM tai_khoan t
JOIN don_vi_nha_truong d ON d.ma_khoa='CNTT'
WHERE t.ten_dang_nhap='demo_baoluu'
  AND NOT EXISTS (SELECT 1 FROM sinh_vien WHERE ma_sinh_vien='SV20259999');

INSERT INTO dang_ky_lop_hoc_phan(id_lop_hoc_phan,id_sinh_vien,trang_thai,ngay_them)
SELECT lh.id_lop_hoc_phan,sv.id_sinh_vien,'DANG_HOC',CURRENT_DATE
FROM lop_hoc_phan lh
JOIN sinh_vien sv ON sv.ma_sinh_vien='SV20250001'
WHERE lh.ma_lop='CS101-2026-01'
  AND NOT EXISTS (SELECT 1 FROM dang_ky_lop_hoc_phan dk
                  WHERE dk.id_lop_hoc_phan=lh.id_lop_hoc_phan AND dk.id_sinh_vien=sv.id_sinh_vien);

INSERT INTO dang_ky_lop_hoc_phan(id_lop_hoc_phan,id_sinh_vien,trang_thai,ngay_them)
SELECT lh.id_lop_hoc_phan,sv.id_sinh_vien,'DANG_HOC',CURRENT_DATE
FROM lop_hoc_phan lh
JOIN sinh_vien sv ON sv.ma_sinh_vien='SV20250003'
WHERE lh.ma_lop='CS101-2026-02'
  AND NOT EXISTS (SELECT 1 FROM dang_ky_lop_hoc_phan dk
                  WHERE dk.id_lop_hoc_phan=lh.id_lop_hoc_phan AND dk.id_sinh_vien=sv.id_sinh_vien);
