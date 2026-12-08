package com.rideway.dispatch_service.controller;

import com.rideway.dispatch_service.dto.request.UpdateDriverLocationRequest;
import com.rideway.dispatch_service.security.AuthenticatedDriverResolver;
import com.rideway.dispatch_service.service.DriverGeoLocationService;
import com.rideway.dispatch_service.service.DriverLocationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.geo.Point;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/dispatch")
@RequiredArgsConstructor
public class DriverLocationController {

    private final DriverLocationService driverLocationService;
    private final DriverGeoLocationService geoLocationService;
    private final AuthenticatedDriverResolver driverResolver;

    @PutMapping("/location")
    public ResponseEntity<Void> updateDriverLocation(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody(required = false) UpdateDriverLocationRequest request) {
        UUID driverId = driverResolver.resolveDriverId(jwt);

        if (request == null || request.getLatitude() == null || request.getLongitude() == null) {
            return ResponseEntity.badRequest().build();
        }

        driverLocationService.validateAndRecordLocation(driverId, request.getLatitude(), request.getLongitude());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/drivers/{driverId}/location")
    public ResponseEntity<?> getDriverLocation(@PathVariable UUID driverId) {
        Point pt = geoLocationService.getDriverLocation(driverId.toString());
        if (pt != null) {
            return ResponseEntity.ok(Map.of("driverId", driverId, "latitude", pt.getY(), "longitude", pt.getX()));
        }
        return ResponseEntity.noContent().build();
    }
}
