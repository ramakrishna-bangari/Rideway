package com.rideway.identity.service;

import com.rideway.identity.dto.request.LoginRequest;
import com.rideway.identity.dto.request.RegistrationOtpRequest;
import com.rideway.identity.dto.response.AuthResponse;
import com.rideway.identity.entity.Rider;
import com.rideway.identity.repository.DriverRepository;
import com.rideway.identity.repository.RefreshTokenRepository;
import com.rideway.identity.repository.RiderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OtpServiceTest {

    @Mock
    private TwoFactorService twoFactorService;

    @Mock
    private RiderRepository riderRepository;

    @Mock
    private DriverRepository driverRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private AuthService authService;

    @InjectMocks
    private OtpService otpService;

    @Test
    void testSendRegistrationOtp() {
        RegistrationOtpRequest request = createRiderRequest();
        when(twoFactorService.formatIndianMobileNumber("9848054321")).thenReturn("919848054321");
        when(riderRepository.findByEmailIgnoreCase("ram@gmail.com")).thenReturn(Optional.empty());
        when(driverRepository.findByEmailIgnoreCase("ram@gmail.com")).thenReturn(Optional.empty());
        when(riderRepository.findAll()).thenReturn(List.of());
        when(driverRepository.findAll()).thenReturn(List.of());

        Map<String, Object> result = otpService.requestRegistrationOtp(request);

        assertEquals(true, result.get("success"));
        assertNotNull(result.get("transactionId"));
        assertTrue(result.get("transactionId").toString().startsWith("reg_"));
        verify(twoFactorService).sendOtp("919848054321");
    }

    @Test
    void testDuplicateEmailBlocked() {
        RegistrationOtpRequest request = createRiderRequest();
        Rider existing = new Rider();
        existing.setEmail("ram@gmail.com");
        existing.setActive(true);

        when(twoFactorService.formatIndianMobileNumber("9848054321")).thenReturn("919848054321");
        when(riderRepository.findByEmailIgnoreCase("ram@gmail.com")).thenReturn(Optional.of(existing));

        assertThrows(IllegalArgumentException.class, () -> otpService.requestRegistrationOtp(request));
        verify(twoFactorService, never()).sendOtp(any());
    }

    @Test
    void testConfirmRegistrationSavesRider() {
        RegistrationOtpRequest request = createRiderRequest();
        when(twoFactorService.formatIndianMobileNumber("9848054321")).thenReturn("919848054321");
        when(riderRepository.findByEmailIgnoreCase("ram@gmail.com")).thenReturn(Optional.empty());
        when(driverRepository.findByEmailIgnoreCase("ram@gmail.com")).thenReturn(Optional.empty());
        when(riderRepository.findAll()).thenReturn(List.of());
        when(driverRepository.findAll()).thenReturn(List.of());

        String txId = otpService.requestRegistrationOtp(request).get("transactionId").toString();

        when(passwordEncoder.encode("Ram@2026")).thenReturn("$2a$10$encodedPassword");
        when(authService.loginRider(any(LoginRequest.class)))
                .thenReturn(new AuthResponse("r-101", "Ram", "ram@gmail.com", "RIDER", "eyJhbGciOiJIUzI1NiJ9.token", "refresh123", 900L));

        AuthResponse authResponse = otpService.confirmRegistration(txId, "482910");

        assertEquals("Ram", authResponse.getFullName());
        verify(twoFactorService).verifyOtp("919848054321", "482910");
        verify(riderRepository).save(any(Rider.class));
    }

    @Test
    void testWrongOtpDecrementsAttempts() {
        RegistrationOtpRequest request = createRiderRequest();
        when(twoFactorService.formatIndianMobileNumber("9848054321")).thenReturn("919848054321");
        when(riderRepository.findByEmailIgnoreCase("ram@gmail.com")).thenReturn(Optional.empty());
        when(driverRepository.findByEmailIgnoreCase("ram@gmail.com")).thenReturn(Optional.empty());
        when(riderRepository.findAll()).thenReturn(List.of());
        when(driverRepository.findAll()).thenReturn(List.of());

        String txId = otpService.requestRegistrationOtp(request).get("transactionId").toString();
        when(twoFactorService.verifyOtp("919848054321", "111222"))
                .thenThrow(new IllegalArgumentException("Invalid OTP"));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> otpService.confirmRegistration(txId, "111222"));
        assertTrue(ex.getMessage().contains("2 attempts remaining"));
        verify(riderRepository, never()).save(any());
    }

    private RegistrationOtpRequest createRiderRequest() {
        RegistrationOtpRequest request = new RegistrationOtpRequest();
        request.setRole("RIDER");
        request.setFullName("Ram");
        request.setEmail("ram@gmail.com");
        request.setPhone("9848054321");
        request.setPassword("Ram@2026");
        return request;
    }
}
