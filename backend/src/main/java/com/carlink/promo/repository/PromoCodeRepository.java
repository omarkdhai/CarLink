package com.carlink.promo.repository;

import com.carlink.promo.model.PromoCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PromoCodeRepository extends JpaRepository<PromoCode, UUID> {

    Optional<PromoCode> findByCode(String code);

    boolean existsByCode(String code);

    /**
     * Counts one use, only if the code is still usable at {@code now}. Done in
     * one statement so two orders racing for the last use cannot both get it.
     *
     * @return 1 if the use was counted, 0 if the code can no longer be used
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update PromoCode p set p.usedCount = p.usedCount + 1
             where p.id = :id
               and p.active = true
               and p.validFrom <= :now and p.validUntil > :now
               and (p.maxUses is null or p.usedCount < p.maxUses)
            """)
    int redeem(@Param("id") UUID id, @Param("now") Instant now);
}
