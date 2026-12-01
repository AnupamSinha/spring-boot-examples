package com.anupam.pg17.bulk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BulkImportServiceTest {

    private final List<String> loaded = new ArrayList<>();
    private final BulkImportService service = new BulkImportService(csv -> {
        loaded.add(csv);
        return new ImportResult(2, List.of());
    });

    @Test
    void validCsvIsLoadedWithTrailingNewline() {
        ImportResult result = service.importOrders("order_id,customer_id,total,status\r\n1,10,1.00,NEW\r\n\r\n");

        assertThat(result.rowsLoaded()).isEqualTo(2);
        assertThat(loaded).containsExactly("order_id,customer_id,total,status\r\n1,10,1.00,NEW\n");
    }

    @Test
    void headerIsCheckedCaseInsensitivelyAndIgnoringSpaces() {
        service.importOrders("ORDER_ID, Customer_Id ,total,status\n1,10,1.00,NEW");

        assertThat(loaded).hasSize(1);
    }

    @Test
    void rejectsWrongHeader() {
        assertThatThrownBy(() -> service.importOrders("id,customer,total,status\n1,2,3,x"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("header must be");
        assertThat(loaded).isEmpty();
    }

    @Test
    void rejectsHeaderOnlyAndBlankInput() {
        assertThatThrownBy(() -> service.importOrders("order_id,customer_id,total,status\n"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("no data");
        assertThatThrownBy(() -> service.importOrders("  \n "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.importOrders(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(loaded).isEmpty();
    }

    @Test
    void rejectsOversizedInput() {
        String huge = "order_id,customer_id,total,status\n" + "1,1,1,x\n".repeat(BulkImportService.MAX_CHARS / 8 + 1);
        assertThatThrownBy(() -> service.importOrders(huge))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("larger");
    }

    @Test
    void loaderFailuresPropagate() {
        BulkImportService failing = new BulkImportService(csv -> {
            throw new BulkLoadException("duplicate key", new RuntimeException());
        });
        assertThatThrownBy(() -> failing.importOrders("order_id,customer_id,total,status\n1,1,1,x"))
                .isInstanceOf(BulkLoadException.class);
    }
}
