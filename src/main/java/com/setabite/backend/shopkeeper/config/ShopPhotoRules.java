// ShopPhotoRules.java
package com.setabite.backend.shopkeeper.config;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.shopkeeper.repository.ShopPhotoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class ShopPhotoRules {

    public static final int MIN_PHOTOS = 2;
    public static final int MAX_PHOTOS = 8;

    private final ShopPhotoRepository photoRepo;

    public ShopPhotoRules(ShopPhotoRepository photoRepo) {
        this.photoRepo = photoRepo;
    }

    /** Submit aur approve, dono se pehle chalta hai */
    public void assertComplete(UUID shopId) {
        long count = photoRepo.countByShopId(shopId);
        if (count < MIN_PHOTOS) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Kam se kam " + MIN_PHOTOS + " shop photos zaroori hain (abhi " + count + " hain)");
        }
        if (count > MAX_PHOTOS) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Zyada se zyada " + MAX_PHOTOS + " photos allowed hain");
        }
        if (!photoRepo.existsByShopIdAndBoardPhotoTrue(shopId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Shop ke board wali photo mark karna zaroori hai");
        }
    }
}