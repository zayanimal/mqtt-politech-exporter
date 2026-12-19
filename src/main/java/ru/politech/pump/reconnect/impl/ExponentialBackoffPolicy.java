package ru.politech.pump.reconnect.impl;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import lombok.NoArgsConstructor;
import ru.politech.pump.reconnect.ReconnectPolicy;


/** Экспоненциальная задержка: 1, 2, 4, 8, 16, 30, 30… секунд. */
@Singleton
@NoArgsConstructor(onConstructor_ = @Inject)
public class ExponentialBackoffPolicy implements ReconnectPolicy {

    private static final int MAX_SHIFT = 5;

    private static final long MAX_DELAY_SEC = 30;

    private volatile int attempts = 0;

    @Override
    public long nextDelaySec() {
        return Math.min(MAX_DELAY_SEC, 1L << Math.min(attempts++, MAX_SHIFT));
    }

    @Override
    public int attempts() {
        return attempts;
    }

    @Override
    public void reset() {
        attempts = 0;
    }
}
