-- Đã thay thế bởi db/migration (Flyway); giữ lại để tham khảo, không xóa.
-- Additive migration: run after the main schema. Does not reset existing records.
USE quan_ly_thuc_tap;
CREATE TABLE IF NOT EXISTS luong_ban_giao (
    resource_key VARCHAR(100) NOT NULL PRIMARY KEY,
    payload LONGTEXT NOT NULL,
    CONSTRAINT ck_luong_ban_giao_json CHECK(JSON_VALID(payload))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Extend verification outcomes without changing the meaning of existing rows.
ALTER TABLE xet_duyet_ho_so_thuc_tap MODIFY ket_qua VARCHAR(40) NOT NULL;

-- Optional demo principal; reuses the existing demo password hash, never a database password.
INSERT INTO tai_khoan(ten_dang_nhap,mat_khau_bam,ma_vai_tro,ho_ten,email,trang_thai)
SELECT 'demo_bgh',mat_khau_bam,'BAN_GIAM_HIEU','Ban Giám hiệu mẫu','demo-bgh@example.invalid','HOAT_DONG'
FROM tai_khoan WHERE ten_dang_nhap='demo_pdt'
AND NOT EXISTS(SELECT 1 FROM tai_khoan b WHERE b.ten_dang_nhap='demo_bgh');
INSERT INTO vai_tro_theo_pham_vi(id_tai_khoan,id_don_vi,id_don_vi_tt,ma_vai_tro,hieu_luc_tu,hieu_luc_den)
SELECT t.id_tai_khoan,NULL,NULL,'BAN_GIAM_HIEU',CURRENT_DATE,NULL FROM tai_khoan t WHERE t.ten_dang_nhap='demo_bgh'
AND NOT EXISTS(SELECT 1 FROM vai_tro_theo_pham_vi v WHERE v.id_tai_khoan=t.id_tai_khoan AND v.ma_vai_tro='BAN_GIAM_HIEU');

-- Align the optional faculty-clerk fixture with demo01 and the sample faculty head.
UPDATE vai_tro_theo_pham_vi v JOIN tai_khoan t ON t.id_tai_khoan=v.id_tai_khoan SET v.id_don_vi=1 WHERE t.ten_dang_nhap='demo_giaovu' AND v.ma_vai_tro='GIAO_VU';

-- New workflow document types and explicit return states. Existing data is preserved.
ALTER TABLE van_ban_va_phien_ban MODIFY loai_van_ban VARCHAR(40) NOT NULL, MODIFY trang_thai VARCHAR(40) NOT NULL;
