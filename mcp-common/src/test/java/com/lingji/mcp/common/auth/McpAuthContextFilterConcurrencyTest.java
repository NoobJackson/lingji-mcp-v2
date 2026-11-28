package com.lingji.mcp.common.auth;

import com.lingji.mcp.common.context.McpRequestContext;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 验证 {@link McpAuthContextFilter} 的 ThreadLocal 在并发请求间相互隔离，
 * 并且请求结束后（包括线程被复用后）不残留上下文。
 */
class McpAuthContextFilterConcurrencyTest {

    private static final int CONCURRENCY = 10;
    private static final String PATH = "/mcp";
    private static final long TIMEOUT_SECONDS = 10L;

    private final McpAuthContextFilter filter = new McpAuthContextFilter();

    @Test
    void shouldIsolateContextBetweenConcurrentRequests() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(CONCURRENCY);
        try {
            List<Future<String>> futures = new ArrayList<>(CONCURRENCY);
            CountDownLatch entered = new CountDownLatch(CONCURRENCY);
            CountDownLatch release = new CountDownLatch(1);

            for (int i = 0; i < CONCURRENCY; i++) {
                final int idx = i;
                futures.add(pool.submit(() -> runOneRequest(idx, entered, release)));
            }

            await(entered);
            release.countDown();

            for (int i = 0; i < CONCURRENCY; i++) {
                assertEquals("user-" + i, futures.get(i).get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }

            // 线程回归池中后必须不存在上一次请求的残留上下文
            for (int i = 0; i < CONCURRENCY; i++) {
                pool.submit(() -> {
                    assertNull(McpAuthContextFilter.getCurrentContext(),
                            "复用的工作线程不应残留上一次请求的上下文");
                    return null;
                }).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private String runOneRequest(int idx, CountDownLatch entered, CountDownLatch release) throws Exception {
        String userId = "user-" + idx;

        assertNull(McpAuthContextFilter.getCurrentContext(), "工作线程初始不应有上下文");

        MockHttpServletRequest request = new MockHttpServletRequest("POST", PATH);
        request.addHeader("Authorization", "Bearer token-" + idx);
        request.addHeader("X-User-Id", userId);
        request.addHeader("X-Tenant-Id", "tenant-" + idx);
        request.addHeader("X-Trace-Id", "trace-" + idx);
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<McpRequestContext> observed = new AtomicReference<>();

        filter.doFilter(request, response, (req, res) -> {
            entered.countDown();
            await(release);
            McpRequestContext ctx = McpAuthContextFilter.getCurrentContext();
            assertNotNull(ctx, "过滤器链中应能读取到当前请求上下文");
            assertEquals(userId, ctx.userId(), "并发请求之间 userId 必须隔离");
            observed.set(ctx);
        });

        assertNull(McpAuthContextFilter.getCurrentContext(), "请求结束后 ThreadLocal 应被清理");

        McpRequestContext ctx = observed.get();
        assertNotNull(ctx);
        assertEquals(userId, ctx.userId());
        assertEquals("tenant-" + idx, ctx.tenantId());
        assertEquals("token-" + idx, ctx.token());
        assertEquals("trace-" + idx, ctx.traceId());
        return ctx.userId();
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("并发请求未能在 " + TIMEOUT_SECONDS + "s 内全部进入过滤器链");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待并发屏障时被中断", e);
        }
    }
}
