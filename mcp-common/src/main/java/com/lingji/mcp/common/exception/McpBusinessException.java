package com.lingji.mcp.common.exception;

import lombok.Getter;

/**
 * 业务异常，携带对外的业务错误码。
 */
@Getter
public class McpBusinessException extends RuntimeException {

    private final int code;

    public McpBusinessException(int code, String message) {
        super(message);
        this.code = code;
    }
}
