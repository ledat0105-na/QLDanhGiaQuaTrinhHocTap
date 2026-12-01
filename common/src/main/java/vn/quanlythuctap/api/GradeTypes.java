package vn.quanlythuctap.api;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

/** HAI Socket DTOs. A null score is missing; zero is a valid score. */
public final class GradeTypes {
    private GradeTypes() {}
    public record Group(long roundId, long advisorId, String name) implements Serializable {
        @Override public String toString() { return name; }
    }
    public record Component(String name, BigDecimal maximum, BigDecimal weight) implements Serializable {}
    public record DraftRow(long dossierId, List<BigDecimal> scores, String comments) implements Serializable {}
    public record Row(long dossierId, String studentCode, String studentName, List<BigDecimal> scores,
                      String comments, BigDecimal total) implements Serializable {}
    public record Event(long accountId, String name, String action, String at, long revision) implements Serializable {}
    public record Sheet(long revision, String status, List<Component> components, List<DraftRow> drafts,
                        List<Event> history) implements Serializable {
        public static Sheet empty() { return new Sheet(0, "NHAP", List.of(), List.of(), List.of()); }
    }
    public record View(Group group, Sheet sheet, List<Row> rows) implements Serializable {}
    public record Reply(boolean success, String message, Object data) implements Serializable {}
}
