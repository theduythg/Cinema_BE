package com.example.goldenticketnew.config;

import com.example.goldenticketnew.dtos.FieldRequestError;
import com.example.goldenticketnew.enums.ResponseCode;
import com.example.goldenticketnew.exception.BadRequestException;
import com.example.goldenticketnew.exception.InternalException;
import com.example.goldenticketnew.exception.ResourceNotFoundException;
import com.example.goldenticketnew.payload.response.ResponseBase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.stream.Collectors;

@RestControllerAdvice
public class BaseExceptionController extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(BaseExceptionController.class);

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<?> handleAccessDenied() {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ResponseBase<>(1, "Bạn không có quyền thực hiện thao tác này."));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<?> handleAuthentication() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new ResponseBase<>(1, "Xác thực thất bại. Vui lòng kiểm tra thông tin đăng nhập."));
    }

    @ExceptionHandler({BadRequestException.class, InternalException.class})
    public ResponseEntity<?> handleBadRequest(RuntimeException e) {
        return ResponseEntity.badRequest().body(new ResponseBase<>(1, e.getMessage()));
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<?> handleNotFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ResponseBase<>(1, "Không tìm thấy dữ liệu yêu cầu."));
    }

    @ExceptionHandler(DateTimeParseException.class)
    public ResponseEntity<?> handleInvalidDateTime() {
        return ResponseEntity.badRequest().body(new ResponseBase<>(1, "Ngày hoặc giờ không hợp lệ."));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<?> handleResponseStatus(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatus()).body(new ResponseBase<>(1, e.getReason()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handleUnexpectedException(Exception e) {
        log.error("Lỗi khi xử lý yêu cầu", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ResponseBase<>(1, "Máy chủ gặp lỗi. Vui lòng thử lại sau."));
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception e, Object body, HttpHeaders headers, HttpStatus status, WebRequest request) {
        if (body == null) {
            String message = status.is5xxServerError()
                    ? "Máy chủ gặp lỗi. Vui lòng thử lại sau."
                    : "Yêu cầu không hợp lệ.";
            body = new ResponseBase<>(1, message);
        }
        return super.handleExceptionInternal(e, body, headers, status, request);
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatus status, WebRequest request) {
        List<FieldRequestError.Error> errors = e.getBindingResult().getAllErrors().stream()
                .map(error -> new FieldRequestError.Error(
                        error instanceof FieldError ? ((FieldError) error).getField() : error.getObjectName(),
                        error.getDefaultMessage()))
                .collect(Collectors.toList());
        String message = e.getBindingResult().getAllErrors().stream()
                .map(error -> error.getDefaultMessage())
                .filter(msg -> msg != null && !msg.isEmpty())
                .findFirst().orElse("Thông tin nhập không hợp lệ!");
        return handleExceptionInternal(e,
                new ResponseBase<>(new FieldRequestError(errors), ResponseCode.INVALID_PARAM.getCode(), message),
                headers, status, request);
    }

    @ExceptionHandler(PropertyReferenceException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ResponseBase<FieldRequestError.Error> handlePropertyReferenceException(PropertyReferenceException e) {
        return new ResponseBase<>(
                new FieldRequestError.Error(e.getPropertyName(), String.format("Field %s is not accepted", e.getPropertyName())),
                ResponseCode.INVALID_PARAM.getCode(),
                ResponseCode.INVALID_PARAM.getMessage()
        );
    }
}
