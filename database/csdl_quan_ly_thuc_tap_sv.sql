-- MySQL 8.0.16+ | Quản lý thực tập sinh viên | ERD tinh gọn: 21 bảng.
-- Không DROP, DELETE hay vô hiệu hóa khóa ngoại. Không chuyển dữ liệu từ bản cũ.
-- Các giá trị ENUM là đề xuất để triển khai; đồng bộ với mã nguồn khi tích hợp.
-- Các quy tắc liên bảng (chỉ hồ sơ đã xét đạt; đủ 3 chữ ký đề cương;
-- thứ tự phê duyệt/đóng dấu; giới hạn điểm theo tiêu chí) do dịch vụ kiểm tra.
CREATE DATABASE IF NOT EXISTS quan_ly_thuc_tap
  CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE quan_ly_thuc_tap;
SET NAMES utf8mb4;

-- Đơn vị nhà trường
CREATE TABLE IF NOT EXISTS `don_vi_nha_truong` (
  `id_don_vi` BIGINT NOT NULL AUTO_INCREMENT,
  `ten_don_vi` VARCHAR(200) NOT NULL,
  `loai_don_vi` ENUM('KHOA', 'PHONG_DAO_TAO', 'PHONG_CTSV', 'HANH_CHINH', 'BAN_GIAM_HIEU', 'KHAC') NOT NULL,
  `trang_thai` ENUM('HOAT_DONG', 'NGUNG_HOAT_DONG') NOT NULL,
  PRIMARY KEY (`id_don_vi`)
) ENGINE=InnoDB;

-- Đơn vị thực tập
CREATE TABLE IF NOT EXISTS `don_vi_thuc_tap` (
  `id_don_vi_tt` BIGINT NOT NULL AUTO_INCREMENT,
  `ten_don_vi` VARCHAR(200) NOT NULL,
  `dia_chi` VARCHAR(300) NOT NULL,
  `nguoi_dai_dien` VARCHAR(150) NOT NULL,
  `dien_thoai` VARCHAR(20) NOT NULL,
  `trang_thai` ENUM('HOAT_DONG', 'NGUNG_HOAT_DONG') NOT NULL,
  PRIMARY KEY (`id_don_vi_tt`)
) ENGINE=InnoDB;

-- Tài khoản
CREATE TABLE IF NOT EXISTS `tai_khoan` (
  `id_tai_khoan` BIGINT NOT NULL AUTO_INCREMENT,
  `ten_dang_nhap` VARCHAR(100) NOT NULL,
  `mat_khau_bam` VARCHAR(255) NOT NULL,
  `ma_vai_tro` ENUM('SINH_VIEN', 'GIAO_VU', 'PHO_KHOA', 'TRUONG_KHOA', 'NHAN_VIEN_DAO_TAO', 'PHO_PHONG_DAO_TAO', 'NHAN_VIEN_CTSV', 'PHO_PHONG_CTSV', 'HANH_CHINH', 'BAN_GIAM_HIEU', 'GIANG_VIEN_HUONG_DAN', 'DON_VI_THUC_TAP', 'NGUOI_TIEP_NHAN', 'NGUOI_QUAN_LY_THUC_TAP', 'NGUOI_HUONG_DAN', 'QUAN_TRI') NOT NULL DEFAULT 'SINH_VIEN' COMMENT 'Vai trò chính để tra cứu; quyền theo phạm vi lưu ở vai_tro_theo_pham_vi',
  `ho_ten` VARCHAR(150) NOT NULL,
  `email` VARCHAR(200) NOT NULL,
  `trang_thai` ENUM('HOAT_DONG', 'BI_KHOA') NOT NULL,
  PRIMARY KEY (`id_tai_khoan`),
  UNIQUE KEY (`ten_dang_nhap`)
) ENGINE=InnoDB;

