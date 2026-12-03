package vn.quanlythuctap.server.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public final class DemoPublicContentStore implements PublicContentStore {
    private final ArrayList<String> slides = new ArrayList<>();
    private final ArrayList<Notice> notices = new ArrayList<>();
    private long nextId = 1;

    public DemoPublicContentStore() {
        notices.add(new Notice(nextId++, "Hướng dẫn theo dõi hồ sơ thực tập", "HƯỚNG DẪN",
                "Sinh viên đăng nhập để xem trạng thái tiếp nhận, kết quả học tập và thông báo của nhà trường.",
                null, null, "Phòng Đào tạo", LocalDateTime.now().toString()));
        notices.add(new Notice(nextId++, "Cổng thông tin sinh viên DAU", "THÔNG BÁO",
                "Các thông tin mới sẽ được cập nhật tại mục Thông báo sau khi đơn vị phụ trách đăng tải.",
                null, null, "Phòng Công tác sinh viên", LocalDateTime.now().toString()));
    }

    @Override public synchronized List<String> listHeroSlides() { return List.copyOf(slides); }

    @Override public synchronized void replaceHeroSlides(List<String> imageDataUrls) {
        slides.clear();
        slides.addAll(imageDataUrls);
    }

    @Override public synchronized List<Notice> listNotices(boolean publishedOnly) {
        return List.copyOf(notices);
    }

    @Override public synchronized Notice publishNotice(long authorId, String authorName, String title,
                                                         String category, String content, String attachmentName,
                                                         String attachmentDataUrl) {
        Notice notice = new Notice(nextId++, title, category, content, attachmentName,
                attachmentDataUrl, authorName, LocalDateTime.now().toString());
        notices.add(0, notice);
        return notice;
    }
}
