package com.anupam.vtprod.monitoring;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Feeds {@link RequestThreadStats} for every request handled by the servlet container.
 *
 * @author Anupam
 */
@Component
public class RequestThreadFilter extends OncePerRequestFilter {

    private final RequestThreadStats stats;

    /**
     * Creates the filter.
     *
     * @param stats the statistics holder
     */
    public RequestThreadFilter(RequestThreadStats stats) {
        this.stats = stats;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        boolean virtual = stats.requestStarted();
        try {
            chain.doFilter(request, response);
        } finally {
            stats.requestFinished(virtual);
        }
    }
}
