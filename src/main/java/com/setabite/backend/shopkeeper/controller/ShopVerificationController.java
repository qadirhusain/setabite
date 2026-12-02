package com.setabite.backend.shopkeeper.controller;

import com.setabite.backend.ratelimit.model.RateLimitRule;
import com.setabite.backend.ratelimit.service.RateLimitService;
import com.setabite.backend.shopkeeper.service.ShopVerificationService;
import com.setabite.backend.shopkeeper.enums.DocType;
import com.setabite.backend.common.util.FileResponses;
import com.setabite.backend.shopkeeper.dto.ShopDtos.*;
import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RestController
@RequestMapping("/api/shopkeeper")
@PreAuthorize("hasRole('SHOPKEEPER')")
public class ShopVerificationController {

    private final ShopVerificationService service;
    private final RateLimitService rateLimitService;

    public ShopVerificationController(ShopVerificationService service, RateLimitService rateLimitService) {
        this.service = service;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentView> upload(@RequestParam("docType") DocType docType,
                                               @RequestParam("file") MultipartFile file,
                                               Authentication auth) {
        UUID userId = (UUID) auth.getPrincipal();
        rateLimitService.check(RateLimitRule.UPLOAD_USER, userId.toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(service.upload(userId, docType, file));
    }

    @PostMapping("/verification/submit")
    public VerificationStatusView submit(@Valid @RequestBody SubmitRequest req, Authentication auth) {
        return service.submit((UUID) auth.getPrincipal(), req);
    }

    @GetMapping("/verification")
    public VerificationStatusView status(Authentication auth) {
        return service.status((UUID) auth.getPrincipal());
    }

    @GetMapping("/documents/{docId}/file")
    public ResponseEntity<Resource> file(@PathVariable UUID docId, Authentication auth) {
        return FileResponses.inline(service.openOwnDocument((UUID) auth.getPrincipal(), docId));
    }
}
