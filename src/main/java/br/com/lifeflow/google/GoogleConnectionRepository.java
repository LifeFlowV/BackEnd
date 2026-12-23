package br.com.lifeflow.google;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoogleConnectionRepository extends JpaRepository<GoogleConnection, UUID> {
    Optional<GoogleConnection> findByUserId(UUID userId);
}
