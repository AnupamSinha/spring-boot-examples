package com.anupam.pg17.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class EventServiceTest {

    private final EventRepository repository = mock(EventRepository.class);
    private final EventService service = new EventService(repository, new ObjectMapper());

    @Test
    void storesValidObjectUnchanged() {
        when(repository.insert(anyString())).thenReturn(42L);
        String json = "{\"event\":\"order_placed\",\"items\":[]}";

        assertThat(service.record(json)).isEqualTo(42L);

        verify(repository).insert(json);
    }

    @Test
    void rejectsBlankInvalidAndNonObjectDocuments() {
        for (String bad : new String[] {null, "", "  ", "{broken", "[1,2]", "\"text\"", "42", "null"}) {
            assertThatThrownBy(() -> service.record(bad))
                    .as("input %s", bad)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsOversizedDocument() {
        String big = "{\"a\":\"" + "x".repeat(EventService.MAX_JSON_CHARS) + "\"}";
        assertThatThrownBy(() -> service.record(big))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("larger");
    }
}
