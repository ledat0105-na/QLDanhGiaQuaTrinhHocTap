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
