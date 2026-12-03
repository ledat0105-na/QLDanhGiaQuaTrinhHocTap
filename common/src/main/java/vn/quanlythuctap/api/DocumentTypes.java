package vn.quanlythuctap.api;

import java.io.Serializable;
import java.util.List;

/** DTOs shared by the VB Socket server and Swing client. Times use ISO-8601. */
public final class DocumentTypes {
    private DocumentTypes() {}
    public record Template(String type, String name, String title, String objectives,
                           String content, String expectedResults) implements Serializable {}
    public record Draft(String type, String title, String objectives, String content,
                        String expectedResults, String recipient,Integer copies,String appendices) implements Serializable {
        public Draft(String type,String title,String objectives,String content,String expectedResults,String recipient){this(type,title,objectives,content,expectedResults,recipient,1,"");}
    }
    public record Signature(long accountId, String name, String role, String signedAt,
                            String contentHash) implements Serializable {}
    public record Event(long accountId, String name, String action, String at) implements Serializable {}
    public record Version(long dossierId, String code, int revision, String type, String title,
                          String objectives, String content, String expectedResults, String recipient,
                          String contentHash, String status, long createdBy, String createdAt,
                          List<Signature> signatures, Long stampedBy, String stampedAt,
                          String issuedAt, String returnedAt, List<Event> history) implements Serializable {
        @Override public String toString() { return code + " / v" + revision + " · " + status; }
    }
    public record Reply(boolean success, String message, Object data) implements Serializable {}
}
