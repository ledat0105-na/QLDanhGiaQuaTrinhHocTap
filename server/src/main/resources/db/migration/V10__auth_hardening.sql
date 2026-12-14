-- Auth hardening: forced first-time password change, password age, login audit metadata, and password history (V10)
ALTER TABLE tai_khoan
    ADD COLUMN must_change_password TINYINT(1) NOT NULL DEFAULT 0,
    ADD COLUMN password_changed_at DATETIME NULL,
    ADD COLUMN last_login_at DATETIME NULL,
    ADD COLUMN last_login_ip VARCHAR(64) NULL,
    ADD COLUMN failed_since_last_login INT NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS lich_su_mat_khau (
    id_lich_su_mk BIGINT NOT NULL AUTO_INCREMENT,
    id_tai_khoan BIGINT NOT NULL,
    mat_khau_bam VARCHAR(255) NOT NULL,
    tao_luc DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id_lich_su_mk),
    KEY ix_lich_su_mk_tai_khoan (id_tai_khoan, tao_luc DESC, id_lich_su_mk DESC),
    CONSTRAINT fk_lich_su_mk_tai_khoan FOREIGN KEY (id_tai_khoan)
        REFERENCES tai_khoan (id_tai_khoan) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
