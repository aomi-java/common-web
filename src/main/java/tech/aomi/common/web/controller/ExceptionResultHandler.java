package tech.aomi.common.web.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tech.aomi.common.exception.ErrorCode;
import tech.aomi.common.exception.ServiceException;
import tech.aomi.common.message.exception.MessageConvertException;
import tech.aomi.common.message.exception.MessageDecryptException;
import tech.aomi.common.message.exception.MessageVerifyException;
import tech.aomi.common.utils.MapBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

@Slf4j
public class ExceptionResultHandler {

    public static final Map<String, Function<Throwable, Result>> HANDLERS = MapBuilder.<String, Function<Throwable, Result>>builder()
            .put(IllegalArgumentException.class.getName(), ExceptionResultHandler::illegalArgumentException)
            .put(ServletRequestBindingException.class.getName(), ExceptionResultHandler::illegalArgumentException)
            .put(HttpMessageNotReadableException.class.getName(), ExceptionResultHandler::illegalArgumentException)

            .put(MethodArgumentTypeMismatchException.class.getName(), (t) -> methodArgumentTypeMismatchException((MethodArgumentTypeMismatchException) t))

            .put(MissingServletRequestParameterException.class.getName(), (t) -> missingServletRequestParameterException((MissingServletRequestParameterException) t))
            .put(BindException.class.getName(), (t) -> bindException((BindException) t))
            .put(MethodArgumentNotValidException.class.getName(), (t) -> methodArgumentNotValidException((MethodArgumentNotValidException) t))
            .put(NoResourceFoundException.class.getName(), (t) -> noResourceFoundException((NoResourceFoundException) t))

            .put(MessageConvertException.class.getName(), (t) -> messageConvertException((MessageConvertException) t))
            .put(MessageDecryptException.class.getName(), (t) -> messageDecryptException((MessageDecryptException) t))
            .put(MessageVerifyException.class.getName(), (t) -> messageVerifyException((MessageVerifyException) t))

            .put(ServiceException.class.getName(), (t) -> servicesException((ServiceException) t))

            .build();


    public static Result getResult(Throwable t) {
        Function<Throwable, Result> handler = HANDLERS.getOrDefault(t.getClass().getName(), ExceptionResultHandler::exception);
        return handler.apply(t);
    }


    public static Result messageVerifyException(MessageVerifyException t) {
        return Result.create(ErrorCode.SIGNATURE_INVALID, null, null);
    }

    public static Result messageConvertException(MessageConvertException t) {
        return Result.create(ErrorCode.PARAMS_ERROR, t.getMessage(), null);
    }

    public static Result messageDecryptException(MessageDecryptException t) {
        return Result.create(ErrorCode.MESSAGE_DECRYPT, t.getMessage(), null);
    }

    public static Result illegalArgumentException(Throwable e) {
        LOGGER.error("参数错误异常: {}", e.getMessage(), e);
        return Result.create(ErrorCode.PARAMS_ERROR, e.getMessage(), null);
    }

    public static Result methodArgumentTypeMismatchException(MethodArgumentTypeMismatchException e) {
        LOGGER.error("MethodArgumentTypeMismatchException错误异常: {}", e.getMessage(), e);
        Map<String, Object> args = new HashMap<>();
        args.put("name", e.getName());
        args.put("parameter", e.getParameter());
        return Result.create(ErrorCode.PARAMS_ERROR, null, args);
    }

    public static Result missingServletRequestParameterException(MissingServletRequestParameterException e) {
        LOGGER.error("MissingServletRequestParameterException错误异常: {}", e.getMessage(), e);
        Map<String, Object> args = new HashMap<>();
        args.put("parameterName", e.getParameterName());
        args.put("parameterType", e.getParameterType());
        return Result.create(ErrorCode.PARAMS_ERROR, null, args);
    }

    public static Result bindException(BindException e) {
        LOGGER.error("BindException错误异常: {}", e.getMessage(), e);
        List<FieldError> errors = e.getFieldErrors();
        Map<String, String> errorMsg = new HashMap<>();
        errors.forEach(fieldError -> errorMsg.put(fieldError.getField(), fieldError.getDefaultMessage()));
        return Result.create(ErrorCode.PARAMS_ERROR, null, errorMsg);
    }

    public static Result methodArgumentNotValidException(MethodArgumentNotValidException e) {
        LOGGER.error("MethodArgumentNotValidException错误异常: {}", e.getMessage(), e);
        Map<String, Object> args = new HashMap<>();
        for (FieldError error : e.getBindingResult().getFieldErrors()) {
            args.put(error.getField(), error.getDefaultMessage());
        }
        return Result.create(ErrorCode.PARAMS_ERROR, null, args);
    }

    public static Result servicesException(ServiceException ex) {
        LOGGER.error("控制器发生异常: [{}]", ex.getMessage(), ex);
        String msg = ex.getMessage();
        if (ErrorCode.EXCEPTION == ex.getErrorCode()) {
            msg = "server internal error";
        }
        return Result.create(ex.getErrorCode(), msg, ex.getPayload());
    }

    public static Result noResourceFoundException(NoResourceFoundException e) {
        return new Result(String.valueOf(HttpStatus.NOT_FOUND.value()), HttpStatus.NOT_FOUND.getReasonPhrase(), null, HttpStatus.NOT_FOUND);
    }

    public static Result exception(Throwable ex) {
        if (ex instanceof ServiceException) {
            return servicesException((ServiceException) ex);
        }
        LOGGER.error("请求执行错误:{}", ex.getMessage(), ex);
        return Result.create(ErrorCode.EXCEPTION, "server internal error", null);
    }

}
