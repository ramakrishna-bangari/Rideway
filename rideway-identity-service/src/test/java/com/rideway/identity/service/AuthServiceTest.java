package com.rideway.identity.service;

import com.rideway.identity.config.JwtProperties;
import com.rideway.identity.dto.request.LoginRequest;
import com.rideway.identity.dto.request.RefreshTokenRequest;
import com.rideway.identity.dto.response.AuthResponse;
import com.rideway.identity.entity.RefreshToken;
import com.rideway.identity.entity.Rider;
import com.rideway.identity.repository.AdminRepository;
import com.rideway.identity.repository.DriverRepository;
import com.rideway.identity.repository.RefreshTokenRepository;
import com.rideway.identity.repository.RiderRepository;
import com.rideway.identity.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private RiderRepository riderRepository;

    @Mock
    private DriverRepository driverRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private JwtProperties jwtProperties;

    @Mock
    private AdminRepository adminRepository;

    @Mock
    private CloudinaryService cloudinaryService;

    @InjectMocks
    private AuthService authService;

    private Rider rider;

    @BeforeEach
    void setUp() {
        rider = new Rider();
        rider.setId(UUID.randomUUID());
        rider.setFullName("Ramakrishna");
        rider.setEmail("ramakrishna@gmail.com");
        rider.setPhone("9848012345");
        rider.setPasswordHash("$2a$10$storedBcryptHashValue");
        rider.setActive(true);
    }

    @Test
    void testRiderLoginSuccess() {
        when(riderRepository.findByEmailIgnoreCase("ramakrishna@gmail.com")).thenReturn(Optional.of(rider));
        when(passwordEncoder.matches("Ram@2026", "$2a$10$storedBcryptHashValue")).thenReturn(true);
        when(jwtService.generateAccessToken("ramakrishna@gmail.com", "RIDER", rider.getId().toString()))
                .thenReturn("eyJhbGciOiJIUzI1NiJ9.payload.signature");
        when(jwtService.getAccessTokenLifetimeSeconds()).thenReturn(900L);
        when(jwtProperties.getRefreshTokenDays()).thenReturn(7L);

        AuthResponse response = authService.login(new LoginRequest("ramakrishna@gmail.com", "Ram@2026"));

        assertEquals("RIDER", response.getRole());
        assertEquals("Ramakrishna", response.getFullName());
        assertNotNull(response.getAccessToken());
        assertNotNull(response.getRefreshToken());
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void testLoginWrongPasswordThrowsError() {
        when(riderRepository.findByEmailIgnoreCase("ramakrishna@gmail.com")).thenReturn(Optional.of(rider));
        when(passwordEncoder.matches("WrongPass1", "$2a$10$storedBcryptHashValue")).thenReturn(false);
        when(driverRepository.findByEmailIgnoreCase("ramakrishna@gmail.com")).thenReturn(Optional.empty());
        when(driverRepository.findByPhone("ramakrishna@gmail.com")).thenReturn(Optional.empty());
        when(adminRepository.findByEmailIgnoreCase("ramakrishna@gmail.com")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> authService.login(new LoginRequest("ramakrishna@gmail.com", "WrongPass1")));
    }

    @Test
    void testRefreshTokenRotation() {
        RefreshToken existingToken = new RefreshToken();
        existingToken.setTokenHash("sha256hash");
        existingToken.assignToRider(rider);
        existingToken.setExpiresAt(Instant.now().plusSeconds(3600));

        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(existingToken));
        when(jwtService.generateAccessToken("ramakrishna@gmail.com", "RIDER", rider.getId().toString()))
                .thenReturn("eyJhbGciOiJIUzI1NiJ9.newpayload.signature");
        when(jwtService.getAccessTokenLifetimeSeconds()).thenReturn(900L);
        when(jwtProperties.getRefreshTokenDays()).thenReturn(7L);

        AuthResponse response = authService.refresh(new RefreshTokenRequest("refreshTokenValue987"));

        assertNotNull(existingToken.getRevokedAt());
        assertEquals("eyJhbGciOiJIUzI1NiJ9.newpayload.signature", response.getAccessToken());
        verify(refreshTokenRepository).save(any(RefreshToken.class));
    }

    @Test
    void testLogoutRevokesToken() {
        RefreshToken existingToken = new RefreshToken();
        existingToken.setTokenHash("sha256hash");
        existingToken.assignToRider(rider);
        existingToken.setExpiresAt(Instant.now().plusSeconds(3600));

        when(refreshTokenRepository.findByTokenHash(any())).thenReturn(Optional.of(existingToken));

        authService.logout("refreshTokenValue987");

        assertNotNull(existingToken.getRevokedAt());
    }
}
