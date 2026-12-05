package com.setabite.backend.shopkeeper.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.storage.FileStorage;
import com.setabite.backend.shopkeeper.config.ShopPhotoRules;
import com.setabite.backend.shopkeeper.dto.ShopDtos.*;
import com.setabite.backend.shopkeeper.dto.ShopDtos;
import com.setabite.backend.shopkeeper.entity.ShopDocument;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.enums.DocType;
import com.setabite.backend.shopkeeper.repository.ShopDocumentRepository;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.enums.VerificationStatus;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ShopVerificationService {

    private static final Map<String, String> ALLOWED = Map.of(
            "application/pdf", ".pdf",
            "image/jpeg", ".jpg",
            "image/png", ".png");

    private final ShopkeeperProfileRepository shopRepo;
    private final ShopDocumentRepository docRepo;
    private final FileStorage storage;
    private final ShopPhotoRules photoRules;

    public ShopVerificationService(ShopkeeperProfileRepository shopRepo,
                                   ShopDocumentRepository docRepo,
                                   FileStorage storage,
                                   ShopPhotoRules photoRules) {
        this.shopRepo = shopRepo;
        this.docRepo = docRepo;
        this.storage = storage;
        this.photoRules = photoRules;
    }

    // ---------- upload ----------
    @Transactional
    public DocumentView upload(UUID userId, DocType type, MultipartFile file) {
        ShopkeeperProfile shop = shopOf(userId);
        if (shop.getVerificationStatus() == VerificationStatus.VERIFIED) {
            throw new ApiException(HttpStatus.CONFLICT, "Showroom pehle se verified hai");
        }
        if (shop.getVerificationStatus() == VerificationStatus.PENDING && shop.getSubmittedAt() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "Review ke dauran document badla nahi ja sakta");
        }
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File khaali hai");
        }
        String contentType = file.getContentType();
        String ext = contentType == null ? null : ALLOWED.get(contentType);
        if (ext == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Sirf PDF, JPG ya PNG allowed hai");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "File padh nahi paaye");
        }
        if (!matchesMagic(contentType, bytes)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File ka content uske type se match nahi karta");
        }

        String key;
        try {
            key = storage.save(new ByteArrayInputStream(bytes), ext);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "File save nahi ho paayi");
        }
        storage.deleteIfRolledBack(key);

        // Ek type ka ek hi document: dobara upload par replace
        ShopDocument doc = docRepo.findByShopIdAndDocType(shop.getId(), type)
                .orElseGet(ShopDocument::new);
        String oldKey = doc.getStorageKey();

        doc.setShop(shop);
        doc.setDocType(type);
        doc.setStorageKey(key);
        doc.setOriginalName(cleanName(file.getOriginalFilename()));
        doc.setContentType(contentType);
        doc.setSizeBytes(bytes.length);
        doc.setUploadedAt(Instant.now());
        docRepo.save(doc);

        storage.deleteAfterCommit(oldKey);
        return ShopDtos.DocumentView.from(doc);
    }

    // ---------- submit for review ----------
    @Transactional
    public VerificationStatusView submit(UUID userId, SubmitRequest req) {
        ShopkeeperProfile shop = shopOf(userId);

        if (shop.getVerificationStatus() == VerificationStatus.VERIFIED) {
            throw new ApiException(HttpStatus.CONFLICT, "Showroom pehle se verified hai");
        }
        if (shop.getVerificationStatus() == VerificationStatus.PENDING && shop.getSubmittedAt() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "Aapka showroom pehle se review mein hai");
        }
        if (docRepo.countByShopId(shop.getId()) < 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Kam se kam ek document upload karna zaroori hai");
        }
        photoRules.assertComplete(shop.getId());

        shop.setAddress(req.address().trim());
        shop.setMapsUrl(req.mapsUrl() == null || req.mapsUrl().isBlank() ? null : req.mapsUrl().trim());
        shop.setVerificationStatus(VerificationStatus.PENDING);
        shop.setRejectionReason(null);
        shop.setSubmittedAt(Instant.now());
        return toStatusView(shop);
    }

    // ---------- status ----------
    @Transactional(readOnly = true)
    public VerificationStatusView status(UUID userId) {
        return toStatusView(shopOf(userId));
    }

    // ---------- apna document dekhna ----------
    @Transactional(readOnly = true)
    public DocumentFile openOwnDocument(UUID userId, UUID docId) {
        ShopDocument doc = docRepo.findById(docId)
                .filter(d -> d.getShop().getUser().getId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Document nahi mila"));
        return new DocumentFile(storage.load(doc.getStorageKey()), doc.getContentType(),
                doc.getOriginalName() == null ? "document" : doc.getOriginalName());
    }

    // ---------- hiring flow ke liye gate (aage use hoga) ----------
    @Transactional(readOnly = true)
    public void requireVerified(UUID userId) {
        if (shopOf(userId).getVerificationStatus() != VerificationStatus.VERIFIED) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "Influencer hire karne ke liye pehle showroom verify hona zaroori hai");
        }
    }

    // ---------- helpers ----------
    private ShopkeeperProfile shopOf(UUID userId) {
        return shopRepo.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop profile nahi mila"));
    }

    private VerificationStatusView toStatusView(ShopkeeperProfile s) {
        List<ShopDtos.DocumentView> docs = docRepo.findByShopId(s.getId()).stream().map(DocumentView::from).toList();
        return new VerificationStatusView(s.getVerificationStatus(), s.getSubmittedAt() != null,
                s.getRejectionReason(), s.getAddress(), s.getMapsUrl(), docs);
    }

    private boolean matchesMagic(String contentType, byte[] b) {
        if (b.length < 4) return false;
        return switch (contentType) {
            case "application/pdf" -> b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F';
            case "image/jpeg" -> (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
            case "image/png" -> (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            default -> false;
        };
    }

    private String cleanName(String name) {
        if (name == null || name.isBlank()) return "document";
        String cleaned = name.replaceAll("[^A-Za-z0-9._ -]", "_");
        return cleaned.length() > 200 ? cleaned.substring(0, 200) : cleaned;
    }
}