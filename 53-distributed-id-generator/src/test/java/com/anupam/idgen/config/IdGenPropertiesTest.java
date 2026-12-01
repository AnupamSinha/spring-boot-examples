package com.anupam.idgen.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies that {@code idgen.*} properties are validated when the context starts.
 *
 * @author Anupam
 */
class IdGenPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(IdGenConfig.class);

    /** Verifies a valid machine ID starts the context, with the default regression tolerance. */
    @Test
    void shouldStartWithValidMachineId() {
        runner.withPropertyValues("idgen.machine-id=42").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            IdGenProperties props = ctx.getBean(IdGenProperties.class);
            assertThat(props.machineId()).isEqualTo(42L);
            assertThat(props.maxBackwardMs()).isEqualTo(5L);
        });
    }

    /** Verifies the boundary values 0 and 1023 are accepted. */
    @Test
    void shouldAcceptBoundaryValues() {
        runner.withPropertyValues("idgen.machine-id=0").run(ctx -> assertThat(ctx).hasNotFailed());
        runner.withPropertyValues("idgen.machine-id=1023").run(ctx -> assertThat(ctx).hasNotFailed());
    }

    /** Verifies out-of-range, negative, non-numeric and missing machine IDs fail startup. */
    @Test
    void shouldFailStartupForInvalidMachineId() {
        runner.withPropertyValues("idgen.machine-id=1024").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("idgen.machine-id=-1").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("idgen.machine-id=abc").run(ctx -> assertThat(ctx).hasFailed());
        runner.run(ctx -> assertThat(ctx).hasFailed());
    }

    /** Verifies a negative regression tolerance fails startup. */
    @Test
    void shouldFailStartupForNegativeBackwardTolerance() {
        runner.withPropertyValues("idgen.machine-id=1", "idgen.max-backward-ms=-1")
                .run(ctx -> assertThat(ctx).hasFailed());
    }
}
