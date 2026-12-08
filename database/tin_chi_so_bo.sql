-- Đã thay thế bởi db/migration (Flyway); giữ lại để tham khảo, không xóa.
-- Migration an toàn cho Bước 1 (Nhập tín chỉ thủ công theo ngành/lớp & xác minh 2 cấp Phòng Đào tạo)
-- Không thay đổi dữ liệu cũ, không gắn bắt buộc với id_dot.

CREATE TABLE IF NOT EXISTS `cau_hinh_tin_chi_nganh` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `nganh` VARCHAR(100) NOT NULL,
  `so_tin_chi_yeu_cau` INT NOT NULL,
  `nguoi_cap_nhat` BIGINT NULL,
  `cap_nhat_luc` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_cau_hinh_tin_chi_nganh` (`nganh`),
  CHECK (`so_tin_chi_yeu_cau` > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `ho_so_tin_chi_sv` (
  `id_sinh_vien` BIGINT NOT NULL,
  `so_tin_chi` INT NULL,
  `nguong_ap_dung` INT NULL,
  `ket_qua_doi_chieu` ENUM('CHUA_NHAP', 'DAT', 'KHONG_DAT', 'CAN_KIEM_TRA') NOT NULL DEFAULT 'CHUA_NHAP',
  `trang_thai_xac_minh` ENUM('CHUA_XAC_MINH', 'CHO_XAC_MINH', 'DA_XAC_MINH', 'TU_CHOI') NOT NULL DEFAULT 'CHUA_XAC_MINH',
  `ghi_chu` VARCHAR(1000) NOT NULL DEFAULT '',
  `nguoi_nhap` BIGINT NULL,
  `ten_nguoi_nhap` VARCHAR(150) NOT NULL DEFAULT '',
  `thoi_gian_nhap` DATETIME NULL,
  `nguoi_xac_minh` BIGINT NULL,
  `ten_nguoi_xac_minh` VARCHAR(150) NOT NULL DEFAULT '',
  `thoi_gian_xac_minh` DATETIME NULL,
  `phien_ban` INT NOT NULL DEFAULT 1,
  PRIMARY KEY (`id_sinh_vien`),
  CONSTRAINT `fk_ho_so_tin_chi_sv` FOREIGN KEY (`id_sinh_vien`)
    REFERENCES `sinh_vien` (`id_sinh_vien`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (`so_tin_chi` IS NULL OR `so_tin_chi` >= 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS `lich_su_tin_chi_sv` (
  `id_lich_su` BIGINT NOT NULL AUTO_INCREMENT,
  `id_sinh_vien` BIGINT NOT NULL,
  `hanh_dong` VARCHAR(40) NOT NULL,
  `so_tin_chi_cu` INT NULL,
  `so_tin_chi_moi` INT NULL,
  `ket_qua` VARCHAR(30) NOT NULL,
  `trang_thai_xac_minh` VARCHAR(30) NOT NULL,
  `ghi_chu` VARCHAR(1000) NOT NULL DEFAULT '',
  `id_nguoi_thuc_hien` BIGINT NOT NULL,
  `ten_nguoi_thuc_hien` VARCHAR(150) NOT NULL,
  `thoi_gian` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id_lich_su`),
  KEY `ix_lich_su_tin_chi_sv` (`id_sinh_vien`, `thoi_gian`),
  CONSTRAINT `fk_lich_su_tin_chi_sv` FOREIGN KEY (`id_sinh_vien`)
    REFERENCES `sinh_vien` (`id_sinh_vien`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;
