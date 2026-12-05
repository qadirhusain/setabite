package com.setabite.backend.ratelimit.filter;

import com.setabite.backend.ratelimit.model.RateLimitResult;
import com.setabite.backend.ratelimit.model.RateLimitRule;
import com.setabite.backend.ratelimit.service.RateLimitService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.NonNull;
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
                                    @NonNull HttpServletResponse response,
                                    @NonNull FilterChain chain) throws ServletException, IOException {

        if (HttpMethod.OPTIONS.matches(request.getMethod())) {   // CORS preflight
            chain.doFilter(request, response);
            return;
        }
        // Razorpay webhook: server-to-server, ek hi IP se bahut events aa sakte hain. Signature se secure hai, throttle nahi.
        if ("/api/payments/webhook".equals(request.getRequestURI())) {
            chain.doFilter(request, response);
            return;
        }

        RateLimitRule rule = ruleFor(request.getMethod(), request.getRequestURI());
        RateLimitResult result = rateLimitService.tryConsume(rule, request.getRemoteAddr());

        if (!result.allowed()) {
            long retryAfter = result.retryAfterSeconds();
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
            if (path.equals("/api/auth/verify-email")) return RateLimitRule.VERIFY_IP;
            if (path.equals("/api/auth/resend-otp")) return RateLimitRule.RESEND_IP;
            if (path.equals("/api/auth/forgot-password")) return RateLimitRule.FORGOT_IP;
            if (path.equals("/api/auth/reset-password")) return RateLimitRule.RESET_IP;
        }
        return RateLimitRule.API_IP;
    }
}
