package com.anupam.listennotify.listen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class NotificationPayloadTest {

    @Test
    void parsesIdOnlyPayload() {
        assertThat(NotificationPayload.parseId("{\"id\":42}")).isEqualTo(42L);
    }

    @Test
    void ignoresExtraFields() {
        assertThat(NotificationPayload.parseId("{\"id\": 7, \"event\": \"INSERT\"}")).isEqualTo(7L);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "not json", "[1,2]", "42", "{}", "{\"id\":\"5\"}", "{\"id\":1.5}",
            "{\"id\":0}", "{\"id\":-3}", "{\"id\":null}", "{\"id\":99999999999999999999}"})
    void rejectsInvalidPayloads(String payload) {
        assertThatThrownBy(() -> NotificationPayload.parseId(payload))
                .isInstanceOf(InvalidPayloadException.class);
    }

    @Test
    void rejectsPayloadAtTheServerLimit() {
        String big = "{\"id\":1,\"pad\":\"" + "x".repeat(NotificationPayload.MAX_LENGTH) + "\"}";
        assertThatThrownBy(() -> NotificationPayload.parseId(big)).isInstanceOf(InvalidPayloadException.class);
    }
}
