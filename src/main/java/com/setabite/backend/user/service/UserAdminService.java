package com.setabite.backend.user.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.influencer.repository.InfluencerProfileRepository;
import com.setabite.backend.shopkeeper.repository.ShopkeeperProfileRepository;
import com.setabite.backend.user.repository.UserRepository;
import com.setabite.backend.user.dto.AdminUserDtos.AdminUserView;
import com.setabite.backend.user.entity.User;
import com.setabite.backend.user.enums.Role;
import com.setabite.backend.user.enums.VerificationStatus;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserAdminService {

    private final UserRepository userRepo;
    private final InfluencerProfileRepository influencerRepo;
    private final ShopkeeperProfileRepository shopRepo;
    private final UserStatusService userStatus;

    @Transactional(readOnly = true)
    public Page<AdminUserView> list(Role role, Boolean enabled, String q, Pageable pageable) {
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (role != null) ps.add(cb.equal(root.get("role"), role));
            if (enabled != null) ps.add(cb.equal(root.get("enabled"), enabled));
            if (q != null && !q.isBlank()) {
                String like = "%" + escapeLike(q.trim().toLowerCase()) + "%";
                ps.add(cb.or(
                        cb.like(cb.lower(root.get("name")), like, '\\'),
                        cb.like(cb.lower(root.get("email")), like, '\\')));
            }
            return cb.and(ps.toArray(new Predicate[0]));
        };
        return userRepo.findAll(spec, pageable).map(this::toView);
    }

    @Transactional(readOnly = true)
    public AdminUserView get(UUID id) {
        return toView(find(id));
    }

    @Transactional
    public AdminUserView disable(UUID targetId, UUID adminId, String reason) {
        User u = find(targetId);
        if (u.getId().equals(adminId)) {
            throw new ApiException(HttpStatus.CONFLICT, "Apna account disable nahi kar sakte");
        }
        if (u.getRole() == Role.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Admin account disable nahi ho sakta");
        }
        if (!u.isEnabled()) {
            throw new ApiException(HttpStatus.CONFLICT, "User pehle se disabled hai");
        }
        u.setEnabled(false);
        u.setDisabledAt(Instant.now());
        u.setDisabledBy(adminId);
        u.setDisabledReason(reason.trim());
        userStatus.setAfterCommit(u.getId(), false);
        return toView(u);
    }

    @Transactional
    public AdminUserView enable(UUID targetId) {
        User u = find(targetId);
        if (u.isEnabled()) {
            throw new ApiException(HttpStatus.CONFLICT, "User pehle se enabled hai");
        }
        u.setEnabled(true);
        u.setDisabledAt(null);
        u.setDisabledBy(null);
        u.setDisabledReason(null);
        userStatus.setAfterCommit(u.getId(), true);
        return toView(u);
    }

    // ---------- helpers ----------
    private User find(UUID id) {
        return userRepo.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User nahi mila"));
    }

    private String escapeLike(String s) {
        return s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private AdminUserView toView(User u) {
        VerificationStatus vs = null;
        String city = null;
        String shopName = null;

        if (u.getRole() == Role.INFLUENCER) {
            var p = influencerRepo.findByUserId(u.getId()).orElse(null);
            if (p != null) {
                vs = p.getVerificationStatus();
                city = p.getCity();
            }
        } else if (u.getRole() == Role.SHOPKEEPER) {
            var s = shopRepo.findByUserId(u.getId()).orElse(null);
            if (s != null) {
                vs = s.getVerificationStatus();
                city = s.getCity();
                shopName = s.getShopName();
            }
        }
        return new AdminUserView(u.getId(), u.getName(), u.getEmail(), u.getRole(), u.isEnabled(),
                u.getCreatedAt(), u.getDisabledAt(), u.getDisabledReason(), vs, city, shopName);
    }
}