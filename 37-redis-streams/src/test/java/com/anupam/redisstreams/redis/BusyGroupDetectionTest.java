package com.anupam.redisstreams.redis;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisSystemException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The BUSYGROUP check is a pure function over the exception chain, so it runs without Redis.
 * The message text used here is the one Redis documents; it was not produced by a live server.
 *
 * @author Anupam
 */
class BusyGroupDetectionTest {

    @Test
    void detectsBusyGroupInCauseChain() {
        RuntimeException cause = new RuntimeException("BUSYGROUP Consumer Group name already exists");
        assertThat(RedisStreamOps.isBusyGroup(new RedisSystemException("Error in execution", cause))).isTrue();
    }

    @Test
    void otherErrorsAreNotBusyGroup() {
        assertThat(RedisStreamOps.isBusyGroup(new RedisSystemException("Error", new RuntimeException("NOAUTH")))).isFalse();
        assertThat(RedisStreamOps.isBusyGroup(new RuntimeException())).isFalse();
    }
}
