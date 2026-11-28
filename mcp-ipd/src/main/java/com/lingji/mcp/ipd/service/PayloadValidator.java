package com.lingji.mcp.ipd.service;

import com.lingji.mcp.common.exception.McpBusinessException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import java.util.stream.Collectors;

/**
 * Service 层参数校验工具。
 *
 * <p>Spring AI 1.1.3 的 MethodToolCallback 不会执行 MCP 层的 Bean Validation，
 * 因此 Service 方法在调用下游前显式校验 payload。</p>
 */
final class PayloadValidator {

    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

    private PayloadValidator() {
    }

    static Validator validator() {
        return FACTORY.getValidator();
    }

    /**
     * 校验 payload，不通过时抛出 {@link McpBusinessException}（400，中文提示）。
     */
    static <T> void validate(T payload) {
        var violations = validator().validate(payload);
        if (!violations.isEmpty()) {
            String message = violations.stream()
                    .map(ConstraintViolation::getMessage)
                    .collect(Collectors.joining("；"));
            throw new McpBusinessException(400, "参数校验失败：" + message);
        }
    }
}
