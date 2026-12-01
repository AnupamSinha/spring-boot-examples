package com.anupam.pg17.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ShipmentServiceTest {

    private final InventoryRepository repository = mock(InventoryRepository.class);
    private final ShipmentService service = new ShipmentService(repository);

    @Test
    @SuppressWarnings("unchecked")
    void sameSkuIsCombinedBeforeTheMerge() {
        when(repository.mergeShipment(anyList(), anyBoolean())).thenReturn(List.of());

        service.apply(new ShipmentRequest(List.of(
                new ShipmentLine("SKU-1", "Widget", 5),
                new ShipmentLine("SKU-2", "Gadget", 1),
                new ShipmentLine(" SKU-1 ", "Other name", 7)), false));

        ArgumentCaptor<List<ShipmentLine>> captor = ArgumentCaptor.forClass(List.class);
        verify(repository).mergeShipment(captor.capture(), eq(false));
        assertThat(captor.getValue()).containsExactly(
                new ShipmentLine("SKU-1", "Widget", 12),
                new ShipmentLine("SKU-2", "Gadget", 1));
    }

    @Test
    void pruneFlagIsPassedThrough() {
        when(repository.mergeShipment(anyList(), anyBoolean())).thenReturn(List.of());

        service.apply(new ShipmentRequest(List.of(new ShipmentLine("A", "a", 1)), true));

        verify(repository).mergeShipment(anyList(), eq(true));
    }

    @Test
    void countsRowsPerMergeAction() {
        when(repository.mergeShipment(anyList(), anyBoolean())).thenReturn(List.of(
                new MergeRow("INSERT", "A", "a", 1),
                new MergeRow("UPDATE", "B", "b", 2),
                new MergeRow("INSERT", "C", "c", 3),
                new MergeRow("DELETE", "D", "d", 0)));

        ShipmentResult result = service.apply(new ShipmentRequest(List.of(new ShipmentLine("A", "a", 1)), true));

        assertThat(result.countByAction()).containsEntry("INSERT", 2L).containsEntry("UPDATE", 1L)
                .containsEntry("DELETE", 1L);
        assertThat(result.rows()).hasSize(4);
    }

    @Test
    void rejectsEmptyOrNullRequests() {
        assertThatThrownBy(() -> service.apply(null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.apply(new ShipmentRequest(null, false)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.apply(new ShipmentRequest(List.of(), false)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsInvalidLines() {
        assertInvalid(new ShipmentLine(" ", "n", 1), "sku");
        assertInvalid(new ShipmentLine(null, "n", 1), "sku");
        assertInvalid(new ShipmentLine("S", " ", 1), "name");
        assertInvalid(new ShipmentLine("S", "n", 0), "quantity");
        assertInvalid(new ShipmentLine("S", "n", -3), "quantity");
        assertInvalid(new ShipmentLine("x".repeat(ShipmentService.MAX_SKU_LENGTH + 1), "n", 1), "longer");
        verifyNoInteractions(repository);
    }

    @Test
    void rejectsTooManyLines() {
        List<ShipmentLine> lines = new java.util.ArrayList<>();
        for (int i = 0; i <= ShipmentService.MAX_LINES; i++) {
            lines.add(new ShipmentLine("S" + i, "n", 1));
        }
        assertThatThrownBy(() -> service.apply(new ShipmentRequest(lines, false)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at most");
    }

    @Test
    void rejectsQuantityOverflowWhenCombining() {
        ShipmentRequest request = new ShipmentRequest(List.of(
                new ShipmentLine("S", "n", Integer.MAX_VALUE),
                new ShipmentLine("S", "n", 1)), false);
        assertThatThrownBy(() -> service.apply(request))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("overflow");
    }

    private void assertInvalid(ShipmentLine line, String messagePart) {
        assertThatThrownBy(() -> service.apply(new ShipmentRequest(List.of(line), false)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(messagePart);
    }
}
