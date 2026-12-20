package app.web;

import java.io.IOException;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class LoggingFilter implements Filter {
    public static final String REQUEST_STARTED = "requestStarted";
    public static final String SESSION_COUNT = "sessionRequestCount";
    public static final String APPLICATION_COUNT = "applicationRequestCount";

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var httpRequest = (HttpServletRequest) request;
        var httpResponse = (HttpServletResponse) response;

        long startedNanos = System.nanoTime();
        request.setAttribute(REQUEST_STARTED, Instant.now());
        long threadId = Thread.currentThread().threadId();
        var total = (AtomicInteger) request.getServletContext().getAttribute(APPLICATION_COUNT);
        int requestId = total.incrementAndGet();

        try {
            var session = httpRequest.getSession();
            var visits = (AtomicInteger) session.getAttribute(SESSION_COUNT);
            int sessionCount = visits.incrementAndGet();
            httpResponse.setHeader("X-Request-Started-At", request.getAttribute(REQUEST_STARTED).toString());
            httpResponse.setIntHeader("X-Session-Requests", sessionCount);
            httpResponse.setIntHeader("X-Application-Requests", requestId);
            chain.doFilter(request, response);
        } finally {
            double elapsed = (System.nanoTime() - startedNanos) / 1_000_000.0;
            System.out.printf(Locale.ROOT,
                    "Запрос №%d | %s %s | поток=%d | начало=%s | конец=%s | %.2f мс%n",
                    requestId, httpRequest.getMethod(), httpRequest.getRequestURI(), threadId,
                    request.getAttribute(REQUEST_STARTED), Instant.now(), elapsed);
        }
    }
}
