package com.zsigab.alerttool.service.notification;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;

/** Sends an alert on one kind of channel. A new channel kind needs a new bean of this type. */
public interface NotificationSender {

    /** The kind of channel that this sender serves. */
    ChannelType channelType();

    /** Sends the alert. Throws {@link NotificationException} if it fails. */
    void send(Channel channel, Alert alert);
}
