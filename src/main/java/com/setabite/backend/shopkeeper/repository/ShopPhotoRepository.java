// ShopPhotoRepository.java
package com.setabite.backend.shopkeeper.repository;

import com.setabite.backend.shopkeeper.entity.ShopPhoto;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShopPhotoRepository extends JpaRepository<ShopPhoto, UUID> {
    List<ShopPhoto> findByShopIdOrderByUploadedAtAsc(UUID shopId);
    Optional<ShopPhoto> findByIdAndShopId(UUID id, UUID shopId);
    Optional<ShopPhoto> findByShopIdAndBoardPhotoTrue(UUID shopId);
    boolean existsByShopIdAndBoardPhotoTrue(UUID shopId);
    long countByShopId(UUID shopId);
}