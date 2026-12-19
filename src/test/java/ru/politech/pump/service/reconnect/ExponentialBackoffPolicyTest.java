package ru.politech.pump.service.reconnect;

import lombok.val;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.politech.pump.reconnect.impl.ExponentialBackoffPolicy;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExponentialBackoffPolicyTest {

    @Test
    @DisplayName("задержка растёт 1,2,4,8,16,30,30,30 с, после сброса — снова 1 с")
    void backoffSequenceAndReset() {
        val policy = new ExponentialBackoffPolicy();

        for (long expected : new long[] {1, 2, 4, 8, 16, 30, 30, 30}) {
            assertEquals(expected, policy.nextDelaySec());
        }
        assertEquals(8, policy.attempts());

        policy.reset();

        assertEquals(0, policy.attempts());
        assertEquals(1, policy.nextDelaySec());
    }
}
