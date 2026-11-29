package com.zsigab.alerttool.service.notification;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Sends an alert as a plain text email. The SMTP server comes from the {@code spring.mail.*}
 * settings. Without {@code spring.mail.host} there is no mail sender, and each send fails
 * without a retry.
 */
@Component
public class EmailSender implements NotificationSender {

    private final ObjectProvider<JavaMailSender> mailSender;
    private final String from;

    public EmailSender(ObjectProvider<JavaMailSender> mailSender,
                       @Value("${alerttool.notification.email.from:alert-tool@localhost}") String from) {
        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public ChannelType channelType() {
        return ChannelType.EMAIL;
    }

    @Override
    public void send(Channel channel, Alert alert) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            throw new NotificationException("SMTP is not configured (spring.mail.host).", false);
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(AlertText.oneLine(channel.getTarget()));
        message.setSubject(AlertText.subject(alert));
        message.setText(AlertText.body(alert));
        try {
            sender.send(message);
        } catch (MailParseException e) {
            throw new NotificationException("The email message is not valid: " + e.getClass().getSimpleName(), false, e);
        } catch (MailException e) {
            // The text of an SMTP answer can hold the address of the recipient. Show the type only.
            throw new NotificationException("Email send failed: " + e.getClass().getSimpleName(), true, e);
        }
    }
}
