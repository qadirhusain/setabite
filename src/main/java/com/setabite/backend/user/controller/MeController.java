package com.setabite.backend.user.controller;

import com.setabite.backend.user.repository.UserRepository;
import com.setabite.backend.user.entity.User;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/me")
public class MeController {

    private final UserRepository userRepo;

    public MeController(UserRepository userRepo) {
        this.userRepo = userRepo;
    }

    @GetMapping
    public Map<String, Object> me(Authentication auth) {
        UUID userId = (UUID) auth.getPrincipal();
        assert userId != null;
        User u = userRepo.findById(userId).orElseThrow();
        return Map.of("id", u.getId(), "name", u.getName(),
                "email", u.getEmail(), "role", u.getRole());
    }
}