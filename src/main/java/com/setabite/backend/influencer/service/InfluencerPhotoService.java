package com.setabite.backend.influencer.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.storage.FileStorage;
import com.setabite.backend.influencer.entity.InfluencerProfile;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.shopkeeper.dto.ShopDtos;
import com.setabite.backend.user.enums.VerificationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Influencer ki profile photo: JPG/PNG, max 5MB (multipart limit), ek hi photo, naya upload purani replace karta hai */
@Service
@RequiredArgsConstructor
public class InfluencerPhotoService {

    private static final Map<String, String> ALLOWED = Map.of("image/jpeg", ".jpg", "image/png", ".png");

    private final InfluencerProfileRepository repo;
    private final FileStorage storage;

    @Transactional
    public void upload(UUID userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File khaali hai");
        }
        String type = file.getContentType();
        String ext = type == null ? null : ALLOWED.get(type);
        if (ext == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Sirf JPG ya PNG photo allowed hai");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "File padh nahi paaye");
        }
        if (!matchesMagic(type, bytes)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File ka content uske type se match nahi karta");
        }

        InfluencerProfile p = repo.findByUserIdForUpdate(userId).orElseThrow(this::notFound);
        String key;
        try {
            key = storage.save(new ByteArrayInputStream(bytes), ext);
        } catch (IOException e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Photo save nahi ho paayi");
        }
        storage.deleteIfRolledBack(key);

        String old = p.getPhotoKey();
        p.setPhotoKey(key);
        p.setPhotoContentType(type);
        p.setPhotoUpdatedAt(Instant.now());
        storage.deleteAfterCommit(old);
    }

    @Transactional
    public void remove(UUID userId) {
        InfluencerProfile p = repo.findByUserIdForUpdate(userId).orElseThrow(this::notFound);
        clear(p);
    }

    /** Admin kisi ki unfit photo hata sakta hai */
    @Transactional
    public void removeByAdmin(UUID profileId) {
        InfluencerProfile p = repo.findByIdForUpdate(profileId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Influencer nahi mila"));
        clear(p);
    }

    @Transactional(readOnly = true)
    public ShopDtos.DocumentFile openOwn(UUID userId) {
        return toFile(repo.findByUserId(userId).orElseThrow(this::notFound));
    }

    @Transactional(readOnly = true)
    public ShopDtos.DocumentFile openForAdmin(UUID profileId) {
        return toFile(repo.findById(profileId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Influencer nahi mila")));
    }

    /** Bina login: sirf VERIFIED aur enabled influencer ki photo */
    @Transactional(readOnly = true)
    public ShopDtos.DocumentFile openPublic(UUID profileId) {
        InfluencerProfile p = repo.findById(profileId)
                .filter(x -> x.getVerificationStatus() == VerificationStatus.VERIFIED && x.getUser().isEnabled())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Photo nahi mili"));
        return toFile(p);
    }

    // ---------- helpers ----------
    private void clear(InfluencerProfile p) {
        String old = p.getPhotoKey();
        p.setPhotoKey(null);
        p.setPhotoContentType(null);
        p.setPhotoUpdatedAt(Instant.now());
        storage.deleteAfterCommit(old);
    }

    private ShopDtos.DocumentFile toFile(InfluencerProfile p) {
        if (p.getPhotoKey() == null) throw new ApiException(HttpStatus.NOT_FOUND, "Photo nahi mili");
        return new ShopDtos.DocumentFile(storage.load(p.getPhotoKey()), p.getPhotoContentType(), "profile-photo");
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "Influencer profile nahi mila");
    }

    private boolean matchesMagic(String contentType, byte[] b) {
        if (b.length < 4) return false;
        return switch (contentType) {
            case "image/jpeg" -> (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
            case "image/png" -> (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            default -> false;
        };
    }
}