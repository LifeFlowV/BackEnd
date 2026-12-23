package br.com.lifeflow.google;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GoogleLinkRepository extends JpaRepository<GoogleLink, UUID> {
    List<GoogleLink> findByUserId(UUID userId);
}
