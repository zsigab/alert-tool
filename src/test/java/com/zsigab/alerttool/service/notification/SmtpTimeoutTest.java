package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/** Shows that the SMTP time limits work and that the application settings have them. */
class SmtpTimeoutTest {

    @Test
    void applicationSettingsHaveTheSmtpTimeoutsAndThreeSchedulerThreads() {
        YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        Properties props = yaml.getObject();

        assertThat(props).isNotNull();
        assertThat(props.getProperty("spring.mail.properties.mail.smtp.connectiontimeout")).isEqualTo("10000");
        assertThat(props.getProperty("spring.mail.properties.mail.smtp.timeout")).isEqualTo("15000");
        assertThat(props.getProperty("spring.mail.properties.mail.smtp.writetimeout")).isEqualTo("15000");
        assertThat(props.getProperty("spring.task.scheduling.pool.size")).isEqualTo("3");
    }

    @Test
    void serverThatNeverAnswersEndsWithATimeout() throws Exception {
        try (ServerSocket silent = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            JavaMailSenderImpl mail = new JavaMailSenderImpl();
            mail.setHost("127.0.0.1");
            mail.setPort(silent.getLocalPort());
            Properties props = mail.getJavaMailProperties();
            props.put("mail.smtp.connectiontimeout", "500");
            props.put("mail.smtp.timeout", "500");
            props.put("mail.smtp.writetimeout", "500");
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom("a@example.org");
            message.setTo("b@example.org");
            message.setSubject("s");
            message.setText("t");

            long start = System.nanoTime();
            assertThatThrownBy(() -> mail.send(message)).isInstanceOf(MailException.class);
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
        }
    }
}
