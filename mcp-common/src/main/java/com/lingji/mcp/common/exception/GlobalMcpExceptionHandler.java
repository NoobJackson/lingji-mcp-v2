package com.lingji.mcp.common.exception;

import com.lingji.mcp.common.response.UnifiedMcpResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理，将异常转换为 {@link UnifiedMcpResponse} 结构。
 *
 * <p>兜底分支只对外暴露通用文案，真实异常写入 WARN 日志，避免泄露堆栈。</p>
 */
@RestControllerAdvice
public class GlobalMcpExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalMcpExceptionHandler.class);

    @ExceptionHandler(McpBusinessException.class)
    public UnifiedMcpResponse<Void> handleBusinessException(McpBusinessException e) {
        return UnifiedMcpResponse.failure(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public UnifiedMcpResponse<Void> handleException(Exception e) {
        log.warn("未预期的服务端错误: {}", e.getMessage(), e);
        return UnifiedMcpResponse.failure(500, "服务内部错误");
    }
}
