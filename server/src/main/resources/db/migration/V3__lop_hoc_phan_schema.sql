-- Chạy sau database/csdl_quan_ly_thuc_tap_sv.sql trong database quan_ly_thuc_tap.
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
