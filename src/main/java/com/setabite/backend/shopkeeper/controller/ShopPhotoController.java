// ShopPhotoController.java
package com.setabite.backend.shopkeeper.controller;

import com.setabite.backend.ratelimit.model.RateLimitRule;
import com.setabite.backend.ratelimit.service.RateLimitService;
import com.setabite.backend.common.util.FileResponses;
import com.setabite.backend.shopkeeper.dto.PhotoDtos;
import com.setabite.backend.shopkeeper.service.ShopPhotoService;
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
@RequestMapping("/api/shopkeeper/photos")
@PreAuthorize("hasRole('SHOPKEEPER')")
public class ShopPhotoController {

    private final ShopPhotoService service;
    private final RateLimitService rateLimitService;

    public ShopPhotoController(ShopPhotoService service, RateLimitService rateLimitService) {
        this.service = service;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<PhotoDtos.PhotoView> upload(@RequestParam("file") MultipartFile file,
                                                      @RequestParam(value = "boardPhoto", defaultValue = "false") boolean boardPhoto,
                                                      Authentication auth) {
        UUID userId = (UUID) auth.getPrincipal();
        rateLimitService.check(RateLimitRule.PHOTO_UPLOAD_USER, userId.toString());
        return ResponseEntity.status(HttpStatus.CREATED).body(service.upload(userId, file, boardPhoto));
    }

    @GetMapping
    public PhotoDtos.PhotosView list(Authentication auth) {
        return service.list((UUID) auth.getPrincipal());
    }

    @GetMapping("/{photoId}/file")
    public ResponseEntity<Resource> file(@PathVariable UUID photoId, Authentication auth) {
        return FileResponses.inline(service.openOwn((UUID) auth.getPrincipal(), photoId));
    }

    @PutMapping("/{photoId}/board")
    public PhotoDtos.PhotoView setBoard(@PathVariable UUID photoId, Authentication auth) {
        return service.setBoard((UUID) auth.getPrincipal(), photoId);
    }

    @DeleteMapping("/{photoId}")
    public ResponseEntity<Void> delete(@PathVariable UUID photoId, Authentication auth) {
        service.delete((UUID) auth.getPrincipal(), photoId);
        return ResponseEntity.noContent().build();
    }
}