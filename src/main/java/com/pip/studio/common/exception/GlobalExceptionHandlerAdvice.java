package com.pip.studio.common.exception;

import cn.dev33.satoken.exception.NotLoginException;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.result.BaseResult;
import com.pip.studio.common.result.BaseResultFactory;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import jakarta.servlet.http.HttpServletRequest;


/**
 * 全局异常处理器。
 */
@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandlerAdvice {

    /**
     * 客户端取消请求或关闭页面后，响应流已经不可写，无需再次返回错误体。
     *
     * @param exception 响应流不可用异常
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncRequestNotUsableException(AsyncRequestNotUsableException exception) {
        log.debug("客户端已断开连接，停止写入响应: {}", exception.getMessage());
    }

    /**
     * 处理业务异常。
     *
     * @param be 业务异常
     * @return 统一错误响应
     */
    @ExceptionHandler(BusinessException.class)
    @ResponseBody
    public BaseResult<?> handleBusinessException(BusinessException be) {
        try {
            StackTraceElement[] stackTrace = be.getStackTrace();
            for (StackTraceElement stackTraceElement : stackTrace) {
                if (stackTraceElement.getClassName().startsWith("com.pip")
                        && stackTraceElement.getLineNumber() != -1
                        && !stackTraceElement.getClassName().contains("AuthFilter")
                ) {
                    log.error("业务异常：{} 发生异常的类: {}, 方法: {}, 行号: {}", be.getMessage(), stackTraceElement.getClassName(), stackTraceElement.getMethodName(), stackTraceElement.getLineNumber());
                }
            }
        } catch (Exception e) {
            log.error("处理业务异常时发生错误: {}", e.getMessage());
        }
        return BaseResultFactory.produceResult(be.getCodeInt(), be.getMessage(), be.getData());
    }

    /**
     * 处理 Sa-Token 未登录异常。
     *
     * @param exception 未登录异常
     * @return 统一未登录响应
     */
    @ExceptionHandler(NotLoginException.class)
    @ResponseBody
    public BaseResult<JsonNode> handleNotLoginException(NotLoginException exception) {
        return BaseResultFactory.produceEmptyResult(Code.NOT_LOGIN);
    }

    /**
     * 处理缺少必填请求参数的异常。
     *
     * @param ex 缺少参数异常
     * @return 统一错误响应
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public BaseResult<JsonNode> handleMissingParams(MissingServletRequestParameterException ex) {
        return BaseResultFactory.produceEmptyResult(Code.PARAM_VERIFY_FAILED);
    }

    /**
     * 处理标量查询参数的枚举或数值转换失败，不回显用户提交的原值。
     *
     * @param ex Spring MVC 包装的参数类型转换异常
     * @return 统一参数错误响应，不归类为系统内部错误
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public BaseResult<JsonNode> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return BaseResultFactory.produceEmptyResult(Code.PARAM_VERIFY_FAILED);
    }

    /**
     * 处理请求方法不支持的异常。
     *
     * @param ex 请求方法不支持异常
     * @return 统一错误响应
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public BaseResult<JsonNode> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex) {
        return BaseResultFactory.produceEmptyResult(Code.METHOD_NOT_SUPPORTED);
    }

    /**
     * 处理表单参数绑定异常。
     *
     * @param ex 参数绑定异常
     * @return 统一错误响应
     */
    @ExceptionHandler(BindException.class)
    @ResponseBody
    public BaseResult<JsonNode> handleBindException(BindException ex) {
        return BaseResultFactory.produceEmptyResult(Code.PARAM_VERIFY_FAILED);
    }


    /**
     * 处理请求体参数校验异常。
     *
     * @param e 参数校验异常
     * @return 统一错误响应
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public BaseResult<JsonNode> handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
        return BaseResultFactory.produceEmptyResult(Code.PARAM_VERIFY_FAILED);
    }

    /**
     * 处理请求体无法解析的异常。
     *
     * @param e 请求体解析异常
     * @return 统一错误响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public BaseResult<JsonNode> handleHttpMessageNotReadableException(HttpMessageNotReadableException e) {
        return BaseResultFactory.produceEmptyResult(Code.REQUEST_BODY_INVALID);
    }

    /**
     * 兜底处理框架或第三方抛出的参数异常。
     *
     * @param e 参数异常
     * @return 统一错误响应
     */
    @ExceptionHandler(IllegalArgumentException.class)
    public BaseResult<JsonNode> handleIllegalArgumentException(IllegalArgumentException e) {
        log.warn("参数异常：{}", e.getMessage());
        return BaseResultFactory.produceEmptyResult(Code.PARAM_VERIFY_FAILED);
    }

    /**
     * 兜底处理框架或第三方抛出的状态异常。
     *
     * @param e 状态异常
     * @return 统一错误响应
     */
    @ExceptionHandler(IllegalStateException.class)
    public BaseResult<JsonNode> handleIllegalStateException(IllegalStateException e) {
        log.warn("状态异常：{}", e.getMessage());
        return BaseResultFactory.produceEmptyResult(Code.STATUS_ERROR);
    }

    /**
     * 兜底处理未知异常。
     *
     * @param request   HTTP 请求
     * @param exception 未知异常
     * @return 统一错误响应
     */
    @ResponseBody
    @ExceptionHandler(Exception.class)
    public BaseResult<JsonNode> exceptionHandler(HttpServletRequest request, Exception exception) {
        log.error("系统异常：请求路径: {}, 异常信息: {}", request.getRequestURL(), exception.getMessage(),exception);
        return BaseResultFactory.produceEmptyResult(Code.ERROR);
    }
}
