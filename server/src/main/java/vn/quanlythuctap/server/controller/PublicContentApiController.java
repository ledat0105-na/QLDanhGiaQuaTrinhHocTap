package vn.quanlythuctap.server.controller;

import java.rmi.RemoteException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.server.model.PublicContentStore;
import vn.quanlythuctap.server.model.PublicContentStore.Notice;

@RestController
@RequestMapping("/api")
public final class PublicContentApiController {
    public record SlidesRequest(List<String> images) {}
    public record NoticeRequest(String title, String category, String content,
                                String attachmentName, String attachmentDataUrl) {}

    private static final String IMAGE_DATA_URL = "^data:image/(?:jpeg|png|webp);base64,[A-Za-z0-9+/]+={0,2}$";
    private static final String FILE_DATA_URL = "^data:(?:application/pdf|image/(?:jpeg|png|webp));base64,[A-Za-z0-9+/]+={0,2}$";
    private static final List<String> PUBLISH_ROLES = List.of("QUAN_TRI", "NHAN_VIEN_CTSV", "PHO_PHONG_CTSV",
            "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO");

    private final PublicContentStore content;
    private final InternshipController sessions;

    public PublicContentApiController(PublicContentStore content, InternshipController sessions) {
        this.content = content;
        this.sessions = sessions;
    }

    @GetMapping("/public/slides")
    public List<String> publicSlides() throws SQLException { return content.listHeroSlides(); }

    @PutMapping("/public/slides")
    public List<String> replaceSlides(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @RequestBody SlidesRequest request) throws RemoteException, SQLException {
        Session user = current(authorization);
        requireRole(user, "QUAN_TRI");
        List<String> images = request == null || request.images() == null ? List.of() : new ArrayList<>(request.images());
        if (images.size() > 5) throw badRequest("Chỉ được đăng tối đa 5 ảnh.");
        for (String image : images) {
            if (image == null || image.length() > 2_800_000 || !image.matches(IMAGE_DATA_URL))
                throw badRequest("Ảnh cần là JPG, PNG hoặc WebP và không vượt quá 2 MB sau khi nén.");
        }
        content.replaceHeroSlides(images);
        return content.listHeroSlides();
    }

    @GetMapping("/thong-bao")
    public List<Notice> notices(@RequestHeader(value = "Authorization", required = false) String authorization)
            throws RemoteException, SQLException {
        Session user = current(authorization);
        return content.listNotices("SINH_VIEN".equals(user.role()));
    }

    @PostMapping("/thong-bao")
    public Notice publishNotice(@RequestHeader(value = "Authorization", required = false) String authorization,
                                @RequestBody NoticeRequest request) throws RemoteException, SQLException {
        Session user = current(authorization);
        requireRole(user, PUBLISH_ROLES.toArray(String[]::new));
        if (request == null || blank(request.title()) || blank(request.content()))
            throw badRequest("Nhập tiêu đề và nội dung thông báo.");
        String title = request.title().trim();
        String category = blank(request.category()) ? "THÔNG BÁO" : request.category().trim();
        String body = request.content().trim();
        if (title.length() > 250 || category.length() > 50 || body.length() > 10000)
            throw badRequest("Tiêu đề tối đa 250, loại thông báo 50 và nội dung 10.000 ký tự.");
        String name = request.attachmentName() == null ? null : request.attachmentName().trim();
        String data = request.attachmentDataUrl();
        if ((name == null || name.isBlank()) != (data == null || data.isBlank()))
            throw badRequest("Tệp đính kèm cần có cả tên tệp và dữ liệu.");
        if (name != null && (!name.matches("[\\p{L}\\p{N}._ -]{1,255}") || data.length() > 4_000_000
                || !data.matches(FILE_DATA_URL)))
            throw badRequest("Tệp đính kèm cần là PDF, JPG, PNG hoặc WebP và không vượt quá 3 MB.");
        return content.publishNotice(user.accountId(), user.name(), title, category, body, name, data);
    }

    private Session current(String authorization) throws RemoteException {
        try {
            return sessions.currentSession(AuthApiController.token(authorization));
        } catch (BusinessException error) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, error.getMessage());
        }
    }

    private static void requireRole(Session user, String... allowed) {
        for (String role : allowed) if (role.equals(user.role())) return;
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản không có quyền thực hiện thao tác này.");
    }

    private static boolean blank(String value) { return value == null || value.isBlank(); }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
