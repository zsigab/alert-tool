package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.model.Alert;
import com.zsigab.alerttool.model.Channel;
import com.zsigab.alerttool.model.ChannelType;
import com.zsigab.alerttool.model.Severity;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

class EmailSenderTest {

    @SuppressWarnings("unchecked")
    private final ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
    private final JavaMailSender mail = mock(JavaMailSender.class);
    private final EmailSender sender = new EmailSender(provider, "alerts@example.org");
    private final Channel channel = new Channel(1, ChannelType.EMAIL, "user@example.com", true);

    private Alert alert(String title) {
        return new Alert("e1", title, "Big one", "https://example.org/q", Severity.HIGH,
            Instant.parse("2026-11-29T12:00:00Z"), null, null, List.of(), List.of());
    }

    @Test
    void sendsAPlainTextMessage() {
        when(provider.getIfAvailable()).thenReturn(mail);

        sender.send(channel, alert("Quake"));

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(captor.capture());
        SimpleMailMessage message = captor.getValue();
        assertThat(message.getFrom()).isEqualTo("alerts@example.org");
        assertThat(message.getTo()).containsExactly("user@example.com");
        assertThat(message.getSubject()).isEqualTo("[Alert] Quake");
        assertThat(message.getText()).contains("Quake").contains("Severity: HIGH").contains("Big one")
            .contains("https://example.org/q");
        assertThat(sender.channelType()).isEqualTo(ChannelType.EMAIL);
    }

    @Test
    void lineBreaksInTheTitleCannotInjectHeaders() {
        when(provider.getIfAvailable()).thenReturn(mail);

        sender.send(channel, alert("Quake\r\nBcc: evil@example.com"));

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(captor.capture());
        assertThat(captor.getValue().getSubject()).doesNotContain("\n").doesNotContain("\r");
    }

    @Test
    void missingSmtpConfigurationFailsWithoutRetry() {
        when(provider.getIfAvailable()).thenReturn(null);

        assertThatThrownBy(() -> sender.send(channel, alert("Quake")))
            .isInstanceOfSatisfying(NotificationException.class, e -> assertThat(e.isRetryable()).isFalse());
    }

    @Test
    void sendErrorCanBeRetried() {
        when(provider.getIfAvailable()).thenReturn(mail);
        doThrow(new MailSendException("connection refused")).when(mail).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> sender.send(channel, alert("Quake")))
            .isInstanceOfSatisfying(NotificationException.class, e -> assertThat(e.isRetryable()).isTrue());
    }

    @Test
    void errorTextHasNoMailExceptionMessage() {
        when(provider.getIfAvailable()).thenReturn(mail);
        doThrow(new MailSendException("550 user@example.com rejected")).when(mail).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> sender.send(channel, alert("Quake")))
            .hasMessageContaining("MailSendException").hasMessageNotContaining("user@example.com");
    }

    @Test
    void invalidMessageCannotBeRetried() {
        when(provider.getIfAvailable()).thenReturn(mail);
        doThrow(new MailParseException("bad address")).when(mail).send(any(SimpleMailMessage.class));

        assertThatThrownBy(() -> sender.send(channel, alert("Quake")))
            .isInstanceOfSatisfying(NotificationException.class, e -> assertThat(e.isRetryable()).isFalse());
    }
}
