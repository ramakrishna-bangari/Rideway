package com.rideway.dispatch_service.controller;

import com.rideway.dispatch_service.dto.request.UpdateAvailabilityRequest;
import com.rideway.dispatch_service.dto.response.DriverAvailabilityResponse;
import com.rideway.dispatch_service.security.AuthenticatedDriverResolver;
import com.rideway.dispatch_service.service.DriverAvailabilityService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/api/dispatch/drivers/availability")
@RequiredArgsConstructor
public class DriverAvailabilityController {

    private final DriverAvailabilityService availabilityService;
    private final AuthenticatedDriverResolver driverResolver;

    @PutMapping
    public ResponseEntity<DriverAvailabilityResponse> updateAvailability(
            @RequestBody UpdateAvailabilityRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        if (request == null || request.getStatus() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Availability status is required");
        }
        UUID driverId = driverResolver.resolveDriverId(jwt);
        return ResponseEntity.ok(availabilityService.updateAvailability(driverId, request));
    }

    @GetMapping
    public ResponseEntity<DriverAvailabilityResponse> getAvailability(@AuthenticationPrincipal Jwt jwt) {
        UUID driverId = driverResolver.resolveDriverId(jwt);
        return ResponseEntity.ok(availabilityService.getAvailability(driverId));
    }
}
