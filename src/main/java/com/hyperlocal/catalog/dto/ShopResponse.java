package com.hyperlocal.catalog.dto;

public class ShopResponse {
    private Long id;
    private String name;
    private String address;
    private String phone;
    private Long ownerId;
    private Double latitude;
    private Double longitude;

    // Constructor to easily map from Entity
    public ShopResponse(Long id, String name, String address, String phone , Long ownerId) {
        this.id = id;
        this.name = name;
        this.address = address;
        this.phone = phone;
        this.ownerId = ownerId;
    }

    public ShopResponse(Long id, String name, String address, String phone, Long ownerId, Double latitude, Double longitude) {
        this.id = id;
        this.name = name;
        this.address = address;
        this.phone = phone;
        this.ownerId = ownerId;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    // Getters
    public Long getId() { return id; }
    public String getName() { return name; }
    public String getAddress() { return address; }
    public String getPhone() { return phone; }
    public Long getOwnerId() { return ownerId; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
}
