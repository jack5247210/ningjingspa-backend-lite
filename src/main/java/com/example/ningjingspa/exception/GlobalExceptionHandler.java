package com.example.ningjingspa.exception;

import com.example.ningjingspa.res.BasicRes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<BasicRes> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(new BasicRes(400, ex.getMessage()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<BasicRes> handleAccessDenied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(new BasicRes(403, "沒有權限執行此操作"));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<BasicRes> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(new BasicRes(413, "上傳檔案大小超過限制"));
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<BasicRes> handleRuntime(RuntimeException ex) {
        log.warn("Business runtime error: {}", ex.getMessage());
        return ResponseEntity.badRequest().body(new BasicRes(400, ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<BasicRes> handleGeneral(Exception ex) {
        log.error("Unhandled server exception", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new BasicRes(500, "系統忙碌中，請稍後再試"));
    }
}
