package com.setabite.backend.influencer.controller;

import com.setabite.backend.common.util.FileResponses;
import com.setabite.backend.influencer.service.InfluencerPhotoService;
import com.setabite.backend.ratelimit.model.RateLimitRule;
import com.setabite.backend.ratelimit.service.RateLimitService;
import com.setabite.backend.shopkeeper.dto.ShopDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

/** Influencer profile photo: owner (upload/delete/dekhna), public (verified ki photo) */
@RestController
@RequiredArgsConstructor
public class InfluencerPhotoController {

    private final InfluencerPhotoService service;
    private final RateLimitService rateLimitService;

    // ---- owner ----
    @PutMapping(value = "/api/influencer/profile/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('INFLUENCER')")
    public ResponseEntity<Void> upload(@RequestParam("file") MultipartFile file, Authentication auth) {
        UUID userId = (UUID) auth.getPrincipal();
        rateLimitService.check(RateLimitRule.PHOTO_UPLOAD_USER, userId.toString());
        service.upload(userId, file);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/influencer/profile/photo")
    @PreAuthorize("hasRole('INFLUENCER')")
    public ResponseEntity<Void> remove(Authentication auth) {
        service.remove((UUID) auth.getPrincipal());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/influencer/profile/photo")
    @PreAuthorize("hasRole('INFLUENCER')")
    public ResponseEntity<Resource> own(Authentication auth) {
        return FileResponses.inline(service.openOwn((UUID) auth.getPrincipal()));
    }

    // ---- admin ----
    @GetMapping("/api/admin/influencers/{profileId}/photo")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Resource> forAdmin(@PathVariable UUID profileId) {
        return FileResponses.inline(service.openForAdmin(profileId));
    }

    @DeleteMapping("/api/admin/influencers/{profileId}/photo")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> removeByAdmin(@PathVariable UUID profileId) {
        service.removeByAdmin(profileId);
        return ResponseEntity.noContent().build();
    }

    // ---- public (bina login, sirf VERIFIED) ----
    @GetMapping("/api/public/influencers/{profileId}/photo")
    public ResponseEntity<Resource> publicPhoto(@PathVariable UUID profileId) {
        ShopDtos.DocumentFile f = service.openPublic(profileId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(f.fileName(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .body(f.resource());
    }
}