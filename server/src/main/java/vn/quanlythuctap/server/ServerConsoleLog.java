package vn.quanlythuctap.server;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Bộ đệm vòng lưu nhật ký thao tác thời gian thực trên TCP Socket Server để Quản trị viên theo dõi. */
public final class ServerConsoleLog {
    public record Entry(long seq, String time, String peer, String action,
                        int code, boolean ok, String statusText, long elapsedMs) {}

    private static final int MAX_ENTRIES = 500;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Deque<Entry> BUFFER = new ArrayDeque<>(MAX_ENTRIES);
    private static long nextSeq = 1;

    private ServerConsoleLog() {}

    public static synchronized Entry record(String peer, String action, int code, boolean ok,
                                            String statusText, long elapsedMs) {
        Entry entry = new Entry(nextSeq++, LocalTime.now().format(TIME_FMT),
                peer, action, code, ok, statusText, elapsedMs);
        if (BUFFER.size() >= MAX_ENTRIES) BUFFER.removeFirst();
        BUFFER.addLast(entry);
        return entry;
    }

    public static synchronized List<Entry> listSince(long sinceSeq) {
        List<Entry> result = new ArrayList<>();
        for (Entry e : BUFFER) {
            if (e.seq() > sinceSeq) result.add(e);
        }
        return result;
    }

    public static synchronized void clear() {
        BUFFER.clear();
    }
}
