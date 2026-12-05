package com.setabite.backend.shopkeeper.service;

import com.setabite.backend.common.email.EmailService;
import com.setabite.backend.common.email.NotificationService;
import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.storage.FileStorage;
import com.setabite.backend.shopkeeper.config.ShopPhotoRules;
import com.setabite.backend.shopkeeper.dto.ShopDtos.*;
import com.setabite.backend.shopkeeper.entity.ShopDocument;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.repository.ShopDocumentRepository;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.enums.VerificationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class ShopAdminService {

    private final ShopkeeperProfileRepository shopRepo;
    private final ShopDocumentRepository docRepo;
    private final FileStorage storage;
    private final ShopPhotoRules photoRules;
    private final EmailService emailService;
    private final NotificationService notifier;

    public ShopAdminService(ShopkeeperProfileRepository shopRepo,
                            ShopDocumentRepository docRepo,
                            FileStorage storage,
                            ShopPhotoRules photoRules,
                            EmailService emailService,
                            NotificationService notifier) {
        this.shopRepo = shopRepo;
        this.docRepo = docRepo;
        this.storage = storage;
        this.photoRules = photoRules;
        this.emailService = emailService;
        this.notifier = notifier;
    }

    @Transactional(readOnly = true)
    public Page<AdminShopView> list(VerificationStatus status, Pageable pageable) {
        return shopRepo.findByVerificationStatusAndSubmittedAtIsNotNull(status, pageable)
                .map(this::toAdminView);
    }

    @Transactional
    public AdminShopView approve(UUID shopId, UUID adminId) {
        ShopkeeperProfile s = reviewable(shopId);
        if (s.getVerificationStatus() != VerificationStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, "Sirf pending showroom approve ho sakta hai");
        }
        photoRules.assertComplete(s.getId());
        s.setVerificationStatus(VerificationStatus.VERIFIED);
        s.setRejectionReason(null);
        s.setVerifiedBy(adminId);
        s.setVerifiedAt(Instant.now());
        notifyOwner(s, true, null);
        return toAdminView(s);
    }

    @Transactional
    public AdminShopView reject(UUID shopId, UUID adminId, String reason) {
        ShopkeeperProfile s = reviewable(shopId);
        if (s.getVerificationStatus() == VerificationStatus.REJECTED) {
            throw new ApiException(HttpStatus.CONFLICT, "Ye showroom pehle se reject hai");
        }
        s.setVerificationStatus(VerificationStatus.REJECTED);
        s.setRejectionReason(reason);
        s.setVerifiedBy(adminId);
        s.setVerifiedAt(Instant.now());
        notifyOwner(s, false, reason);
        return toAdminView(s);
    }

    private void notifyOwner(ShopkeeperProfile s, boolean approved, String reason) {
        String to = s.getUser().getEmail(), name = s.getUser().getName();
        notifier.afterCommit(() -> emailService.sendVerificationDecision(to, name, "showroom verification", approved, reason));
    }

    @Transactional(readOnly = true)
    public DocumentFile openDocument(UUID docId) {
        ShopDocument doc = docRepo.findById(docId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Document nahi mila"));
        return new DocumentFile(storage.load(doc.getStorageKey()), doc.getContentType(),
                doc.getOriginalName() == null ? "document" : doc.getOriginalName());
    }

    private ShopkeeperProfile reviewable(UUID shopId) {
        ShopkeeperProfile s = shopRepo.findByIdForUpdate(shopId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Showroom nahi mila"));
        if (s.getSubmittedAt() == null) {
            throw new ApiException(HttpStatus.CONFLICT, "Shopkeeper ne abhi documents submit nahi kiye");
        }
        return s;
    }

    private AdminShopView toAdminView(ShopkeeperProfile s) {
        List<DocumentView> docs = docRepo.findByShopId(s.getId()).stream().map(DocumentView::from).toList();
        return new AdminShopView(s.getId(), s.getUser().getId(), s.getUser().getName(),
                s.getUser().getEmail(), s.getShopName(), s.getCity(), s.getAddress(), s.getMapsUrl(),
                s.getVerificationStatus(), s.getRejectionReason(), s.getSubmittedAt(), docs);
    }
}
