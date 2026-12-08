-- Đã thay thế bởi db/migration (Flyway); giữ lại để tham khảo, không xóa.
-- Bảng lưu thông báo bàn giao theo người nhận (Phương án 2)
-- Tách riêng khỏi thong_bao_he_thong (dùng cho thông báo công khai của MysqlPublicContentStore).

CREATE TABLE IF NOT EXISTS `thong_bao_ban_giao` (
  `id_thong_bao` BIGINT NOT NULL AUTO_INCREMENT,
  `id_nguoi_nhan` BIGINT NOT NULL,
  `vai_tro_nhan` VARCHAR(50) NOT NULL,
  `id_nguoi_gui` BIGINT NOT NULL,
  `ten_nguoi_gui` VARCHAR(150) NOT NULL,
  `loai_doi_tuong` VARCHAR(30) NOT NULL,
  `id_doi_tuong` BIGINT NOT NULL,
  `hanh_dong` VARCHAR(60) NOT NULL,
  `tieu_de` VARCHAR(250) NOT NULL,
  `noi_dung` TEXT NOT NULL,
  `da_doc` TINYINT(1) NOT NULL DEFAULT 0,
  `doc_luc` DATETIME NULL,
  `tao_luc` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id_thong_bao`),
  KEY `ix_tb_ban_giao_nhan` (`id_nguoi_nhan`, `da_doc`, `tao_luc`),
  CONSTRAINT `fk_tb_ban_giao_nhan` FOREIGN KEY (`id_nguoi_nhan`)
    REFERENCES `tai_khoan` (`id_tai_khoan`) ON DELETE RESTRICT ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
