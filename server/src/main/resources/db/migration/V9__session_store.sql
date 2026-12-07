-- Persistent session store table with TTL and revocation (Phase 3d)
CREATE TABLE IF NOT EXISTS phien_dang_nhap (
    token_hash CHAR(64) NOT NULL PRIMARY KEY,
    id_tai_khoan BIGINT NOT NULL,
    het_han_luc DATETIME NOT NULL,
    da_thu_hoi TINYINT(1) NOT NULL DEFAULT 0,
    tao_luc DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY ix_phien_tai_khoan (id_tai_khoan, da_thu_hoi),
    KEY ix_phien_het_han (het_han_luc),
    CONSTRAINT fk_phien_tai_khoan FOREIGN KEY (id_tai_khoan)
        REFERENCES tai_khoan (id_tai_khoan) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
