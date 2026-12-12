package com.hyperlocal.admin.dto;

import com.hyperlocal.catalog.entity.Shop;
import com.hyperlocal.catalog.enums.ShopStatus;

public record AdminShopResponse(
        Long id,
        String name,
        String address,
        String phone,
        Double latitude,
        Double longitude,
        ShopStatus status,
        Long ownerId,
        String ownerName,
        String ownerEmail
) {
    public static AdminShopResponse from(Shop shop) {
        var owner = shop.getOwner();
        return new AdminShopResponse(
                shop.getId(),
                shop.getName(),
                shop.getAddress(),
                shop.getPhone(),
                shop.getLatitude(),
                shop.getLongitude(),
                shop.getStatus(),
                owner != null ? owner.getId() : null,
                owner != null ? owner.getName() : null,
                owner != null ? owner.getEmail() : null
        );
    }
}
