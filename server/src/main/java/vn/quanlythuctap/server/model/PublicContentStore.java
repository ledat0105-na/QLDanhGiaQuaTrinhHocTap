package vn.quanlythuctap.server.model;

import java.sql.SQLException;
import java.util.List;

public interface PublicContentStore {
    record Notice(long id, String title, String category, String content, String attachmentName,
                  String attachmentDataUrl, String authorName, String createdAt) {}

    List<String> listHeroSlides() throws SQLException;
    void replaceHeroSlides(List<String> imageDataUrls) throws SQLException;
    List<Notice> listNotices(boolean publishedOnly) throws SQLException;
    Notice publishNotice(long authorId, String authorName, String title, String category,
                         String content, String attachmentName, String attachmentDataUrl) throws SQLException;
}
