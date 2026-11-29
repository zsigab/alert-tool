package com.zsigab.alerttool.repository;

import com.zsigab.alerttool.model.Channel;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Reads and saves channels, and links them to subscriptions. */
public interface ChannelRepository extends JpaRepository<Channel, Long> {

    List<Channel> findByUserIdOrderByIdAsc(long userId);

    /** The enabled channels of a subscription. */
    @Query(nativeQuery = true, value = """
        SELECT c.* FROM channel c
          JOIN subscription_channel sc ON sc.channel_id = c.id
         WHERE sc.subscription_id = :subscriptionId AND c.enabled
         ORDER BY c.id
        """)
    List<Channel> findEnabledBySubscriptionId(@Param("subscriptionId") long subscriptionId);

    /** The IDs of the enabled channels of a subscription. It does not read or decrypt the targets. */
    @Query(nativeQuery = true, value = """
        SELECT c.id FROM channel c
          JOIN subscription_channel sc ON sc.channel_id = c.id
         WHERE sc.subscription_id = :subscriptionId AND c.enabled
         ORDER BY c.id
        """)
    List<Long> findEnabledIdsBySubscriptionId(@Param("subscriptionId") long subscriptionId);

    /** Links a channel to a subscription. It does nothing if the link exists. */
    @Modifying
    @Transactional
    @Query(nativeQuery = true, value = """
        INSERT INTO subscription_channel (subscription_id, channel_id)
        VALUES (:subscriptionId, :channelId) ON CONFLICT DO NOTHING
        """)
    int link(@Param("subscriptionId") long subscriptionId, @Param("channelId") long channelId);
}
