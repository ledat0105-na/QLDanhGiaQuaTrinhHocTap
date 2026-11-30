package vn.quanlythuctap.api;

import java.io.Serial;

public final class BusinessException extends Exception {
    @Serial private static final long serialVersionUID = 1L;
    public BusinessException(String message) { super(message); }
}
