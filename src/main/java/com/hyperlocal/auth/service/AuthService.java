package com.hyperlocal.auth.service;

import com.hyperlocal.auth.dto.LoginRequest;
import com.hyperlocal.auth.dto.LoginResponse;
import com.hyperlocal.auth.dto.RegisterRequest;
import com.hyperlocal.auth.dto.UserResponse;
import com.hyperlocal.auth.entity.User;
import com.hyperlocal.auth.enums.Role;
import com.hyperlocal.auth.exception.UserAlreadyExistsException;
import com.hyperlocal.auth.repository.UserRepository;
import com.hyperlocal.auth.security.JwtService;
import com.hyperlocal.catalog.repository.ShopRepository;
import com.hyperlocal.dispatch.entity.DeliveryPartner;
import com.hyperlocal.dispatch.repository.DeliveryPartnerRepository;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import java.util.HashMap;
import java.util.Map;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final ShopRepository shopRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;

    private final DeliveryPartnerRepository deliveryPartnerRepository;

    public AuthService(UserRepository userRepository,
                       ShopRepository shopRepository,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       AuthenticationManager authenticationManager,
                       DeliveryPartnerRepository deliveryPartnerRepository) {
        this.userRepository = userRepository;
        this.shopRepository = shopRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
        this.deliveryPartnerRepository = deliveryPartnerRepository;
    }

    @org.springframework.transaction.annotation.Transactional
    public UserResponse register(RegisterRequest request) {
        if (userRepository.existsByEmail(request.getEmail())) {
            throw new UserAlreadyExistsException("Email is already registered");
        }

        User user = new User();
        user.setName(request.getName());
        user.setEmail(request.getEmail());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setRole(request.getRole() != null ? request.getRole() : Role.CUSTOMER);

        User savedUser = userRepository.save(user);

        if (savedUser.getRole() == Role.DELIVERY_PARTNER) {
            DeliveryPartner partner = new DeliveryPartner();
            partner.setUser(savedUser);
            partner.setVehicleType("BIKE"); // Default
            deliveryPartnerRepository.save(partner);
        }

        return new UserResponse(
                savedUser.getId(),
                savedUser.getName(),
                savedUser.getEmail(),
                savedUser.getRole()
        );
    }

    public LoginResponse login(LoginRequest request) {
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.getEmail(),
                        request.getPassword()
                )
        );

        User user = userRepository.findByEmail(request.getEmail())
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));

        Long shopId = null;
        if (user.getRole() == Role.SHOP_OWNER) {
            shopId = shopRepository.findFirstByOwnerId(user.getId())
                    .map(shop -> shop.getId())
                    .orElse(null);
        }

        Map<String, Object> extraClaims = new HashMap<>();
        extraClaims.put("id", user.getId());
        extraClaims.put("role", user.getRole().name());
        extraClaims.put("name", user.getName());
        if (shopId != null) {
            extraClaims.put("shopId", shopId);
        }
        if (user.getRole() == Role.DELIVERY_PARTNER) {
            deliveryPartnerRepository.findByUserId(user.getId())
                    .ifPresent(partner -> extraClaims.put("partnerId", partner.getId()));
        }

        String jwtToken = jwtService.generateToken(extraClaims, user);

        UserResponse userResponse = new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole(),
                shopId
        );

        return new LoginResponse(jwtToken, userResponse);
    }
}
