package com.setabite.backend.ratelimit;

import io.github.bucket4j.ConsumptionProbe;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

// Note: @Component nahi lagaya, SecurityConfig mein manually register hoga
public class RateLimitFilter extends OncePerRequestFilter {

    private final RateLimitService rateLimitService;

    public RateLimitFilter(RateLimitService rateLimitService) {
        this.rateLimitService = rateLimitService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        if (HttpMethod.OPTIONS.matches(request.getMethod())) {   // CORS preflight
            chain.doFilter(request, response);
            return;
        }

        RateLimitRule rule = ruleFor(request.getMethod(), request.getRequestURI());
        ConsumptionProbe probe = rateLimitService.tryConsume(rule, request.getRemoteAddr());

        if (!probe.isConsumed()) {
            long retryAfter = RateLimitService.retryAfterSeconds(probe);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(retryAfter));
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"status\":429,\"message\":\"Bahut zyada requests. "
                    + retryAfter + " second baad dobara try karein\"}");
            return;
        }
        chain.doFilter(request, response);
    }

    private RateLimitRule ruleFor(String method, String path) {
        if ("POST".equals(method)) {
            if (path.equals("/api/auth/login")) return RateLimitRule.LOGIN_IP;
            if (path.equals("/api/auth/google")) return RateLimitRule.GOOGLE_IP;
            if (path.startsWith("/api/auth/signup")) return RateLimitRule.SIGNUP_IP;
            if (path.equals("/api/auth/forgot-password")) return RateLimitRule.FORGOT_IP;
            if (path.equals("/api/auth/reset-password")) return RateLimitRule.RESET_IP;
        }
        return RateLimitRule.API_IP;
    }
}
