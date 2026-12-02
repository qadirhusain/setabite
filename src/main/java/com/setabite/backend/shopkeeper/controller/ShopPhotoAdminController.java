// ShopPhotoAdminController.java
package com.setabite.backend.shopkeeper.controller;

import com.setabite.backend.common.util.FileResponses;
import com.setabite.backend.shopkeeper.dto.PhotoDtos;
import com.setabite.backend.shopkeeper.service.ShopPhotoService;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/shops")
@PreAuthorize("hasRole('ADMIN')")
public class ShopPhotoAdminController {

    private final ShopPhotoService service;

    public ShopPhotoAdminController(ShopPhotoService service) {
        this.service = service;
    }

    @GetMapping("/{shopId}/photos")
    public List<PhotoDtos.PhotoView> photos(@PathVariable UUID shopId) {
        return service.listForAdmin(shopId);
    }

    @GetMapping("/photos/{photoId}/file")
    public ResponseEntity<Resource> file(@PathVariable UUID photoId) {
        return FileResponses.inline(service.openForAdmin(photoId));
    }
}