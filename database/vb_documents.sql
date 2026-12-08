-- Đã thay thế bởi db/migration (Flyway); giữ lại để tham khảo, không xóa.
-- Run once for existing MySQL databases before starting the VB Socket module.
USE quan_ly_thuc_tap;
CREATE TABLE IF NOT EXISTS vb_document_state (
    id_ho_so BIGINT NOT NULL PRIMARY KEY,
    payload LONGTEXT NOT NULL,
    CONSTRAINT fk_vb_document_dossier FOREIGN KEY (id_ho_so)
        REFERENCES ho_so_thuc_tap(id_ho_so) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT chk_vb_document_json CHECK (JSON_VALID(payload))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
