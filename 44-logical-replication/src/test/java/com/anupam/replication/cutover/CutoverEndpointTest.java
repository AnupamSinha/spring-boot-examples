package com.anupam.replication.cutover;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.replication.replication.LagInterpreter;
import com.anupam.replication.replication.LagThresholds;
import com.anupam.replication.replication.Lsn;
import com.anupam.replication.routing.Database;
import com.anupam.replication.testing.FakeDigestReader;
import com.anupam.replication.testing.FakeProbe;
import com.anupam.replication.verify.TableSpec;
import com.anupam.replication.verify.VerificationService;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.endpoint.web.WebEndpointResponse;

class CutoverEndpointTest {

    private final WriteGate gate = new WriteGate(Database.SOURCE);
    private final FakeProbe probe = new FakeProbe(Lsn.parse("0/5000"));
    private final CutoverEndpoint endpoint = new CutoverEndpoint(new CutoverCoordinator(gate,
            new CutoverStateMachine(Database.SOURCE), probe, (from, to) -> List.of(),
            new VerificationService(new FakeDigestReader().with("public.t", 1, "1"),
                    new FakeDigestReader().with("public.t", 1, "1"), List.of(TableSpec.parse("t"))),
            new LagInterpreter(new LagThresholds(1, 1, 1)),
            new CutoverSettings(Duration.ofMillis(50), Duration.ofSeconds(1), Duration.ofMillis(1), true,
                    "fwd", "rev"),
            Clock.systemUTC(), duration -> Thread.sleep(1)));

    @Test
    void getReportsTheSteadyState() {
        CutoverStatus status = endpoint.status();

        assertThat(status.active()).isEqualTo(Database.SOURCE);
        assertThat(status.phase()).isEqualTo(CutoverPhase.STEADY);
        assertThat(status.writeGateOpen()).isTrue();
    }

    @Test
    void postSwitchesAndAnswers200() {
        probe.queue("fwd", Optional.of(FakeProbe.active("fwd", "0/5000", "0/5000")));

        WebEndpointResponse<CutoverResult> response = endpoint.switchTo("target");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getBody().outcome()).isEqualTo("SWITCHED");
        assertThat(gate.active()).isEqualTo(Database.TARGET);
    }

    @Test
    void postAnswers409AndChangesNothingWhenTheSlotIsMissing() {
        probe.queue("fwd", Optional.empty());

        WebEndpointResponse<CutoverResult> response = endpoint.switchTo("TARGET");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getBody().outcome()).isEqualTo("REFUSED");
        assertThat(gate.active()).isEqualTo(Database.SOURCE);
        assertThat(gate.isOpen()).isTrue();
    }

    @Test
    void postAnswers409WhenTheTargetIsAlreadyActive() {
        WebEndpointResponse<CutoverResult> response = endpoint.switchTo("SOURCE");

        assertThat(response.getStatus()).isEqualTo(409);
    }

    @Test
    void postAnswers400ForAnUnknownDatabase() {
        WebEndpointResponse<CutoverResult> response = endpoint.switchTo("elsewhere");

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getBody().outcome()).isEqualTo("INVALID");
    }
}
