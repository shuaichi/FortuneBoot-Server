package com.fortuneboot.infrastructure.exception;

import com.fortuneboot.common.core.dto.ResponseDTO;
import com.fortuneboot.common.exception.ApiException;
import com.fortuneboot.common.exception.error.ErrorCode;
import com.fortuneboot.common.exception.error.ErrorCode.Business;
import com.fortuneboot.common.exception.error.ErrorCode.Client;
import com.fortuneboot.common.exception.error.ErrorCode.Internal;
import com.google.common.util.concurrent.UncheckedExecutionException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

/**
 * 全局异常处理器
 *
 * @author valarchie
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionInterceptor {

    /**
     * 权限校验异常
     */
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseDTO<?> handleAccessDeniedException(AccessDeniedException e, HttpServletRequest request) {
        log.error("请求地址'{}',权限校验失败'{}'", request != null ? request.getRequestURI() : "", e.getMessage());
        return ResponseDTO.fail(new ApiException(Business.PERMISSION_NOT_ALLOWED_TO_OPERATE));
    }

    /**
     * 请求方式不支持
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseDTO<?> handleHttpRequestMethodNotSupported(HttpRequestMethodNotSupportedException e,
        HttpServletRequest request) {
        log.error("请求地址'{}',不支持'{}'请求", request != null ? request.getRequestURI() : "", e.getMethod());
        return ResponseDTO.fail(new ApiException(Client.COMMON_REQUEST_METHOD_INVALID, e.getMethod()));
    }

    /**
     * 上传文件大小超出容器 Multipart 阈值
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseDTO<?> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException e,
                                                               HttpServletRequest request) {
        long maxMb = e.getMaxUploadSize() > 0 ? Math.max(1L, e.getMaxUploadSize() / (1024 * 1024)) : 5L;
        log.warn("请求地址'{}',上传文件超出最大限制: {}", request != null ? request.getRequestURI() : "", e.getMessage());
        return ResponseDTO.fail(new ApiException(Business.UPLOAD_FILE_SIZE_EXCEED_MAX_SIZE, maxMb));
    }

    /**
     * 方法级参数约束校验异常（@Validated 控制器上的 @Positive / @NotNull / @NotEmpty 等）
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseDTO<?> handleConstraintViolationException(ConstraintViolationException e,
                                                             HttpServletRequest request) {
        String message = e.getConstraintViolations() == null
                ? "请求参数校验失败"
                : e.getConstraintViolations().stream()
                        .map(ConstraintViolation::getMessage)
                        .filter(msg -> msg != null && !msg.isBlank())
                        .findFirst()
                        .orElse("请求参数校验失败");
        log.warn("请求地址'{}',参数约束校验失败: {}", request != null ? request.getRequestURI() : "", message);
        return ResponseDTO.fail(new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, message));
    }

    /**
     * Spring MVC 内置方法参数验证异常（HandlerMethodValidationException）
     */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseDTO<?> handleHandlerMethodValidationException(HandlerMethodValidationException e,
                                                                 HttpServletRequest request) {
        String message = e.getAllErrors().stream()
                .map(MessageSourceResolvable::getDefaultMessage)
                .filter(msg -> msg != null && !msg.isBlank())
                .findFirst()
                .orElse("请求参数校验失败");
        log.warn("请求地址'{}',方法参数校验失败: {}", request != null ? request.getRequestURI() : "", message);
        return ResponseDTO.fail(new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, message));
    }

    /**
     * 必填请求参数缺失、参数类型不匹配或请求体 JSON 反序列化异常
     */
    @ExceptionHandler({
            MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class,
            MethodArgumentTypeMismatchException.class,
            HttpMessageNotReadableException.class,
            HttpMediaTypeNotSupportedException.class
    })
    public ResponseDTO<?> handleBadRequestBindingException(Exception e, HttpServletRequest request) {
        String message = switch (e) {
            case MissingServletRequestParameterException ex -> "缺少必填参数: " + ex.getParameterName();
            case MissingServletRequestPartException ex -> "缺少必填分片: " + ex.getRequestPartName();
            case MethodArgumentTypeMismatchException ex -> "参数类型不合法: " + ex.getName();
            case HttpMessageNotReadableException ignored -> "请求体JSON格式不合法";
            case HttpMediaTypeNotSupportedException ex -> "不支持的Content-Type: " + ex.getContentType();
            default -> "请求参数格式不合法";
        };
        log.warn("请求地址'{}',请求参数解析失败: {}", request != null ? request.getRequestURI() : "", e.getMessage());
        return ResponseDTO.fail(new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, message));
    }

    /**
     * 业务异常
     */
    @ExceptionHandler(ApiException.class)
    public ResponseDTO<?> handleServiceException(ApiException e) {
        log.error(e.getMessage(), e);
        return ResponseDTO.fail(e, e.getPayload());
    }

    /**
     * 静态资源或未知接口路径不存在（避免被泛化 Exception 吞没为 500 系统内部异常）
     */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseDTO<?> handleNoResourceFoundException(NoResourceFoundException e, HttpServletRequest request) {
        log.warn("请求地址'{}',资源不存在: {}", request != null ? request.getRequestURI() : "", e.getResourcePath());
        return ResponseDTO.fail(new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "请求的资源不存在"));
    }

    /**
     * 非法参数异常（映射为客户端参数错误而非 500 系统内部异常，且不向外部暴露内部堆栈细节）
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseDTO<?> handleIllegalArgumentException(IllegalArgumentException e, HttpServletRequest request) {
        log.warn("请求地址'{}',非法参数异常: {}", request != null ? request.getRequestURI() : "", e.getMessage());
        return ResponseDTO.fail(new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, "请求参数不合法"));
    }

    /**
     * 捕获缓存类当中的错误
     */
    @ExceptionHandler(UncheckedExecutionException.class)
    public ResponseDTO<?> handleServiceException(UncheckedExecutionException e) {
        log.error(e.getMessage(), e);
        return ResponseDTO.fail(new ApiException(Internal.GET_CACHE_FAILED, "缓存读取失败"));
    }

    /**
     * 拦截未知的运行时异常
     */
    @ExceptionHandler(RuntimeException.class)
    public ResponseDTO<?> handleRuntimeException(RuntimeException e, HttpServletRequest request) {
        String errorMsg = String.format("请求地址'%s',发生未知异常.", request != null ? request.getRequestURI() : "");
        log.error(errorMsg, e);
        return ResponseDTO.fail(new ApiException(Internal.INTERNAL_ERROR, "系统内部异常"));
    }

    /**
     * 系统异常
     */
    @ExceptionHandler(Exception.class)
    public ResponseDTO<?> handleException(Exception e, HttpServletRequest request) {
        String errorMsg = String.format("请求地址'%s',发生未知异常.", request != null ? request.getRequestURI() : "");
        log.error(errorMsg, e);
        return ResponseDTO.fail(new ApiException(Internal.INTERNAL_ERROR, "系统内部异常"));
    }

    /**
     * 自定义验证异常
     */
    @ExceptionHandler(BindException.class)
    public ResponseDTO<?> handleBindException(BindException e) {
        log.warn("参数绑定校验失败: {}", e.getMessage());
        List<ObjectError> allErrors = e.getAllErrors();
        String message = allErrors.isEmpty() ? "请求参数校验失败" : allErrors.getFirst().getDefaultMessage();
        return ResponseDTO.fail(new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, message));
    }

    /**
     * 自定义验证异常
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseDTO<?> handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
        log.warn("请求体参数校验失败: {}", e.getMessage());
        FieldError fieldError = e.getBindingResult().getFieldError();
        List<ObjectError> allErrors = e.getBindingResult().getAllErrors();
        String message = fieldError != null
                ? fieldError.getDefaultMessage()
                : (allErrors.isEmpty() ? "请求参数校验失败" : allErrors.getFirst().getDefaultMessage());
        return ResponseDTO.fail(new ApiException(ErrorCode.Client.COMMON_REQUEST_PARAMETERS_INVALID, message));
    }

}
