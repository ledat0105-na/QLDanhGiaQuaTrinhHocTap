package vn.quanlythuctap.api;

import java.io.Serial;

public final class ConflictException extends Exception {
    @Serial private static final long serialVersionUID = 1L;
    public ConflictException(String message) { super(message); }
}