-- Vai trò theo phạm vi
CREATE TABLE IF NOT EXISTS `vai_tro_theo_pham_vi` (
  `id_phan_quyen` BIGINT NOT NULL AUTO_INCREMENT,
  `id_tai_khoan` BIGINT NOT NULL,
  `id_don_vi` BIGINT NULL,
  `id_don_vi_tt` BIGINT NULL,
  `ma_vai_tro` ENUM('SINH_VIEN', 'GIAO_VU', 'PHO_KHOA', 'TRUONG_KHOA', 'NHAN_VIEN_DAO_TAO', 'PHO_PHONG_DAO_TAO', 'NHAN_VIEN_CTSV', 'PHO_PHONG_CTSV', 'HANH_CHINH', 'BAN_GIAM_HIEU', 'GIANG_VIEN_HUONG_DAN', 'DON_VI_THUC_TAP', 'NGUOI_TIEP_NHAN', 'NGUOI_QUAN_LY_THUC_TAP', 'NGUOI_HUONG_DAN', 'QUAN_TRI') NOT NULL,
  `hieu_luc_tu` DATE NOT NULL,
  `hieu_luc_den` DATE NULL,
  PRIMARY KEY (`id_phan_quyen`),
  FOREIGN KEY (`id_tai_khoan`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_don_vi`) REFERENCES `don_vi_nha_truong` (`id_don_vi`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_don_vi_tt`) REFERENCES `don_vi_thuc_tap` (`id_don_vi_tt`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (id_don_vi IS NULL OR id_don_vi_tt IS NULL),
  CHECK (hieu_luc_den IS NULL OR hieu_luc_den >= hieu_luc_tu)
) ENGINE=InnoDB;

-- Sinh viên
CREATE TABLE IF NOT EXISTS `sinh_vien` (
  `id_sinh_vien` BIGINT NOT NULL AUTO_INCREMENT,
  `id_tai_khoan` BIGINT NOT NULL,
  `id_khoa` BIGINT NOT NULL,
  `ma_sinh_vien` VARCHAR(30) NOT NULL,
  `lop` VARCHAR(50) NOT NULL,
  `nganh` VARCHAR(100) NOT NULL,
  `ngay_sinh` DATE NOT NULL,
  `trang_thai_hoc` ENUM('DANG_HOC', 'BAO_LUU', 'THOI_HOC', 'DA_TOT_NGHIEP') NOT NULL,
  PRIMARY KEY (`id_sinh_vien`),
  UNIQUE KEY (`id_tai_khoan`),
  FOREIGN KEY (`id_tai_khoan`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_khoa`) REFERENCES `don_vi_nha_truong` (`id_don_vi`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY (`ma_sinh_vien`)
) ENGINE=InnoDB;

-- Kế hoạch và đợt thực tập
CREATE TABLE IF NOT EXISTS `ke_hoach_va_dot_thuc_tap` (
  `id_dot` BIGINT NOT NULL AUTO_INCREMENT,
  `id_khoa` BIGINT NOT NULL,
  `ten_dot` VARCHAR(200) NOT NULL,
  `hoc_ky` VARCHAR(30) NOT NULL,
  `nam_hoc` VARCHAR(20) NOT NULL,
  `ngay_bat_dau` DATE NOT NULL,
  `ngay_ket_thuc` DATE NOT NULL,
  `mo_dang_ky` DATETIME NOT NULL,
  `dong_dang_ky` DATETIME NOT NULL,
  `lich_bao_cao` DATETIME NOT NULL,
  `noi_dung_de_xuat` TEXT NOT NULL,
  `trang_thai` ENUM('NHAP', 'CHO_PHE_DUYET', 'DA_PHE_DUYET', 'TU_CHOI', 'MO_DANG_KY', 'DONG_DANG_KY', 'KET_THUC', 'HUY') NOT NULL,
  PRIMARY KEY (`id_dot`),
  FOREIGN KEY (`id_khoa`) REFERENCES `don_vi_nha_truong` (`id_don_vi`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (ngay_ket_thuc >= ngay_bat_dau),
  CHECK (dong_dang_ky >= mo_dang_ky)
) ENGINE=InnoDB;

-- Xét điều kiện
CREATE TABLE IF NOT EXISTS `xet_dieu_kien` (
  `id_xet` BIGINT NOT NULL AUTO_INCREMENT,
  `id_dot` BIGINT NOT NULL,
  `id_sinh_vien` BIGINT NOT NULL,
  `ket_luan` ENUM('CHO_XET', 'DAT', 'KHONG_DAT') NOT NULL,
  `ly_do` TEXT NOT NULL,
  `thoi_gian_xet` DATETIME NOT NULL,
  PRIMARY KEY (`id_xet`),
  FOREIGN KEY (`id_dot`) REFERENCES `ke_hoach_va_dot_thuc_tap` (`id_dot`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_sinh_vien`) REFERENCES `sinh_vien` (`id_sinh_vien`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY (id_dot, id_sinh_vien)
) ENGINE=InnoDB;

-- Chi tiết xét điều kiện
CREATE TABLE IF NOT EXISTS `chi_tiet_xet_dieu_kien` (
  `id_chi_tiet` BIGINT NOT NULL AUTO_INCREMENT,
  `id_xet` BIGINT NOT NULL,
  `id_nguoi_xac_nhan` BIGINT NOT NULL,
  `ten_tieu_chi` VARCHAR(200) NOT NULL,
  `nguong_ap_dung` VARCHAR(150) NOT NULL,
  `gia_tri_doi_chieu` VARCHAR(150) NOT NULL,
  `nguon_minh_chung` TEXT NOT NULL,
  `ket_qua` ENUM('DAT', 'KHONG_DAT') NOT NULL,
  `thoi_gian_xac_nhan` DATETIME NOT NULL,
  PRIMARY KEY (`id_chi_tiet`),
  FOREIGN KEY (`id_xet`) REFERENCES `xet_dieu_kien` (`id_xet`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_xac_nhan`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- Hồ sơ thực tập
CREATE TABLE IF NOT EXISTS `ho_so_thuc_tap` (
  `id_ho_so` BIGINT NOT NULL AUTO_INCREMENT,
  `id_xet` BIGINT NOT NULL,
  `id_don_vi_tt` BIGINT NULL,
  `id_gvhd` BIGINT NULL,
  `vi_tri_cong_viec` VARCHAR(200) NOT NULL,
  `mo_ta_cong_viec` TEXT NOT NULL,
  `ngay_tiep_nhan` DATE NULL,
  `ngay_bat_dau_thuc_te` DATE NULL,
  `ngay_ket_thuc_thuc_te` DATE NULL,
  `trang_thai` ENUM('CHO_GOI_DON_VI', 'CHO_DUYET', 'CHO_TIEP_NHAN', 'DA_TIEP_NHAN', 'DANG_THUC_TAP', 'HOAN_THANH', 'TU_CHOI', 'HUY') NOT NULL,
  `ly_do_ngoai_le` TEXT NOT NULL,
  `ngay_nop` DATETIME NOT NULL,
  PRIMARY KEY (`id_ho_so`),
  UNIQUE KEY (`id_xet`),
  FOREIGN KEY (`id_xet`) REFERENCES `xet_dieu_kien` (`id_xet`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_don_vi_tt`) REFERENCES `don_vi_thuc_tap` (`id_don_vi_tt`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_gvhd`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- Người phụ trách hồ sơ
CREATE TABLE IF NOT EXISTS `nguoi_phu_trach_ho_so` (
  `id_phan_cong` BIGINT NOT NULL AUTO_INCREMENT,
  `id_ho_so` BIGINT NOT NULL,
  `id_tai_khoan` BIGINT NOT NULL,
  `vai_tro_thuc_tap` ENUM('NGUOI_TIEP_NHAN', 'NGUOI_QUAN_LY_THUC_TAP', 'NGUOI_HUONG_DAN', 'GIANG_VIEN_HUONG_DAN', 'CAN_BO_CTSV') NOT NULL,
  `ngay_bat_dau` DATE NOT NULL,
  `ngay_ket_thuc` DATE NULL,
  `trang_thai` ENUM('HIEU_LUC', 'KET_THUC', 'HUY') NOT NULL,
  PRIMARY KEY (`id_phan_cong`),
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_tai_khoan`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (ngay_ket_thuc IS NULL OR ngay_ket_thuc >= ngay_bat_dau)
) ENGINE=InnoDB;

-- Xác minh hồ sơ độc lập của Phòng Đào tạo và CTSV; lưu cả các lần sinh viên bổ sung.
CREATE TABLE IF NOT EXISTS `xet_duyet_ho_so_thuc_tap` (
  `id_xac_minh` BIGINT NOT NULL AUTO_INCREMENT,
  `id_ho_so` BIGINT NOT NULL,
  `ma_don_vi_xac_minh` ENUM('SINH_VIEN', 'DAO_TAO', 'CTSV') NOT NULL,
  `ket_qua` ENUM('NOP_LAI', 'DAT', 'CAN_BO_SUNG') NOT NULL,
  `nhan_xet` TEXT NOT NULL,
  `minh_chung` TEXT NOT NULL,
  `id_nguoi_xac_nhan` BIGINT NOT NULL,
  `thoi_gian` DATETIME NOT NULL,
  PRIMARY KEY (`id_xac_minh`),
  KEY `idx_xet_duyet_ho_so_lan_nop` (`id_ho_so`, `ma_don_vi_xac_minh`, `id_xac_minh`),
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_xac_nhan`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- Lưu phản hồi theo từng lần đơn vị thực tập tiếp nhận hoặc từ chối hồ sơ.
CREATE TABLE IF NOT EXISTS `phan_hoi_don_vi_thuc_tap` (
  `id_phan_hoi` BIGINT NOT NULL AUTO_INCREMENT,
  `id_ho_so` BIGINT NOT NULL,
  `id_don_vi_tt` BIGINT NOT NULL,
  `id_nguoi_phan_hoi` BIGINT NOT NULL,
  `ket_qua` ENUM('CHAP_NHAN', 'TU_CHOI') NOT NULL,
  `id_nguoi_quan_ly` BIGINT NULL,
  `id_nguoi_huong_dan` BIGINT NULL,
  `ngay_bat_dau` DATE NULL,
  `ngay_ket_thuc` DATE NULL,
  `dia_diem` VARCHAR(500) NOT NULL,
  `quy_dinh` TEXT NOT NULL,
  `ly_do` TEXT NOT NULL,
  `thoi_gian_phan_hoi` DATETIME NOT NULL,
  PRIMARY KEY (`id_phan_hoi`),
  KEY `idx_phan_hoi_don_vi_ho_so` (`id_ho_so`, `thoi_gian_phan_hoi`),
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_don_vi_tt`) REFERENCES `don_vi_thuc_tap` (`id_don_vi_tt`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_phan_hoi`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_quan_ly`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_huong_dan`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (`ngay_ket_thuc` IS NULL OR `ngay_bat_dau` IS NULL OR `ngay_ket_thuc` >= `ngay_bat_dau`)
) ENGINE=InnoDB;

-- Văn bản và phiên bản
CREATE TABLE IF NOT EXISTS `van_ban_va_phien_ban` (
  `id_phien_ban` BIGINT NOT NULL AUTO_INCREMENT,
  `id_dot` BIGINT NOT NULL,
  `id_ho_so` BIGINT NULL,
  `ma_van_ban` VARCHAR(80) NOT NULL,
  `so_phien_ban` INT NOT NULL,
  `loai_van_ban` ENUM('KE_HOACH', 'GIAY_GIOI_THIEU', 'DE_CUONG', 'PHIEU_NHAN_XET', 'PHIEU_CHAM_DIEM', 'GIAY_XAC_NHAN', 'KHAC') NOT NULL,
  `duong_dan_tep` VARCHAR(1000) NOT NULL,
  `ma_bam_tep` CHAR(64) NOT NULL,
  `trang_thai` ENUM('NHAP', 'CHO_KY', 'DA_KY', 'DA_DONG_DAU', 'DA_PHAT_HANH', 'THU_HOI') NOT NULL,
  `id_nguoi_dong_dau` BIGINT NULL,
  `ngay_dong_dau` DATETIME NULL,
  `ngay_gui` DATETIME NULL,
  `ngay_nhan_lai` DATETIME NULL,
  `noi_nhan` VARCHAR(200) NOT NULL,
  PRIMARY KEY (`id_phien_ban`),
  FOREIGN KEY (`id_dot`) REFERENCES `ke_hoach_va_dot_thuc_tap` (`id_dot`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_dong_dau`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY (ma_van_ban, so_phien_ban),
  CHECK (so_phien_ban > 0)
) ENGINE=InnoDB;

-- Chữ ký xác nhận
CREATE TABLE IF NOT EXISTS `chu_ky_xac_nhan` (
  `id_chu_ky` BIGINT NOT NULL AUTO_INCREMENT,
  `id_phien_ban` BIGINT NOT NULL,
  `id_nguoi_ky` BIGINT NOT NULL,
  `vai_tro_ky` ENUM('SINH_VIEN', 'CTSV', 'NGUOI_HUONG_DAN', 'TRUONG_KHOA', 'DON_VI_THUC_TAP', 'BAN_GIAM_HIEU') NOT NULL,
  `thoi_gian_ky` DATETIME NOT NULL,
  `tham_chieu_chu_ky` VARCHAR(500) NOT NULL,
  `trang_thai` ENUM('HIEU_LUC', 'THU_HOI') NOT NULL,
  PRIMARY KEY (`id_chu_ky`),
  FOREIGN KEY (`id_phien_ban`) REFERENCES `van_ban_va_phien_ban` (`id_phien_ban`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_ky`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- Đề cương thực tập
CREATE TABLE IF NOT EXISTS `de_cuong_thuc_tap` (
  `id_de_cuong` BIGINT NOT NULL AUTO_INCREMENT,
  `id_ho_so` BIGINT NOT NULL,
  `id_phien_ban` BIGINT NOT NULL,
  `muc_tieu` TEXT NOT NULL,
  `noi_dung` TEXT NOT NULL,
  `ket_qua_du_kien` TEXT NOT NULL,
  `trang_thai` ENUM('NHAP', 'CHO_KY', 'DA_XAC_NHAN', 'TRA_LAI') NOT NULL,
  PRIMARY KEY (`id_de_cuong`),
  UNIQUE KEY (`id_ho_so`),
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY (`id_phien_ban`),
  FOREIGN KEY (`id_phien_ban`) REFERENCES `van_ban_va_phien_ban` (`id_phien_ban`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- Lịch biểu thực tập
CREATE TABLE IF NOT EXISTS `lich_bieu_thuc_tap` (
  `id_lich` BIGINT NOT NULL AUTO_INCREMENT,
  `id_de_cuong` BIGINT NOT NULL,
  `tu_ngay` DATE NOT NULL,
  `den_ngay` DATE NOT NULL,
  `nhiem_vu` TEXT NOT NULL,
  `san_pham_du_kien` TEXT NOT NULL,
  `trang_thai` ENUM('DU_KIEN', 'DANG_THUC_HIEN', 'HOAN_THANH', 'HUY') NOT NULL,
  PRIMARY KEY (`id_lich`),
  FOREIGN KEY (`id_de_cuong`) REFERENCES `de_cuong_thuc_tap` (`id_de_cuong`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (den_ngay >= tu_ngay)
) ENGINE=InnoDB;

-- Nhật ký và chuyên cần
CREATE TABLE IF NOT EXISTS `nhat_ky_va_chuyen_can` (
  `id_nhat_ky` BIGINT NOT NULL AUTO_INCREMENT,
  `id_lich` BIGINT NOT NULL,
  `id_nguoi_xac_nhan` BIGINT NULL,
  `ngay` DATE NOT NULL,
  `noi_dung` TEXT NOT NULL,
  `ket_qua` TEXT NOT NULL,
  `trang_thai_chuyen_can` ENUM('CO_MAT', 'VANG_CO_PHEP', 'VANG_KHONG_PHEP', 'CHO_XAC_NHAN') NOT NULL,
  `gio_vao` DATETIME NULL,
  `gio_ra` DATETIME NULL,
  `minh_chung` VARCHAR(1000) NOT NULL,
  `nhan_xet` TEXT NOT NULL,
  `thoi_gian_xac_nhan` DATETIME NULL,
  PRIMARY KEY (`id_nhat_ky`),
  FOREIGN KEY (`id_lich`) REFERENCES `lich_bieu_thuc_tap` (`id_lich`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_xac_nhan`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  UNIQUE KEY (id_lich, ngay)
) ENGINE=InnoDB;

-- Sự cố và giám sát
CREATE TABLE IF NOT EXISTS `su_co_va_giam_sat` (
  `id_su_co` BIGINT NOT NULL AUTO_INCREMENT,
  `id_ho_so` BIGINT NOT NULL,
  `id_nguoi_bao` BIGINT NOT NULL,
  `id_nguoi_xu_ly` BIGINT NULL,
  `loai_su_kien` ENUM('GIAM_SAT', 'SU_CO') NOT NULL,
  `noi_dung` TEXT NOT NULL,
  `huong_xu_ly` TEXT NOT NULL,
  `trang_thai` ENUM('MO', 'DANG_XU_LY', 'DA_XU_LY') NOT NULL,
  `ngay_ghi_nhan` DATETIME NOT NULL,
  PRIMARY KEY (`id_su_co`),
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_bao`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_xu_ly`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- Phiếu đánh giá
CREATE TABLE IF NOT EXISTS `phieu_danh_gia` (
  `id_phieu` BIGINT NOT NULL AUTO_INCREMENT,
  `id_ho_so` BIGINT NOT NULL,
  `id_nguoi_danh_gia` BIGINT NOT NULL,
  `loai_phieu` ENUM('NHAN_XET', 'CHAM_DIEM') NOT NULL,
  `nhan_xet_chung` TEXT NOT NULL,
  `ngay_nop` DATETIME NOT NULL,
  `trang_thai` ENUM('NHAP', 'DA_NOP', 'DA_XAC_NHAN', 'TRA_LAI') NOT NULL,
  PRIMARY KEY (`id_phieu`),
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_danh_gia`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- Tiêu chí chấm điểm
CREATE TABLE IF NOT EXISTS `tieu_chi_cham_diem` (
  `id_tieu_chi` BIGINT NOT NULL AUTO_INCREMENT,
  `id_dot` BIGINT NOT NULL,
  `ten_tieu_chi` VARCHAR(200) NOT NULL,
  `diem_toi_da` DECIMAL(5,2) NOT NULL,
  `trong_so` DECIMAL(5,2) NOT NULL,
  `thu_tu` INT NOT NULL,
  PRIMARY KEY (`id_tieu_chi`),
  FOREIGN KEY (`id_dot`) REFERENCES `ke_hoach_va_dot_thuc_tap` (`id_dot`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (diem_toi_da > 0),
  CHECK (trong_so BETWEEN 0 AND 100)
) ENGINE=InnoDB;

-- Điểm theo tiêu chí
CREATE TABLE IF NOT EXISTS `diem_theo_tieu_chi` (
  `id_phieu` BIGINT NOT NULL,
  `id_tieu_chi` BIGINT NOT NULL,
  `diem` DECIMAL(5,2) NOT NULL,
  `nhan_xet` TEXT NOT NULL,
  PRIMARY KEY (`id_phieu`, `id_tieu_chi`),
  FOREIGN KEY (`id_phieu`) REFERENCES `phieu_danh_gia` (`id_phieu`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_tieu_chi`) REFERENCES `tieu_chi_cham_diem` (`id_tieu_chi`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  CHECK (diem >= 0)
) ENGINE=InnoDB;

-- Kết quả thực tập
CREATE TABLE IF NOT EXISTS `ket_qua_thuc_tap` (
  `id_ket_qua` BIGINT NOT NULL AUTO_INCREMENT,
  `id_ho_so` BIGINT NOT NULL,
  `diem_tong_ket` DECIMAL(5,2) NOT NULL,
  `ket_luan` ENUM('DAT', 'KHONG_DAT') NOT NULL,
  `id_don_vi_xac_nhan` BIGINT NULL,
  `id_khoa_phe_duyet` BIGINT NULL,
  `id_dt_ghi_nhan` BIGINT NULL,
  `ngay_xac_nhan` DATETIME NULL,
  `ngay_phe_duyet` DATETIME NULL,
  `ngay_ghi_nhan` DATETIME NULL,
  `trang_thai` ENUM('CHO_XAC_NHAN_DON_VI', 'CHO_PHE_DUYET_KHOA', 'CHO_GHI_NHAN', 'DA_GHI_NHAN', 'TRA_LAI') NOT NULL,
  PRIMARY KEY (`id_ket_qua`),
  UNIQUE KEY (`id_ho_so`),
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_don_vi_xac_nhan`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_khoa_phe_duyet`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_dt_ghi_nhan`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- Lịch sử xử lý
CREATE TABLE IF NOT EXISTS `lich_su_xu_ly` (
  `id_lich_su` BIGINT NOT NULL AUTO_INCREMENT,
  `id_ho_so` BIGINT NULL,
  `id_phien_ban` BIGINT NULL,
  `id_dot` BIGINT NULL,
  `id_nguoi_xu_ly` BIGINT NOT NULL,
  `buoc_xu_ly` VARCHAR(100) NOT NULL,
  `hanh_dong` VARCHAR(100) NOT NULL,
  `trang_thai_cu` VARCHAR(50) NOT NULL,
  `trang_thai_moi` VARCHAR(50) NOT NULL,
  `du_lieu_truoc` JSON NOT NULL,
  `du_lieu_sau` JSON NOT NULL,
  `ly_do` TEXT NOT NULL,
  `thoi_gian` DATETIME NOT NULL,
  PRIMARY KEY (`id_lich_su`),
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_phien_ban`) REFERENCES `van_ban_va_phien_ban` (`id_phien_ban`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_dot`) REFERENCES `ke_hoach_va_dot_thuc_tap` (`id_dot`) ON DELETE RESTRICT ON UPDATE RESTRICT,
  FOREIGN KEY (`id_nguoi_xu_ly`) REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- Kho phiên bản văn bản dùng chung cho giao diện web và dịch vụ văn bản.
CREATE TABLE IF NOT EXISTS `vb_document_state` (
  `id_ho_so` BIGINT NOT NULL,
  `payload` JSON NOT NULL,
  PRIMARY KEY (`id_ho_so`),
  FOREIGN KEY (`id_ho_so`) REFERENCES `ho_so_thuc_tap` (`id_ho_so`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB;

-- ============================================================
-- DỮ LIỆU MẪU
-- ============================================================
-- DỮ LIỆU MẪU: phần dưới đây chạy sau khi tạo cấu trúc trong cùng file.
-- Chỉ chạy một lần trên database mới, trống. Chạy lại sẽ gặp khóa trùng.
-- Mật khẩu cho 10 tài khoản sinh viên và 5 tài khoản nhân sự mẫu là: Demo@12345
-- Lịch 10 đợt được tính từ ngày chạy script và đang mở đăng ký để tiện kiểm thử.
-- Hồ sơ mẫu có sẵn các trạng thái chờ bổ sung đơn vị, chờ duyệt và chờ tiếp nhận.

USE quan_ly_thuc_tap;
SET NAMES utf8mb4;
START TRANSACTION;

DROP TEMPORARY TABLE IF EXISTS so_mau;
CREATE TEMPORARY TABLE so_mau (n TINYINT PRIMARY KEY);
INSERT INTO so_mau VALUES (1),(2),(3),(4),(5),(6),(7),(8),(9),(10);

INSERT INTO don_vi_nha_truong(ten_don_vi, loai_don_vi, trang_thai)
SELECT CONCAT('Đơn vị nhà trường mẫu ', n),
       ELT(((n - 1) % 6) + 1, 'KHOA', 'PHONG_DAO_TAO', 'PHONG_CTSV', 'HANH_CHINH', 'BAN_GIAM_HIEU', 'KHAC'),
       'HOAT_DONG'
FROM so_mau;

INSERT INTO don_vi_thuc_tap(ten_don_vi, dia_chi, nguoi_dai_dien, dien_thoai, trang_thai)
SELECT CONCAT('Đơn vị thực tập mẫu ', n), CONCAT('Địa chỉ mẫu số ', n), CONCAT('Đại diện ', n),
       CONCAT('09000000', LPAD(n, 2, '0')), 'HOAT_DONG'
FROM so_mau;

INSERT INTO tai_khoan(ten_dang_nhap, mat_khau_bam, ma_vai_tro, ho_ten, email, trang_thai)
SELECT CONCAT('demo', LPAD(n, 2, '0')),
       '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG',
       'SINH_VIEN',
       CONCAT('Tài khoản mẫu ', n), CONCAT('demo', LPAD(n, 2, '0'), '@example.invalid'), 'HOAT_DONG'
FROM so_mau;

INSERT INTO tai_khoan(ten_dang_nhap, mat_khau_bam, ma_vai_tro, ho_ten, email, trang_thai)
VALUES
('demo_gv', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'GIANG_VIEN_HUONG_DAN', 'Giảng viên hướng dẫn mẫu', 'demo-gv@example.invalid', 'HOAT_DONG'),
('demo_pdt', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'NHAN_VIEN_DAO_TAO', 'Nhân viên phòng đào tạo mẫu', 'demo-pdt@example.invalid', 'HOAT_DONG'),
('demo_ctsv', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'NHAN_VIEN_CTSV', 'Nhân viên công tác sinh viên mẫu', 'demo-ctsv@example.invalid', 'HOAT_DONG'),
('demo_truongkhoa', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'TRUONG_KHOA', 'Trưởng khoa mẫu', 'demo-truongkhoa@example.invalid', 'HOAT_DONG'),
('demo_admin', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'QUAN_TRI', 'Quản trị viên mẫu', 'demo-admin@example.invalid', 'HOAT_DONG'),
('demo_phokhoa', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'PHO_KHOA', 'Phó khoa mẫu', 'demo-phokhoa@example.invalid', 'HOAT_DONG'),
('demo_giaovu', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'GIAO_VU', 'Giáo vụ mẫu', 'demo-giaovu@example.invalid', 'HOAT_DONG'),
('demo_hanhchinh', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'HANH_CHINH', 'Nhân viên hành chính mẫu', 'demo-hanhchinh@example.invalid', 'HOAT_DONG'),
('demo_phophongpdt', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'PHO_PHONG_DAO_TAO', 'Phó phòng Đào tạo mẫu', 'demo-phophongpdt@example.invalid', 'HOAT_DONG'),
('demo_phophongctsv', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'PHO_PHONG_CTSV', 'Phó phòng CTSV mẫu', 'demo-phophongctsv@example.invalid', 'HOAT_DONG');

INSERT INTO tai_khoan(ten_dang_nhap, mat_khau_bam, ma_vai_tro, ho_ten, email, trang_thai)
SELECT CONCAT('demo_donvi', LPAD(n,2,'0')), '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG',
       'DON_VI_THUC_TAP', CONCAT('Đại diện đơn vị ',n), CONCAT('donvi',n,'@example.invalid'), 'HOAT_DONG' FROM so_mau
UNION ALL
SELECT CONCAT('demo_tiepnhan', LPAD(n,2,'0')), '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG',
       'NGUOI_TIEP_NHAN', CONCAT('Người tiếp nhận ',n), CONCAT('tiepnhan',n,'@example.invalid'), 'HOAT_DONG' FROM so_mau
UNION ALL
SELECT CONCAT('demo_quanlytt', LPAD(n,2,'0')), '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG',
       'NGUOI_QUAN_LY_THUC_TAP', CONCAT('Quản lý thực tập ',n), CONCAT('quanlytt',n,'@example.invalid'), 'HOAT_DONG' FROM so_mau
UNION ALL
SELECT CONCAT('demo_huongdan', LPAD(n,2,'0')), '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG',
       'NGUOI_HUONG_DAN', CONCAT('Người hướng dẫn ',n), CONCAT('huongdan',n,'@example.invalid'), 'HOAT_DONG' FROM so_mau;

INSERT INTO vai_tro_theo_pham_vi(id_tai_khoan, id_don_vi, id_don_vi_tt, ma_vai_tro, hieu_luc_tu, hieu_luc_den)
SELECT t.id_tai_khoan, 1, NULL, 'SINH_VIEN', '2025-01-01', NULL
FROM tai_khoan t
WHERE t.ten_dang_nhap IN ('demo01','demo02','demo03','demo04','demo05','demo06','demo07','demo08','demo09','demo10');

INSERT INTO vai_tro_theo_pham_vi(id_tai_khoan, id_don_vi, id_don_vi_tt, ma_vai_tro, hieu_luc_tu, hieu_luc_den)
SELECT t.id_tai_khoan,
       CASE t.ten_dang_nhap WHEN 'demo_pdt' THEN 2 WHEN 'demo_ctsv' THEN 3 ELSE 1 END,
       NULL,
       CASE t.ten_dang_nhap
         WHEN 'demo_gv' THEN 'GIANG_VIEN_HUONG_DAN'
         WHEN 'demo_pdt' THEN 'NHAN_VIEN_DAO_TAO'
         WHEN 'demo_ctsv' THEN 'NHAN_VIEN_CTSV'
         WHEN 'demo_truongkhoa' THEN 'TRUONG_KHOA'
         WHEN 'demo_admin' THEN 'QUAN_TRI'
       END,
       '2025-01-01', NULL
FROM tai_khoan t
WHERE t.ten_dang_nhap IN ('demo_gv','demo_pdt','demo_ctsv','demo_truongkhoa','demo_admin');

INSERT INTO vai_tro_theo_pham_vi(id_tai_khoan, id_don_vi, id_don_vi_tt, ma_vai_tro, hieu_luc_tu, hieu_luc_den)
SELECT t.id_tai_khoan,
       CASE t.ten_dang_nhap WHEN 'demo_phokhoa' THEN 1 WHEN 'demo_giaovu' THEN 2
         WHEN 'demo_hanhchinh' THEN 4 WHEN 'demo_phophongpdt' THEN 2 ELSE 3 END,
       NULL,t.ma_vai_tro,'2025-01-01',NULL
FROM tai_khoan t
WHERE t.ten_dang_nhap IN ('demo_phokhoa','demo_giaovu','demo_hanhchinh','demo_phophongpdt','demo_phophongctsv');

INSERT INTO vai_tro_theo_pham_vi(id_tai_khoan, id_don_vi, id_don_vi_tt, ma_vai_tro, hieu_luc_tu, hieu_luc_den)
SELECT t.id_tai_khoan,NULL,CAST(RIGHT(t.ten_dang_nhap,2) AS UNSIGNED),t.ma_vai_tro,'2025-01-01',NULL
FROM tai_khoan t
WHERE t.ten_dang_nhap REGEXP '^demo_(donvi|tiepnhan|quanlytt|huongdan)[0-9]{2}$';

UPDATE tai_khoan t SET t.ma_vai_tro = COALESCE((
    SELECT v.ma_vai_tro FROM vai_tro_theo_pham_vi v
    WHERE v.id_tai_khoan=t.id_tai_khoan AND v.hieu_luc_tu<=CURRENT_DATE
      AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE)
    ORDER BY CASE v.ma_vai_tro WHEN 'QUAN_TRI' THEN 1 WHEN 'TRUONG_KHOA' THEN 2
      WHEN 'NHAN_VIEN_DAO_TAO' THEN 3 WHEN 'NHAN_VIEN_CTSV' THEN 4
      WHEN 'GIANG_VIEN_HUONG_DAN' THEN 5 WHEN 'SINH_VIEN' THEN 6 ELSE 7 END
    LIMIT 1
), t.ma_vai_tro)
WHERE t.id_tai_khoan > 0;

INSERT INTO sinh_vien(id_tai_khoan, id_khoa, ma_sinh_vien, lop, nganh, ngay_sinh, trang_thai_hoc)
SELECT n, 1, CONCAT('SV2025', LPAD(n, 4, '0')), CONCAT('CTK', n), 'Công nghệ thông tin',
       DATE_ADD('2003-01-01', INTERVAL n MONTH), 'DANG_HOC'
FROM so_mau;

INSERT INTO ke_hoach_va_dot_thuc_tap(id_khoa, ten_dot, hoc_ky, nam_hoc, ngay_bat_dau, ngay_ket_thuc,
    mo_dang_ky, dong_dang_ky, lich_bao_cao, noi_dung_de_xuat, trang_thai)
SELECT 1, CONCAT('Đợt thực tập mẫu ', n), 'Học kỳ 1',
       CONCAT(YEAR(CURRENT_DATE), '-', YEAR(CURRENT_DATE) + 1),
       DATE_ADD(CURRENT_DATE, INTERVAL 1 DAY), DATE_ADD(CURRENT_DATE, INTERVAL 4 MONTH),
       DATE_SUB(CURRENT_TIMESTAMP, INTERVAL 1 DAY), DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 30 DAY),
       DATE_ADD(CURRENT_TIMESTAMP, INTERVAL 4 MONTH), CONCAT('Nội dung đề xuất cho đợt ', n), 'MO_DANG_KY'
FROM so_mau;

INSERT INTO xet_dieu_kien(id_dot, id_sinh_vien, ket_luan, ly_do, thoi_gian_xet)
SELECT n, n, 'DAT', CONCAT('Sinh viên ', n, ' đạt điều kiện thực tập.'), CURRENT_TIMESTAMP
FROM so_mau;

-- Thêm một lượt đạt chưa có hồ sơ để demo01 thử nộp hồ sơ trong MySQL mode.
INSERT INTO xet_dieu_kien(id_dot, id_sinh_vien, ket_luan, ly_do, thoi_gian_xet)
VALUES (2, 1, 'DAT', 'Sinh viên mẫu 1 đủ điều kiện đăng ký đợt 2.', CURRENT_TIMESTAMP);

INSERT INTO chi_tiet_xet_dieu_kien(id_xet, id_nguoi_xac_nhan, ten_tieu_chi, nguong_ap_dung,
    gia_tri_doi_chieu, nguon_minh_chung, ket_qua, thoi_gian_xac_nhan)
SELECT n, (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_pdt'), CONCAT('Tiêu chí điều kiện ', n), 'Đủ điều kiện', 'Đạt',
       CONCAT('Hồ sơ minh chứng ', n), 'DAT', CURRENT_TIMESTAMP
FROM so_mau;

INSERT INTO chi_tiet_xet_dieu_kien(id_xet, id_nguoi_xac_nhan, ten_tieu_chi, nguong_ap_dung,
    gia_tri_doi_chieu, nguon_minh_chung, ket_qua, thoi_gian_xac_nhan)
SELECT x.id_xet, (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_pdt'),
       'Điều kiện đăng ký', 'Đạt theo quy định', 'Đạt', 'Bảng điểm mẫu của sinh viên 1', 'DAT', CURRENT_TIMESTAMP
FROM xet_dieu_kien x WHERE x.id_dot=2 AND x.id_sinh_vien=1;

INSERT INTO ho_so_thuc_tap(id_xet, id_don_vi_tt, id_gvhd, vi_tri_cong_viec, mo_ta_cong_viec,
    ngay_tiep_nhan, ngay_bat_dau_thuc_te, ngay_ket_thuc_thuc_te, trang_thai, ly_do_ngoai_le, ngay_nop)
SELECT n,
       CASE WHEN n=1 THEN NULL ELSE n END,
       CASE WHEN n IN (1,2) THEN NULL
            ELSE (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_gv') END,
       CONCAT('Thực tập sinh ', n), CONCAT('Mô tả công việc thực tập ', n),
       CASE WHEN n <= 2 THEN NULL ELSE CURRENT_DATE END,
       CASE WHEN n <= 2 THEN NULL ELSE DATE_ADD(CURRENT_DATE, INTERVAL 1 DAY) END,
       CASE WHEN n <= 2 THEN NULL ELSE DATE_ADD(CURRENT_DATE, INTERVAL 4 MONTH) END,
       CASE n WHEN 1 THEN 'CHO_GOI_DON_VI' WHEN 2 THEN 'CHO_DUYET'
              WHEN 3 THEN 'CHO_TIEP_NHAN' WHEN 4 THEN 'DA_TIEP_NHAN'
              ELSE 'DANG_THUC_TAP' END,
       '', DATE_SUB(CURRENT_TIMESTAMP, INTERVAL n DAY)
FROM so_mau;

INSERT INTO nguoi_phu_trach_ho_so(id_ho_so, id_tai_khoan, vai_tro_thuc_tap, ngay_bat_dau, ngay_ket_thuc, trang_thai)
SELECT n,
       CASE WHEN n IN (1,2) THEN (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_pdt')
            ELSE (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_gv') END,
       CASE WHEN n IN (1,2) THEN 'NGUOI_TIEP_NHAN' ELSE 'GIANG_VIEN_HUONG_DAN' END,
       CURRENT_DATE, NULL, 'HIEU_LUC'
FROM so_mau;

-- Hai bộ phận kiểm tra độc lập cho năm hồ sơ; hồ sơ 2 đang chờ sinh viên bổ sung.
INSERT INTO xet_duyet_ho_so_thuc_tap
    (id_ho_so,ma_don_vi_xac_minh,ket_qua,nhan_xet,minh_chung,id_nguoi_xac_nhan,thoi_gian)
SELECT h.id_ho_so, dv_xac_minh.ma_don_vi,
       CASE WHEN h.id_ho_so=2 AND dv_xac_minh.ma_don_vi='DAO_TAO' THEN 'CAN_BO_SUNG' ELSE 'DAT' END,
       CASE WHEN h.id_ho_so=2 AND dv_xac_minh.ma_don_vi='DAO_TAO' THEN 'Cần bổ sung thông tin vị trí thực tập.' ELSE 'Hồ sơ đạt yêu cầu.' END,
       CONCAT('Đã đối chiếu hồ sơ mẫu ',h.id_ho_so),
       (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap=IF(dv_xac_minh.ma_don_vi='DAO_TAO','demo_pdt','demo_ctsv')),
       CURRENT_TIMESTAMP
FROM ho_so_thuc_tap h
CROSS JOIN (SELECT 'DAO_TAO' AS ma_don_vi UNION ALL SELECT 'CTSV') dv_xac_minh
WHERE h.id_ho_so BETWEEN 2 AND 6;

-- Mười phản hồi lịch sử: năm đơn vị từng từ chối rồi tiếp nhận sau khi Khoa điều phối lại.
INSERT INTO phan_hoi_don_vi_thuc_tap
    (id_ho_so,id_don_vi_tt,id_nguoi_phan_hoi,ket_qua,id_nguoi_quan_ly,id_nguoi_huong_dan,
     ngay_bat_dau,ngay_ket_thuc,dia_diem,quy_dinh,ly_do,thoi_gian_phan_hoi)
SELECT h.id_ho_so,h.id_don_vi_tt,unit_account.id_tai_khoan,outcome.ket_qua,
       IF(outcome.ket_qua='CHAP_NHAN',manager_account.id_tai_khoan,NULL),
       IF(outcome.ket_qua='CHAP_NHAN',instructor_account.id_tai_khoan,NULL),
       IF(outcome.ket_qua='CHAP_NHAN',h.ngay_bat_dau_thuc_te,NULL),
       IF(outcome.ket_qua='CHAP_NHAN',h.ngay_ket_thuc_thuc_te,NULL),
       IF(outcome.ket_qua='CHAP_NHAN',CONCAT('Cơ sở thực tập ',h.id_don_vi_tt),''),
       IF(outcome.ket_qua='CHAP_NHAN','Tuân thủ nội quy, giờ làm việc và quy định an toàn.',''),
       IF(outcome.ket_qua='TU_CHOI','Đơn vị cần Khoa điều phối lại vị trí trước khi tiếp nhận.',''),
       TIMESTAMPADD(HOUR,IF(outcome.ket_qua='CHAP_NHAN',1,0),CURRENT_TIMESTAMP)
FROM ho_so_thuc_tap h
JOIN tai_khoan unit_account ON unit_account.ten_dang_nhap=CONCAT('demo_donvi',LPAD(h.id_ho_so,2,'0'))
JOIN tai_khoan manager_account ON manager_account.ten_dang_nhap=CONCAT('demo_quanlytt',LPAD(h.id_ho_so,2,'0'))
JOIN tai_khoan instructor_account ON instructor_account.ten_dang_nhap=CONCAT('demo_huongdan',LPAD(h.id_ho_so,2,'0'))
CROSS JOIN (SELECT 'TU_CHOI' AS ket_qua UNION ALL SELECT 'CHAP_NHAN') outcome
WHERE h.id_ho_so BETWEEN 5 AND 9;

INSERT INTO nguoi_phu_trach_ho_so(id_ho_so,id_tai_khoan,vai_tro_thuc_tap,ngay_bat_dau,ngay_ket_thuc,trang_thai)
SELECT h.id_ho_so,t.id_tai_khoan,'NGUOI_QUAN_LY_THUC_TAP',h.ngay_bat_dau_thuc_te,h.ngay_ket_thuc_thuc_te,'HIEU_LUC'
FROM ho_so_thuc_tap h JOIN tai_khoan t ON t.ten_dang_nhap=CONCAT('demo_quanlytt',LPAD(h.id_ho_so,2,'0'))
WHERE h.id_ho_so BETWEEN 5 AND 9
UNION ALL
SELECT h.id_ho_so,t.id_tai_khoan,'NGUOI_HUONG_DAN',h.ngay_bat_dau_thuc_te,h.ngay_ket_thuc_thuc_te,'HIEU_LUC'
FROM ho_so_thuc_tap h JOIN tai_khoan t ON t.ten_dang_nhap=CONCAT('demo_huongdan',LPAD(h.id_ho_so,2,'0'))
WHERE h.id_ho_so BETWEEN 5 AND 9;

INSERT INTO van_ban_va_phien_ban(id_dot, id_ho_so, ma_van_ban, so_phien_ban, loai_van_ban, duong_dan_tep,
    ma_bam_tep, trang_thai, id_nguoi_dong_dau, ngay_dong_dau, ngay_gui, ngay_nhan_lai, noi_nhan)
SELECT n, n, CONCAT('VB-MAU-', LPAD(n, 3, '0')), 1, 'DE_CUONG', CONCAT('/tai-lieu/mau-', n, '.pdf'),
       SHA2(CONCAT('tai-lieu-mau-', n), 256), 'DA_PHAT_HANH', (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_admin'),
       '2025-08-20 08:00:00', '2025-08-20 09:00:00', NULL, CONCAT('Đơn vị thực tập mẫu ', n)
FROM so_mau;

INSERT INTO chu_ky_xac_nhan(id_phien_ban, id_nguoi_ky, vai_tro_ky, thoi_gian_ky, tham_chieu_chu_ky, trang_thai)
SELECT n, n, 'SINH_VIEN', '2025-08-19 10:00:00', CONCAT('chu-ky-mau-', n), 'HIEU_LUC'
FROM so_mau;

INSERT INTO de_cuong_thuc_tap(id_ho_so, id_phien_ban, muc_tieu, noi_dung, ket_qua_du_kien, trang_thai)
SELECT n, n, CONCAT('Mục tiêu đề cương ', n), CONCAT('Nội dung đề cương ', n),
       CONCAT('Kết quả dự kiến ', n), 'DA_XAC_NHAN'
FROM so_mau;

INSERT INTO lich_bieu_thuc_tap(id_de_cuong, tu_ngay, den_ngay, nhiem_vu, san_pham_du_kien, trang_thai)
SELECT n, DATE_ADD('2025-09-02', INTERVAL n WEEK), DATE_ADD('2025-09-08', INTERVAL n WEEK),
       CONCAT('Nhiệm vụ tuần ', n), CONCAT('Sản phẩm tuần ', n), 'HOAN_THANH'
FROM so_mau;

INSERT INTO nhat_ky_va_chuyen_can(id_lich, id_nguoi_xac_nhan, ngay, noi_dung, ket_qua,
    trang_thai_chuyen_can, gio_vao, gio_ra, minh_chung, nhan_xet, thoi_gian_xac_nhan)
SELECT n, (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_gv'), DATE_ADD('2025-09-10', INTERVAL n DAY), CONCAT('Nhật ký thực tập ', n),
       CONCAT('Hoàn thành nhiệm vụ ', n), 'CO_MAT',
       DATE_ADD('2025-09-10 08:00:00', INTERVAL n DAY), DATE_ADD('2025-09-10 17:00:00', INTERVAL n DAY),
       CONCAT('/minh-chung/mau-', n, '.pdf'), 'Đạt yêu cầu', '2025-09-20 17:30:00'
FROM so_mau;

INSERT INTO su_co_va_giam_sat(id_ho_so, id_nguoi_bao, id_nguoi_xu_ly, loai_su_kien, noi_dung,
    huong_xu_ly, trang_thai, ngay_ghi_nhan)
SELECT n, n, (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_ctsv'), 'GIAM_SAT', CONCAT('Nội dung giám sát ', n), CONCAT('Hướng xử lý ', n),
       'DA_XU_LY', '2025-10-01 09:00:00'
FROM so_mau;

INSERT INTO phieu_danh_gia(id_ho_so, id_nguoi_danh_gia, loai_phieu, nhan_xet_chung, ngay_nop, trang_thai)
SELECT n, (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_gv'), 'CHAM_DIEM', CONCAT('Nhận xét chung hồ sơ ', n), '2025-12-20 10:00:00', 'DA_XAC_NHAN'
FROM so_mau;

INSERT INTO tieu_chi_cham_diem(id_dot, ten_tieu_chi, diem_toi_da, trong_so, thu_tu)
SELECT n, CONCAT('Tiêu chí chấm điểm ', n), 10.00, 10.00, n
FROM so_mau;

INSERT INTO diem_theo_tieu_chi(id_phieu, id_tieu_chi, diem, nhan_xet)
SELECT n, n, 8.50, CONCAT('Điểm mẫu cho tiêu chí ', n)
FROM so_mau;

INSERT INTO ket_qua_thuc_tap(id_ho_so, diem_tong_ket, ket_luan, id_don_vi_xac_nhan,
    id_khoa_phe_duyet, id_dt_ghi_nhan, ngay_xac_nhan, ngay_phe_duyet, ngay_ghi_nhan, trang_thai)
SELECT n, 8.50, 'DAT', (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_gv'),
       (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_truongkhoa'),
       (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_pdt'), '2025-12-25 09:00:00', '2025-12-26 09:00:00',
       '2025-12-27 09:00:00', 'DA_GHI_NHAN'
FROM so_mau;

INSERT INTO lich_su_xu_ly(id_ho_so, id_phien_ban, id_dot, id_nguoi_xu_ly, buoc_xu_ly, hanh_dong,
    trang_thai_cu, trang_thai_moi, du_lieu_truoc, du_lieu_sau, ly_do, thoi_gian)
SELECT n, n, n, (SELECT id_tai_khoan FROM tai_khoan WHERE ten_dang_nhap='demo_pdt'), 'XET_DUYET', 'CAP_NHAT', 'CHO_DUYET', 'DANG_THUC_TAP',
       JSON_OBJECT('trang_thai', 'CHO_DUYET'), JSON_OBJECT('trang_thai', 'DANG_THUC_TAP'),
       CONCAT('Cập nhật mẫu ', n), '2025-09-01 08:00:00'
FROM so_mau;

DROP TEMPORARY TABLE so_mau;
COMMIT;

-- Ảnh trang chủ do quản trị viên quản lý (tối đa 5 ảnh được kiểm tra ở API).
CREATE TABLE IF NOT EXISTS `anh_trang_chu` (
  `id_anh` BIGINT NOT NULL AUTO_INCREMENT,
  `thu_tu` TINYINT NOT NULL,
  `du_lieu` LONGTEXT NOT NULL,
  `cap_nhat_luc` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id_anh`),
  UNIQUE KEY `uq_anh_trang_chu_thu_tu` (`thu_tu`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Thông báo/công văn hiển thị cho sinh viên sau khi được đăng.
CREATE TABLE IF NOT EXISTS `thong_bao_he_thong` (
  `id_thong_bao` BIGINT NOT NULL AUTO_INCREMENT,
  `tieu_de` VARCHAR(250) NOT NULL,
  `phan_loai` VARCHAR(50) NOT NULL,
  `noi_dung` TEXT NOT NULL,
  `ten_tep` VARCHAR(255) NULL,
  `du_lieu_tep` LONGTEXT NULL,
  `id_nguoi_dang` BIGINT NOT NULL,
  `ten_nguoi_dang` VARCHAR(150) NOT NULL,
  `da_dang` TINYINT(1) NOT NULL DEFAULT 1,
  `tao_luc` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id_thong_bao`),
  KEY `ix_thong_bao_he_thong_dang` (`da_dang`, `tao_luc`),
  CONSTRAINT `fk_thong_bao_he_thong_tai_khoan` FOREIGN KEY (`id_nguoi_dang`)
    REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Bảng kết quả giúp xác nhận dữ liệu mẫu đã được nạp.
SELECT 'don_vi_nha_truong' AS ten_bang, COUNT(*) AS so_dong FROM don_vi_nha_truong
UNION ALL SELECT 'don_vi_thuc_tap', COUNT(*) FROM don_vi_thuc_tap
UNION ALL SELECT 'tai_khoan', COUNT(*) FROM tai_khoan
UNION ALL SELECT 'vai_tro_theo_pham_vi', COUNT(*) FROM vai_tro_theo_pham_vi
UNION ALL SELECT 'sinh_vien', COUNT(*) FROM sinh_vien
UNION ALL SELECT 'ke_hoach_va_dot_thuc_tap', COUNT(*) FROM ke_hoach_va_dot_thuc_tap
UNION ALL SELECT 'xet_dieu_kien', COUNT(*) FROM xet_dieu_kien
UNION ALL SELECT 'chi_tiet_xet_dieu_kien', COUNT(*) FROM chi_tiet_xet_dieu_kien
UNION ALL SELECT 'ho_so_thuc_tap', COUNT(*) FROM ho_so_thuc_tap
UNION ALL SELECT 'nguoi_phu_trach_ho_so', COUNT(*) FROM nguoi_phu_trach_ho_so
UNION ALL SELECT 'van_ban_va_phien_ban', COUNT(*) FROM van_ban_va_phien_ban
UNION ALL SELECT 'chu_ky_xac_nhan', COUNT(*) FROM chu_ky_xac_nhan
UNION ALL SELECT 'de_cuong_thuc_tap', COUNT(*) FROM de_cuong_thuc_tap
UNION ALL SELECT 'lich_bieu_thuc_tap', COUNT(*) FROM lich_bieu_thuc_tap
UNION ALL SELECT 'nhat_ky_va_chuyen_can', COUNT(*) FROM nhat_ky_va_chuyen_can
UNION ALL SELECT 'su_co_va_giam_sat', COUNT(*) FROM su_co_va_giam_sat
UNION ALL SELECT 'phieu_danh_gia', COUNT(*) FROM phieu_danh_gia
UNION ALL SELECT 'tieu_chi_cham_diem', COUNT(*) FROM tieu_chi_cham_diem
UNION ALL SELECT 'diem_theo_tieu_chi', COUNT(*) FROM diem_theo_tieu_chi
UNION ALL SELECT 'ket_qua_thuc_tap', COUNT(*) FROM ket_qua_thuc_tap
UNION ALL SELECT 'lich_su_xu_ly', COUNT(*) FROM lich_su_xu_ly;

-- CẬP NHẬT TÀI KHOẢN NHÂN SỰ CHO DATABASE ĐÃ CÓ DỮ LIỆU CŨ
-- Nếu đã chạy dữ liệu mẫu trước đó, chỉ chạy riêng toàn bộ khối này.
-- Không chạy lại phần tạo bảng và dữ liệu mẫu phía trên trên database đã có dữ liệu.
USE quan_ly_thuc_tap;
SET @role_column_sql = IF(
  (SELECT COUNT(*) FROM information_schema.columns
   WHERE table_schema=DATABASE() AND table_name='tai_khoan' AND column_name='ma_vai_tro')=0,
  'ALTER TABLE tai_khoan ADD COLUMN ma_vai_tro ENUM(''SINH_VIEN'',''GIAO_VU'',''PHO_KHOA'',''TRUONG_KHOA'',''NHAN_VIEN_DAO_TAO'',''PHO_PHONG_DAO_TAO'',''NHAN_VIEN_CTSV'',''PHO_PHONG_CTSV'',''HANH_CHINH'',''BAN_GIAM_HIEU'',''GIANG_VIEN_HUONG_DAN'',''DON_VI_THUC_TAP'',''NGUOI_TIEP_NHAN'',''NGUOI_QUAN_LY_THUC_TAP'',''NGUOI_HUONG_DAN'',''QUAN_TRI'') NOT NULL DEFAULT ''SINH_VIEN'' AFTER mat_khau_bam',
  'SELECT 1'
);
PREPARE role_column_statement FROM @role_column_sql;
EXECUTE role_column_statement;
DEALLOCATE PREPARE role_column_statement;
START TRANSACTION;

INSERT IGNORE INTO tai_khoan(ten_dang_nhap, mat_khau_bam, ma_vai_tro, ho_ten, email, trang_thai)
VALUES
('demo_gv', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'GIANG_VIEN_HUONG_DAN', 'Giảng viên hướng dẫn mẫu', 'demo-gv@example.invalid', 'HOAT_DONG'),
('demo_pdt', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'NHAN_VIEN_DAO_TAO', 'Nhân viên phòng đào tạo mẫu', 'demo-pdt@example.invalid', 'HOAT_DONG'),
('demo_ctsv', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'NHAN_VIEN_CTSV', 'Nhân viên công tác sinh viên mẫu', 'demo-ctsv@example.invalid', 'HOAT_DONG'),
('demo_truongkhoa', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'TRUONG_KHOA', 'Trưởng khoa mẫu', 'demo-truongkhoa@example.invalid', 'HOAT_DONG'),
('demo_admin', '$2a$12$yNCV3d10zEN1DT8tAcsHx.27DlnxeuGRf6.mSBTDii9LxjOH4JCEG', 'QUAN_TRI', 'Quản trị viên mẫu', 'demo-admin@example.invalid', 'HOAT_DONG');

INSERT INTO vai_tro_theo_pham_vi(id_tai_khoan, id_don_vi, id_don_vi_tt, ma_vai_tro, hieu_luc_tu, hieu_luc_den)
SELECT t.id_tai_khoan,
       CASE t.ten_dang_nhap WHEN 'demo_pdt' THEN 2 WHEN 'demo_ctsv' THEN 3 ELSE 1 END,
       NULL,
       CASE t.ten_dang_nhap
         WHEN 'demo_gv' THEN 'GIANG_VIEN_HUONG_DAN'
         WHEN 'demo_pdt' THEN 'NHAN_VIEN_DAO_TAO'
         WHEN 'demo_ctsv' THEN 'NHAN_VIEN_CTSV'
         WHEN 'demo_truongkhoa' THEN 'TRUONG_KHOA'
         WHEN 'demo_admin' THEN 'QUAN_TRI'
       END,
       CURRENT_DATE, NULL
FROM tai_khoan t
WHERE t.ten_dang_nhap IN ('demo_gv','demo_pdt','demo_ctsv','demo_truongkhoa','demo_admin')
  AND NOT EXISTS (
      SELECT 1 FROM vai_tro_theo_pham_vi v
      WHERE v.id_tai_khoan=t.id_tai_khoan
        AND v.ma_vai_tro=CASE t.ten_dang_nhap
          WHEN 'demo_gv' THEN 'GIANG_VIEN_HUONG_DAN'
          WHEN 'demo_pdt' THEN 'NHAN_VIEN_DAO_TAO'
          WHEN 'demo_ctsv' THEN 'NHAN_VIEN_CTSV'
          WHEN 'demo_truongkhoa' THEN 'TRUONG_KHOA'
          WHEN 'demo_admin' THEN 'QUAN_TRI'
        END
  );

UPDATE tai_khoan t SET t.ma_vai_tro = COALESCE((
    SELECT v.ma_vai_tro FROM vai_tro_theo_pham_vi v
    WHERE v.id_tai_khoan=t.id_tai_khoan AND v.hieu_luc_tu<=CURRENT_DATE
      AND (v.hieu_luc_den IS NULL OR v.hieu_luc_den>=CURRENT_DATE)
    ORDER BY CASE v.ma_vai_tro WHEN 'QUAN_TRI' THEN 1 WHEN 'TRUONG_KHOA' THEN 2
      WHEN 'NHAN_VIEN_DAO_TAO' THEN 3 WHEN 'NHAN_VIEN_CTSV' THEN 4
      WHEN 'GIANG_VIEN_HUONG_DAN' THEN 5 WHEN 'SINH_VIEN' THEN 6 ELSE 7 END
    LIMIT 1
), t.ma_vai_tro)
WHERE t.id_tai_khoan > 0;

INSERT INTO nguoi_phu_trach_ho_so(id_ho_so, id_tai_khoan, vai_tro_thuc_tap, ngay_bat_dau, ngay_ket_thuc, trang_thai)
SELECT h.id_ho_so, t.id_tai_khoan, 'GIANG_VIEN_HUONG_DAN', CURRENT_DATE, NULL, 'HIEU_LUC'
FROM ho_so_thuc_tap h
JOIN tai_khoan t ON t.ten_dang_nhap='demo_gv'
WHERE NOT EXISTS (
    SELECT 1 FROM nguoi_phu_trach_ho_so p
    WHERE p.id_ho_so=h.id_ho_so AND p.id_tai_khoan=t.id_tai_khoan
      AND p.vai_tro_thuc_tap='GIANG_VIEN_HUONG_DAN' AND p.trang_thai='HIEU_LUC'
);

COMMIT;
