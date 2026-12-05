package com.setabite.backend.auth.controller;

import com.setabite.backend.auth.dto.AuthDtos;
import com.setabite.backend.security.service.JwtService;
import com.setabite.backend.security.service.TokenBlacklistService;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class LogoutController {

    private final JwtService jwtService;
    private final TokenBlacklistService blacklist;

    public LogoutController(JwtService jwtService, TokenBlacklistService blacklist) {
        this.jwtService = jwtService;
        this.blacklist = blacklist;
    }

    @PostMapping("/logout")
    public AuthDtos.MessageResponse logout(
            @RequestHeader(value = "Authorization", required = false) String header) {

        if (header != null && header.startsWith("Bearer ")) {
            try {
                Claims claims = jwtService.parse(header.substring(7));
                if (claims.getId() != null) {
                    blacklist.revoke(claims.getId(),
                            claims.getExpiration() == null ? null : claims.getExpiration().toInstant());
                }
            } catch (JwtException | IllegalArgumentException ignored) {
                // token pehle se invalid/expired hai, kuch revoke karne ki zaroorat nahi
            }
        }
        return new AuthDtos.MessageResponse("Logout ho gaya");
    }
}