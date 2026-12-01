package vn.quanlythuctap.server.controller;

import java.sql.SQLException;
import java.rmi.RemoteException;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.server.ResponseStatusException;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;

@RestControllerAdvice
public final class ApiExceptionHandler {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<?> status(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(error(e.getReason()));
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<?> business(BusinessException e) {
        return ResponseEntity.badRequest().body(error(e.getMessage()));
    }

    @ExceptionHandler(ConflictException.class)
    ResponseEntity<?> conflict(ConflictException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(error(e.getMessage()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<?> unreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest().body(error("Dữ liệu JSON không hợp lệ hoặc sai định dạng ngày (yyyy-MM-dd)."));
    }

    @ExceptionHandler(SQLException.class)
    ResponseEntity<?> sql(SQLException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(error("Không thể truy cập cơ sở dữ liệu. Kiểm tra MySQL và cấu hình kết nối."));
    }

    @ExceptionHandler(RemoteException.class)
    ResponseEntity<?> remote(RemoteException e) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(error("Dịch vụ đang bận. Vui lòng thử lại."));
    }

    private Map<String, Object> error(String message) {
        return Map.of("time", Instant.now().toString(), "message", message == null ? "Yêu cầu không hợp lệ." : message);
    }
}
