package com.lingji.mcp.common.response;

/**
 * 统一响应包装。{@code code == 0} 表示成功。
 *
 * @param <T> 业务数据类型
 */
public record UnifiedMcpResponse<T>(
        int code,
        String message,
        T data
) {

    public static <T> UnifiedMcpResponse<T> success(T data) {
        return new UnifiedMcpResponse<>(0, "success", data);
    }

    public static <T> UnifiedMcpResponse<T> failure(int code, String message) {
        return new UnifiedMcpResponse<>(code, message, null);
    }
}
