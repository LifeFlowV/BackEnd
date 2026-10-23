package br.com.lifeflow.card;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CardPurchaseRepository extends JpaRepository<CardPurchase, UUID> {
    Optional<CardPurchase> findByIdAndUserId(UUID id, UUID userId);
    List<CardPurchase> findByUserIdAndCardIdOrderByPurchaseDateDesc(UUID userId, UUID cardId);
    List<CardPurchase> findByUserId(UUID userId);

    @Query("select count(p) > 0 from CardPurchase p where p.userId = :userId and p.categoryId in :ids")
    boolean existsByUserIdAndCategoryIdIn(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);
}
