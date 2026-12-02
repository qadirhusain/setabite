// PhotoDtos.java
package com.setabite.backend.shopkeeper.dto;

import com.setabite.backend.shopkeeper.entity.ShopPhoto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PhotoDtos {
    private PhotoDtos() {}

    public record PhotoView(UUID id, boolean boardPhoto, String originalName,
                            String contentType, long sizeBytes, Instant uploadedAt) {
        public static PhotoView from(ShopPhoto p) {
            return new PhotoView(p.getId(), p.isBoardPhoto(), p.getOriginalName(),
                    p.getContentType(), p.getSizeBytes(), p.getUploadedAt());
        }
    }

    public record PhotosView(List<PhotoView> photos, int count, int min, int max,
                             boolean hasBoardPhoto, boolean readyToSubmit) {}
}