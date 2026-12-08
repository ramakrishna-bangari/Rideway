package com.rideway.identity.repository;

import com.rideway.identity.entity.Driver;
import com.rideway.identity.entity.RefreshToken;
import com.rideway.identity.entity.Rider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, UUID> {

    Optional<RefreshToken> findByTokenHash(String tokenHash);

    void deleteByRider(Rider rider);

    void deleteByDriver(Driver driver);

    @Modifying
    @Query("DELETE FROM RefreshToken t WHERE t.expiresAt < :now OR t.revokedAt < :cutoff")
    void deleteOldTokens(@Param("now") Instant now, @Param("cutoff") Instant cutoff);
}
