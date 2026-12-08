-- Additive migration: run after the main schema. Does not reset existing records.
CREATE TABLE IF NOT EXISTS luong_ban_giao (
    resource_key VARCHAR(100) NOT NULL PRIMARY KEY,
    payload LONGTEXT NOT NULL,
    CONSTRAINT ck_luong_ban_giao_json CHECK(JSON_VALID(payload))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Extend verification outcomes without changing the meaning of existing rows.
ALTER TABLE xet_duyet_ho_so_thuc_tap MODIFY ket_qua VARCHAR(40) NOT NULL;

-- New workflow document types and explicit return states. Existing data is preserved.
ALTER TABLE van_ban_va_phien_ban MODIFY loai_van_ban VARCHAR(40) NOT NULL, MODIFY trang_thai VARCHAR(40) NOT NULL;
