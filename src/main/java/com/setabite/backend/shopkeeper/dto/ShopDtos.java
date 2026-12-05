package com.setabite.backend.shopkeeper.dto;

import com.setabite.backend.common.util.UrlRules;
import com.setabite.backend.shopkeeper.entity.ShopDocument;
import com.setabite.backend.shopkeeper.enums.DocType;
import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.Resource;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ShopDtos {
    private ShopDtos() {}

    public record SubmitRequest(
            @NotBlank @Size(max = 500) String address,
            @Size(max = 500)
            @Pattern(regexp = UrlRules.LINK, message = UrlRules.LINK_MSG)
            String mapsUrl) {}

    public record RejectRequest(@NotBlank @Size(max = 500) String reason) {}

    public record DocumentView(UUID id, DocType docType, String originalName,
                               String contentType, long sizeBytes, Instant uploadedAt) {
        public static DocumentView from(ShopDocument d) {
            return new DocumentView(d.getId(), d.getDocType(), d.getOriginalName(),
                    d.getContentType(), d.getSizeBytes(), d.getUploadedAt());
        }
    }

    public record VerificationStatusView(
            VerificationStatus status, boolean submitted, String rejectionReason,
            String address, String mapsUrl, List<DocumentView> documents) {}

    public record AdminShopView(
            UUID shopId, UUID userId, String ownerName, String email,
            String shopName, String city, String address, String mapsUrl,
            VerificationStatus status, String rejectionReason,
            Instant submittedAt, List<DocumentView> documents) {}

    public record DocumentFile(Resource resource, String contentType, String fileName) {}
}
