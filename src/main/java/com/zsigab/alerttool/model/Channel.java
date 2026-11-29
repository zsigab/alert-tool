package com.zsigab.alerttool.model;

import com.zsigab.alerttool.model.converter.EncryptedStringConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A row of the table {@code channel}: where a user wants to get alerts. The target is an email
 * address or a Slack webhook URL. The database stores it encrypted in {@code config_enc}.
 * {@link #toString()} does not show the target.
 */
@Entity
@Table(name = "channel")
public class Channel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChannelType type;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(name = "config_enc", nullable = false)
    private String target;

    @Column(nullable = false)
    private boolean enabled = true;

    protected Channel() {
    }

    public Channel(long userId, ChannelType type, String target, boolean enabled) {
        this.userId = userId;
        this.type = type;
        this.target = target;
        this.enabled = enabled;
    }

    public Long getId() {
        return id;
    }

    public long getUserId() {
        return userId;
    }

    public ChannelType getType() {
        return type;
    }

    /** The email address or the Slack webhook URL, as plain text. */
    public String getTarget() {
        return target;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String toString() {
        return "Channel[id=" + id + ", type=" + type + ", enabled=" + enabled + "]";
    }
}
