package com.carlink.renewal.repository;

import com.carlink.renewal.model.StickerRenewal;
import com.carlink.sticker.model.Sticker;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface StickerRenewalRepository extends JpaRepository<StickerRenewal, UUID> {

    List<StickerRenewal> findByOrderId(UUID orderId);

    /** The stickers a renewal order extends, to reprint them. */
    @Query("select s from StickerRenewal r join r.sticker s where r.order.id = :orderId order by s.createdAt, s.id")
    List<Sticker> findStickers(@Param("orderId") UUID orderId);

    /** Which of these stickers already have a renewal waiting to be delivered. */
    @Query("""
            select r.sticker.id from StickerRenewal r
             where r.sticker.id in :stickerIds
               and r.order.status = com.carlink.order.model.OrderStatus.PLACED""")
    Set<UUID> findPendingStickerIds(@Param("stickerIds") Collection<UUID> stickerIds);
}
