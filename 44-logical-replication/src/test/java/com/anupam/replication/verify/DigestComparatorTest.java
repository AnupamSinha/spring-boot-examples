package com.anupam.replication.verify;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anupam.replication.testing.FakeDigestReader;
import com.anupam.replication.verify.TableComparison.Result;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class DigestComparatorTest {

    private static final TableSpec ORDERS = TableSpec.parse("orders");

    private static Optional<TableDigest> digest(long rows, String checksum) {
        return Optional.of(new TableDigest(rows, checksum));
    }

    @Test
    void equalRowCountAndChecksumMatch() {
        TableComparison comparison = DigestComparator.compare(ORDERS, digest(5, "42"), digest(5, "42"));

        assertThat(comparison.result()).isEqualTo(Result.MATCH);
        assertThat(comparison.matches()).isTrue();
    }

    @Test
    void sameRowCountButDifferentChecksumIsADivergence() {
        TableComparison comparison = DigestComparator.compare(ORDERS, digest(5, "42"), digest(5, "43"));

        assertThat(comparison.result()).isEqualTo(Result.CHECKSUM_MISMATCH);
    }

    @Test
    void rowCountDifferenceIsReportedBeforeTheChecksum() {
        TableComparison comparison = DigestComparator.compare(ORDERS, digest(5, "42"), digest(4, "99"));

        assertThat(comparison.result()).isEqualTo(Result.ROW_COUNT_MISMATCH);
    }

    @Test
    void missingTablesAreReportedPerSide() {
        assertThat(DigestComparator.compare(ORDERS, Optional.empty(), digest(1, "1")).result())
                .isEqualTo(Result.MISSING_ON_SOURCE);
        assertThat(DigestComparator.compare(ORDERS, digest(1, "1"), Optional.empty()).result())
                .isEqualTo(Result.MISSING_ON_TARGET);
        assertThat(DigestComparator.compare(ORDERS, Optional.empty(), Optional.empty()).result())
                .isEqualTo(Result.MISSING_ON_BOTH);
    }

    @Test
    void checksumsAreComparedAsTextSoLargeNumbersDoNotOverflow() {
        String huge = "-9223372036854775808123456789";

        assertThat(DigestComparator.compare(ORDERS, digest(1, huge), digest(1, huge)).matches()).isTrue();
        assertThat(DigestComparator.compare(ORDERS, digest(1, huge), digest(1, huge + "0")).matches()).isFalse();
    }

    @Test
    void serviceReportsOnlyTheTablesThatDiffer() {
        FakeDigestReader source = new FakeDigestReader().with("public.users", 3, "1").with("public.orders", 5, "2");
        FakeDigestReader target = new FakeDigestReader().with("public.users", 3, "1").with("public.orders", 5, "9");
        VerificationService service = new VerificationService(source, target,
                List.of(TableSpec.parse("users"), TableSpec.parse("orders")));

        VerificationReport report = service.verify();

        assertThat(report.consistent()).isFalse();
        assertThat(report.summary()).isEqualTo("public.orders: CHECKSUM_MISMATCH");
        assertThat(report.tables()).extracting(TableComparison::matches).containsExactly(true, false);
    }

    @Test
    void serviceIsConsistentWhenEverythingMatches() {
        FakeDigestReader both = new FakeDigestReader().with("public.users", 3, "1");

        VerificationReport report = new VerificationService(both, both, List.of(TableSpec.parse("users"))).verify();

        assertThat(report.consistent()).isTrue();
        assertThat(report.summary()).isEqualTo("ok");
    }

    @Test
    void verifyingNothingIsNotConsistent() {
        VerificationReport report = new VerificationService(new FakeDigestReader(), new FakeDigestReader(), List.of())
                .verify();

        assertThat(report.consistent()).isFalse();
        assertThat(report.summary()).isEqualTo("no tables configured");
    }

    @Test
    void tableSpecParsesAndRejectsUnsafeNames() {
        assertThat(TableSpec.parse("orders").qualified()).isEqualTo("public.orders");
        assertThat(TableSpec.parse(" sales.orders ").qualified()).isEqualTo("sales.orders");
        for (String bad : new String[] {"Orders", "orders; drop table users", "a\"b", "", "1abc", "a.b.c", "sales."}) {
            assertThatThrownBy(() -> TableSpec.parse(bad)).as(bad).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
