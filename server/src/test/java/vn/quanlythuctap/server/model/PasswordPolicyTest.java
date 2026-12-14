package vn.quanlythuctap.server.model;

import org.junit.jupiter.api.Test;
import vn.quanlythuctap.server.model.PasswordPolicy.Context;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordPolicyTest {

    @Test
    void acceptsStrongPassphrasesWithoutRigidCharacterClassRules() {
        Context ctx = Context.ofAccount("sv202601", "Trần Minh Quân", "quan.tm@hcmut.edu.vn");

        // Toàn chữ thường + dấu gạch ngang, không ép buộc hoa/số/ký tự đặc biệt cứng nhắc
        assertThatCode(() -> PasswordPolicy.validate("ca-phe-sua-da-buoi-sang".toCharArray(), ctx))
                .doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("muathuhanoideplam".toCharArray(), ctx))
                .doesNotThrowAnyException();
        assertThatCode(() -> PasswordPolicy.validate("BienXanhCatTrang2026".toCharArray(), ctx))
                .doesNotThrowAnyException();
        // Đúng 10 ký tự và đúng 64 ký tự ASCII
        assertThatCode(() -> PasswordPolicy.validate("khonggianx".toCharArray(), ctx))
                .doesNotThrowAnyException();
        String len64 = "banchungta-hoc-tap-nghien-cuu-va-ren-luyen-moi-ngay-trong-truong";
        assertThat(len64.length()).isEqualTo(64);
        assertThat(len64.getBytes(StandardCharsets.UTF_8).length).isEqualTo(64);
        assertThatCode(() -> PasswordPolicy.validate(len64.toCharArray(), ctx))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsTooShortTooLongAndOver72Utf8Bytes() {
        assertThatThrownBy(() -> PasswordPolicy.validate("nganqua99".toCharArray(), Context.empty()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("tối thiểu 10");

        String len65 = "banchungta-hoc-tap-nghien-cuu-va-ren-luyen-moi-ngay-trong-truong!";
        assertThat(len65.length()).isEqualTo(65);
        assertThatThrownBy(() -> PasswordPolicy.validate(len65.toCharArray(), Context.empty()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("tối đa 64");

        // 30 ký tự tiếng Việt có dấu (<= 64 ký tự) nhưng vượt quá 72 byte UTF-8 (mỗi chữ 'ệ' 3 byte -> 90 byte)
        String vietnamese30 = "ệồữặểờựặểờựặểờựặểờựặểờựặểờựặểờ";
        assertThat(vietnamese30.length()).isEqualTo(30);
        assertThat(vietnamese30.getBytes(StandardCharsets.UTF_8).length).isGreaterThan(72);
        assertThatThrownBy(() -> PasswordPolicy.validate(vietnamese30.toCharArray(), Context.empty()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("72 byte UTF-8");

        // Mật khẩu tiếng Việt <= 72 byte UTF-8 vẫn được chấp nhận
        String vietnameseOk = "trời-mùa-thu-hà-nội-đẹp";
        assertThat(vietnameseOk.getBytes(StandardCharsets.UTF_8).length).isLessThanOrEqualTo(72);
        assertThatCode(() -> PasswordPolicy.validate(vietnameseOk.toCharArray(), Context.empty()))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsDemoDefaultCommonRepeatedAndSequentialPasswords() {
        assertThat(PasswordPolicy.commonPasswordCount()).isGreaterThanOrEqualTo(150);

        for (String demo : List.of("Demo@12345", "demo@12345", "DEMO@12345", "myDemo@12345!")) {
            assertThatThrownBy(() -> PasswordPolicy.validate(demo.toCharArray(), Context.empty()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("mặc định");
        }

        for (String common : List.of("password123", "Password123!", "matkhau1234", "sinhvien123", "quanlythuctap")) {
            assertThatThrownBy(() -> PasswordPolicy.validate(common.toCharArray(), Context.empty()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("phổ biến");
        }

        for (String repeated : List.of("aaaaaaaaaa", "ababababab", "123123123123")) {
            assertThatThrownBy(() -> PasswordPolicy.validate(repeated.toCharArray(), Context.empty()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("lặp");
        }

        for (String sequential : List.of("1234567890", "9876543210", "abcdefghij", "qwertyuiop", "my123456xy")) {
            assertThatThrownBy(() -> PasswordPolicy.validate(sequential.toCharArray(), Context.empty()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("tuần tự");
        }
    }

    @Test
    void rejectsPersonalInfoAndPasswordHistoryReuse() {
        String currentHash = Passwords.encode("mat-khau-hien-tai-hop-le".toCharArray());
        String olderHash = Passwords.encode("khong-gian-xanh-mua-xuan".toCharArray());
        Context ctx = Context.forChange(
                "hailn_sv01",
                "Nguyễn Văn Hải",
                "hai.nguyen@university.edu.vn",
                currentHash,
                List.of(olderHash)
        );

        assertThatThrownBy(() -> PasswordPolicy.validate("my-hailn_sv01-pass".toCharArray(), ctx))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("tên đăng nhập");

        assertThatThrownBy(() -> PasswordPolicy.validate("hai.nguyen-2026".toCharArray(), ctx))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("email");

        assertThatThrownBy(() -> PasswordPolicy.validate("nguyenvanhai2026".toCharArray(), ctx))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("họ tên");

        assertThatThrownBy(() -> PasswordPolicy.validate("mat-khau-hien-tai-hop-le".toCharArray(), ctx))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("hiện tại");

        assertThatThrownBy(() -> PasswordPolicy.validate("khong-gian-xanh-mua-xuan".toCharArray(), ctx))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("gần đây");
    }

    @Test
    void generatesRandomTemporaryPasswordsPassingPolicy() {
        char[] first = PasswordPolicy.generateTemporaryPassword();
        char[] second = PasswordPolicy.generateTemporaryPassword();

        assertThat(first.length).isEqualTo(16);
        assertThat(second.length).isEqualTo(16);
        assertThat(new String(first)).isNotEqualTo(new String(second));
        assertThatCode(() -> PasswordPolicy.validate(first, Context.empty())).doesNotThrowAnyException();
        assertThatCode(() -> Passwords.validate(first)).doesNotThrowAnyException();
    }

    @Test
    void demoDefaultsDisableAutomaticEnforcementWhileProductionEnablesIt() {
        AuthHardeningConfig demo = AuthHardeningConfig.demoDefaults();
        assertThat(demo.passwordPolicyEnabled()).isFalse();
        assertThat(demo.forcePasswordChangeEnabled()).isFalse();
        assertThat(demo.progressiveLockoutEnabled()).isFalse();
        assertThat(demo.passwordMaxAgeDays()).isZero();

        AuthHardeningConfig prod = AuthHardeningConfig.productionDefaults();
        assertThat(prod.passwordPolicyEnabled()).isTrue();
        assertThat(prod.forcePasswordChangeEnabled()).isTrue();
        assertThat(prod.progressiveLockoutEnabled()).isTrue();
        assertThat(prod.passwordHistorySize()).isEqualTo(5);
        assertThat(prod.passwordMaxAgeDays()).isZero();
    }

    @Test
    void loadsExternalCommonPasswordBlocklistMergedWithBuiltinDefaults() throws Exception {
        int builtinCount = PasswordPolicy.builtinCommonPasswordCount();
        java.nio.file.Path extFile = java.nio.file.Files.createTempFile("ext-blocklist-", ".txt");
        try {
            java.nio.file.Files.writeString(extFile, """
                    # Danh sach mo rong ngoai repo
                    CustomLeakedCampus2026
                    truong-dai-hoc-ro-ri-99
                    """);
            int mergedCount = PasswordPolicy.reloadBlocklistFromPath(extFile);
            assertThat(mergedCount).isGreaterThanOrEqualTo(builtinCount + 2);

            // Chặn cả mục mới từ tệp ngoài (không phân biệt hoa thường) lẫn mục mặc định có sẵn
            assertThatThrownBy(() -> PasswordPolicy.validate("customleakedcampus2026".toCharArray(), Context.empty()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("phổ biến");
            assertThatThrownBy(() -> PasswordPolicy.validate("truong-dai-hoc-ro-ri-99".toCharArray(), Context.empty()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("phổ biến");
            assertThatThrownBy(() -> PasswordPolicy.validate("password123".toCharArray(), Context.empty()))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("phổ biến");

            // Cụm mật khẩu mạnh không có trong danh sách vẫn qua bình thường
            assertThatCode(() -> PasswordPolicy.validate("con-song-chay-em-dem-buoi-chieu".toCharArray(), Context.empty()))
                    .doesNotThrowAnyException();

            // Đường dẫn không tồn tại bị từ chối rõ ràng
            assertThatThrownBy(() -> PasswordPolicy.reloadBlocklistFromPath(extFile.resolveSibling("khong-ton-tai-xyz.txt")))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Không đọc được");
        } finally {
            PasswordPolicy.reloadBlocklistFromPath(null);
            java.nio.file.Files.deleteIfExists(extFile);
        }
        assertThat(PasswordPolicy.commonPasswordCount()).isEqualTo(builtinCount);
    }
}
