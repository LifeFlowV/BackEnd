package br.com.lifeflow.auth.signup;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface PendingSignupRepository extends JpaRepository<PendingSignup, UUID> {

    @Query("select p from PendingSignup p where p.tokenHash = :hash and p.usedAt is null and p.expiresAt > :now")
    Optional<PendingSignup> findUsable(@Param("hash") String hash, @Param("now") Instant now);

    long countByEmailAndCreatedAtAfter(String email, Instant after);

    long countByCreatedAtAfter(Instant after);

    /** Consome o link de forma atômica: devolve 1 só para quem usar primeiro, e apenas dentro da validade. */
    @Modifying
    @Query("update PendingSignup p set p.usedAt = :now where p.tokenHash = :hash and p.usedAt is null and p.expiresAt > :now")
    int consume(@Param("hash") String hash, @Param("now") Instant now);

    @Modifying
    @Query("update PendingSignup p set p.usedAt = :now where p.email = :email and p.usedAt is null")
    int invalidateAll(@Param("email") String email, @Param("now") Instant now);

    @Modifying
    @Query("delete from PendingSignup p where p.createdAt < :before")
    int deleteOlderThan(@Param("before") Instant before);
}
