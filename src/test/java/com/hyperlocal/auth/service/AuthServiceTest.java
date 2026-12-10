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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Map;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private ShopRepository shopRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private DeliveryPartnerRepository deliveryPartnerRepository;

    @InjectMocks
    private AuthService authService;

    private RegisterRequest request;
    private User user;

    @BeforeEach
    void setUp() {
        request = new RegisterRequest();
        request.setName("John Doe");
        request.setEmail("john@example.com");
        request.setPassword("password123");

        user = new User();
        user.setId(1L);
        user.setName("John Doe");
        user.setEmail("john@example.com");
        user.setPassword("encodedPassword");
        user.setRole(Role.CUSTOMER);
    }

    @Test
    void testRegister_Success() {
        when(userRepository.existsByEmail("john@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encodedPassword");
        when(userRepository.save(any(User.class))).thenReturn(user);

        UserResponse response = authService.register(request);

        assertNotNull(response);
        assertEquals(1L, response.getId());
        assertEquals("John Doe", response.getName());
        assertEquals("john@example.com", response.getEmail());
        assertEquals(Role.CUSTOMER, response.getRole());
    }

    @Test
    void testRegister_UserAlreadyExists() {
        when(userRepository.existsByEmail("john@example.com")).thenReturn(true);

        assertThrows(UserAlreadyExistsException.class, () -> authService.register(request));
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void testLogin_DeliveryPartner_IncludesIdAndPartnerIdClaims() {
        User partnerUser = new User();
        partnerUser.setId(42L);
        partnerUser.setName("Rider One");
        partnerUser.setEmail("rider@example.com");
        partnerUser.setPassword("encodedPassword");
        partnerUser.setRole(Role.DELIVERY_PARTNER);

        DeliveryPartner partner = new DeliveryPartner();
        partner.setId(7L);
        partner.setUser(partnerUser);

        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setEmail("rider@example.com");
        loginRequest.setPassword("password123");

        when(userRepository.findByEmail("rider@example.com")).thenReturn(Optional.of(partnerUser));
        when(deliveryPartnerRepository.findByUserId(42L)).thenReturn(Optional.of(partner));
        when(jwtService.generateToken(any(Map.class), eq(partnerUser))).thenReturn("mock-jwt-token");

        LoginResponse response = authService.login(loginRequest);

        assertNotNull(response);
        assertEquals("mock-jwt-token", response.getToken());
        assertEquals(42L, response.getUser().getId());

        ArgumentCaptor<Map<String, Object>> claimsCaptor = ArgumentCaptor.forClass(Map.class);
        verify(jwtService).generateToken(claimsCaptor.capture(), eq(partnerUser));
        Map<String, Object> claims = claimsCaptor.getValue();
        assertEquals(42L, claims.get("id"));
        assertEquals("DELIVERY_PARTNER", claims.get("role"));
        assertEquals("Rider One", claims.get("name"));
        assertEquals(7L, claims.get("partnerId"));
        verify(authenticationManager).authenticate(any(UsernamePasswordAuthenticationToken.class));
    }
}
