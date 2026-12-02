// ShopPhoto.java
package com.setabite.backend.shopkeeper.entity;

import jakarta.persistence.*;
import lombok.Getter;import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Getter
@Setter
@Table(name = "shop_photos")
public class ShopPhoto {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Setter
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "shop_profile_id")
    private ShopkeeperProfile shop;

    @Setter
    @Column(name = "storage_key", nullable = false)
    private String storageKey;

    @Column(name = "original_name")
    private String originalName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "is_board_photo", nullable = false)
    private boolean boardPhoto = false;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();
}