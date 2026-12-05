// ShopPhotoService.java
package com.setabite.backend.shopkeeper.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.common.storage.FileStorage;
import com.setabite.backend.shopkeeper.dto.PhotoDtos;
import com.setabite.backend.shopkeeper.dto.ShopDtos;
import com.setabite.backend.shopkeeper.entity.ShopPhoto;
import com.setabite.backend.shopkeeper.entity.ShopkeeperProfile;
import com.setabite.backend.shopkeeper.repository.ShopPhotoRepository;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.enums.VerificationStatus;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.setabite.backend.shopkeeper.config.ShopPhotoRules.MAX_PHOTOS;
import static com.setabite.backend.shopkeeper.config.ShopPhotoRules.MIN_PHOTOS;

@Service
public class ShopPhotoService {

    private static final Map<String, String> ALLOWED = Map.of(
            "image/jpeg", ".jpg",
            "image/png", ".png");

    private final ShopkeeperProfileRepository shopRepo;
    private final ShopPhotoRepository photoRepo;
    private final FileStorage storage;

    public ShopPhotoService(ShopkeeperProfileRepository shopRepo,
                            ShopPhotoRepository photoRepo,
                            FileStorage storage) {
        this.shopRepo = shopRepo;
        this.photoRepo = photoRepo;
        this.storage = storage;
    }

    // ---------- upload ----------
    @Transactional
    public PhotoDtos.PhotoView upload(UUID userId, MultipartFile file, boolean boardPhoto) {
        ShopkeeperProfile shop = lockedShopOf(userId);
        assertEditable(shop);

        if (photoRepo.countByShopId(shop.getId()) >= MAX_PHOTOS) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Maximum " + MAX_PHOTOS + " photos hi upload ho sakti hain. Pehle koi photo delete karein");
        }
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "File khaali hai");
        }
        String contentType = file.getContentType();
        String ext = contentType == null ? null : ALLOWED.get(contentType);
        if (ext == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Sirf JPG ya PNG photo allowed hai");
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
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Photo save nahi ho paayi");
        }
        storage.deleteIfRolledBack(key);

        if (boardPhoto) clearBoardPhoto(shop.getId());

        ShopPhoto photo = new ShopPhoto();
        photo.setShop(shop);
        photo.setStorageKey(key);
        photo.setOriginalName(cleanName(file.getOriginalFilename()));
        photo.setContentType(contentType);
        photo.setSizeBytes(bytes.length);
        photo.setBoardPhoto(boardPhoto);
        photoRepo.save(photo);
        return PhotoDtos.PhotoView.from(photo);
    }

    // ---------- list ----------
    @Transactional(readOnly = true)
    public PhotoDtos.PhotosView list(UUID userId) {
        ShopkeeperProfile shop = shopOf(userId);
        List<PhotoDtos.PhotoView> photos = photoRepo.findByShopIdOrderByUploadedAtAsc(shop.getId())
                .stream().map(PhotoDtos.PhotoView::from).toList();
        boolean hasBoard = photos.stream().anyMatch(PhotoDtos.PhotoView::boardPhoto);
        boolean ready = photos.size() >= MIN_PHOTOS && photos.size() <= MAX_PHOTOS && hasBoard;
        return new PhotoDtos.PhotosView(photos, photos.size(), MIN_PHOTOS, MAX_PHOTOS, hasBoard, ready);
    }

    // ---------- board photo mark karna ----------
    @Transactional
    public PhotoDtos.PhotoView setBoard(UUID userId, UUID photoId) {
        ShopkeeperProfile shop = lockedShopOf(userId);
        assertEditable(shop);

        ShopPhoto photo = photoRepo.findByIdAndShopId(photoId, shop.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Photo nahi mili"));

        if (!photo.isBoardPhoto()) {
            clearBoardPhoto(shop.getId());
            photo.setBoardPhoto(true);
            photoRepo.save(photo);
        }
        return PhotoDtos.PhotoView.from(photo);
    }

    // ---------- delete ----------
    @Transactional
    public void delete(UUID userId, UUID photoId) {
        ShopkeeperProfile shop = lockedShopOf(userId);
        assertEditable(shop);

        ShopPhoto photo = photoRepo.findByIdAndShopId(photoId, shop.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Photo nahi mili"));
        String key = photo.getStorageKey();
        photoRepo.delete(photo);
        storage.deleteAfterCommit(key);
    }

    // ---------- file dekhna ----------
    @Transactional(readOnly = true)
    public ShopDtos.DocumentFile openOwn(UUID userId, UUID photoId) {
        ShopPhoto photo = photoRepo.findById(photoId)
                .filter(p -> p.getShop().getUser().getId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Photo nahi mili"));
        return toFile(photo);
    }

    // ---------- admin ----------
    @Transactional(readOnly = true)
    public List<PhotoDtos.PhotoView> listForAdmin(UUID shopId) {
        return photoRepo.findByShopIdOrderByUploadedAtAsc(shopId).stream().map(PhotoDtos.PhotoView::from).toList();
    }

    @Transactional(readOnly = true)
    public ShopDtos.DocumentFile openForAdmin(UUID photoId) {
        ShopPhoto photo = photoRepo.findById(photoId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Photo nahi mili"));
        return toFile(photo);
    }

    // ---------- helpers ----------
    private ShopkeeperProfile shopOf(UUID userId) {
        return shopRepo.findByUserId(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop profile nahi mila"));
    }

    private ShopkeeperProfile lockedShopOf(UUID userId) {
        return shopRepo.findByUserIdForUpdate(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Shop profile nahi mila"));
    }

    private void assertEditable(ShopkeeperProfile shop) {
        if (shop.getVerificationStatus() == VerificationStatus.VERIFIED) {
            throw new ApiException(HttpStatus.CONFLICT, "Showroom pehle se verified hai");
        }
        if (shop.getVerificationStatus() == VerificationStatus.PENDING && shop.getSubmittedAt() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "Review ke dauran photos badli nahi ja sakti");
        }
    }

    // Purani board photo hatao (unique index ke liye flush zaroori hai)
    private void clearBoardPhoto(UUID shopId) {
        photoRepo.findByShopIdAndBoardPhotoTrue(shopId).ifPresent(old -> {
            old.setBoardPhoto(false);
            photoRepo.saveAndFlush(old);
        });
    }

    private ShopDtos.DocumentFile toFile(ShopPhoto p) {
        return new ShopDtos.DocumentFile(storage.load(p.getStorageKey()), p.getContentType(),
                p.getOriginalName() == null ? "photo" : p.getOriginalName());
    }

    private boolean matchesMagic(String contentType, byte[] b) {
        if (b.length < 4) return false;
        return switch (contentType) {
            case "image/jpeg" -> (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
            case "image/png" -> (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            default -> false;
        };
    }

    private String cleanName(String name) {
        if (name == null || name.isBlank()) return "photo";
        String cleaned = name.replaceAll("[^A-Za-z0-9._ -]", "_");
        return cleaned.length() > 200 ? cleaned.substring(0, 200) : cleaned;
    }
}