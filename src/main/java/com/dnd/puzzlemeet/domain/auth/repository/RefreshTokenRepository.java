package com.dnd.puzzlemeet.domain.auth.repository;

import com.dnd.puzzlemeet.domain.auth.entity.RefreshToken;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RefreshTokenRepository extends JpaRepository<RefreshToken, Long> {

  Optional<RefreshToken> findByTokenHash(String tokenHash);

  void deleteAllByUserId(Long userId);

  @Modifying
  @Query("delete from RefreshToken rt where rt.expiresAt < :now")
  int deleteAllExpired(@Param("now") LocalDateTime now);
}
