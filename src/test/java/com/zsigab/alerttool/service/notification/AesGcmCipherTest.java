package com.zsigab.alerttool.service.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zsigab.alerttool.model.converter.EncryptedStringConverter;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class AesGcmCipherTest {

    static final String KEY = Base64.getEncoder().encodeToString("0123456789abcdef0123456789abcdef".getBytes());
    static final String OTHER_KEY = Base64.getEncoder().encodeToString("fedcba9876543210fedcba9876543210".getBytes());

    private final AesGcmCipher cipher = new AesGcmCipher(KEY);

    @Test
    void roundTripGivesTheSameText() {
        String url = "https://hooks.slack.com/services/T000/B000/secret-token";

        String encrypted = cipher.encrypt(url);

        assertThat(encrypted).startsWith("v1:").doesNotContain("secret-token");
        assertThat(cipher.decrypt(encrypted)).isEqualTo(url);
    }

    @Test
    void roundTripKeepsUnicodeAndEmptyText() {
        assertThat(cipher.decrypt(cipher.encrypt("árvíztűrő ☃"))).isEqualTo("árvíztűrő ☃");
        assertThat(cipher.decrypt(cipher.encrypt(""))).isEmpty();
    }

    @Test
    void eachEncryptionUsesANewIv() {
        assertThat(cipher.encrypt("same")).isNotEqualTo(cipher.encrypt("same"));
    }

    @Test
    void changedValueIsRejected() {
        String encrypted = cipher.encrypt("secret");
        byte[] data = Base64.getDecoder().decode(encrypted.substring(3));
        data[data.length - 1] ^= 1;
        String changed = "v1:" + Base64.getEncoder().encodeToString(data);

        assertThatThrownBy(() -> cipher.decrypt(changed)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void otherKeyIsRejected() {
        String encrypted = cipher.encrypt("secret");

        assertThatThrownBy(() -> new AesGcmCipher(OTHER_KEY).decrypt(encrypted))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void unknownFormatAndShortValueAreRejected() {
        assertThatThrownBy(() -> cipher.decrypt("plain")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cipher.decrypt("v1:AAAA")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cipher.decrypt("v1:***")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void badKeyStopsTheStart() {
        assertThatThrownBy(() -> new AesGcmCipher("")).hasMessageContaining("ALERTTOOL_ENCRYPTION_KEY");
        assertThatThrownBy(() -> new AesGcmCipher(null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AesGcmCipher("change-me!")).hasMessageContaining("Base64");
        assertThatThrownBy(() -> new AesGcmCipher(Base64.getEncoder().encodeToString(new byte[16])))
            .hasMessageContaining("32 bytes");
    }

    @Test
    void converterHandlesNull() {
        EncryptedStringConverter converter = new EncryptedStringConverter(cipher);

        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
        assertThat(converter.convertToEntityAttribute(converter.convertToDatabaseColumn("x"))).isEqualTo("x");
    }
}
