package br.com.lifeflow.debt;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DebtRepository extends JpaRepository<Debt, UUID> {
    List<Debt> findByUserId(UUID userId);
    Optional<Debt> findByIdAndUserId(UUID id, UUID userId);

    @Query("select count(d) > 0 from Debt d where d.userId = :userId and d.categoryId in :ids")
    boolean existsByUserIdAndCategoryIdIn(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);
}
