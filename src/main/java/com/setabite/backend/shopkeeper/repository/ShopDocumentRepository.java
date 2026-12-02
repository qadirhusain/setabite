package com.setabite.backend.shopkeeper.repository;

import com.setabite.backend.shopkeeper.entity.ShopDocument;
import com.setabite.backend.shopkeeper.enums.DocType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.*;

public interface ShopDocumentRepository extends JpaRepository<ShopDocument, UUID> {
    Optional<ShopDocument> findByShopIdAndDocType(UUID shopId, DocType docType);
    List<ShopDocument> findByShopId(UUID shopId);
    long countByShopId(UUID shopId);
}
