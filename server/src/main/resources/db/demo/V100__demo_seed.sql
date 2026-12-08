-- Demo seed data (profile demo ONLY, never executed in production)
-- DỮ LIỆU MẪU
-- ============================================================
-- DỮ LIỆU MẪU: phần dưới đây chạy sau khi tạo cấu trúc trong cùng file.
-- Chỉ chạy một lần trên database mới, trống. Chạy lại sẽ gặp khóa trùng.
-- Mật khẩu cho 10 tài khoản sinh viên và 5 tài khoản nhân sự mẫu là: Demo@12345
-- Lịch 10 đợt được tính từ ngày chạy script và đang mở đăng ký để tiện kiểm thử.
-- Hồ sơ mẫu có sẵn các trạng thái chờ bổ sung đơn vị, chờ duyệt và chờ tiếp nhận.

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
SELECT CONCAT(r.prefix,LPAD(m.n,2,'0')), (SELECT mat_khau_bam FROM tai_khoan WHERE ten_dang_nhap='demo_pdt'),
       r.role,CONCAT(r.label,' ',m.n),CONCAT(r.prefix,m.n,'@example.invalid'),'HOAT_DONG'
FROM so_mau m CROSS JOIN (
    SELECT 'demo_donvi' prefix,'DON_VI_THUC_TAP' role,'Đại diện đơn vị' label
    UNION ALL SELECT 'demo_tiepnhan','NGUOI_TIEP_NHAN','Người tiếp nhận'
    UNION ALL SELECT 'demo_quanlytt','NGUOI_QUAN_LY_THUC_TAP','Quản lý thực tập'
    UNION ALL SELECT 'demo_huongdan','NGUOI_HUONG_DAN','Người hướng dẫn'
) r;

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
       CASE t.ten_dang_nhap WHEN 'demo_phokhoa' THEN 1 WHEN 'demo_giaovu' THEN 1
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
