package ru.politech.pump.service.session;

import com.hivemq.client.mqtt.MqttClientState;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.politech.pump.config.Config;
import ru.politech.pump.message.FreqCommandSender;
import ru.politech.pump.session.SessionHealth;
import ru.politech.pump.session.impl.SessionTracker;
import ru.politech.pump.session.impl.Watchdog;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** check() вызывается каждые 5 с; время двигаем вручную. statusTimeout = 45 с, freq = 10 с → freq повторяем после 30 с. */
@ExtendWith(MockitoExtension.class)
class WatchdogTest {

    private static final int STATUS_TIMEOUT_SEC = 45;
    private static final int FREQ_SEC = 10;

    @Mock
    SessionHealth session;

    @Mock
    FreqCommandSender freqSender;

    AtomicLong now = new AtomicLong(1_000_000);

    SessionTracker tracker = new SessionTracker(now::get);

    Watchdog watchdog;

    @BeforeEach
    void setUp() {
        val config = new Config("localhost", 8883, "user1", "pw", null, 9400, STATUS_TIMEOUT_SEC, "d1", FREQ_SEC,
            "url", null, null);
        watchdog = new Watchdog(now::get, config, session, tracker, freqSender);
    }

    private void advanceSec(long sec) {
        now.addAndGet(sec * 1000);
    }

    @Test
    @DisplayName("расписание: каждые 5 с")
    void schedulesEveryFiveSeconds() {
        val scheduler = org.mockito.Mockito.mock(ScheduledExecutorService.class);

        watchdog.schedule(scheduler);

        verify(scheduler).scheduleWithFixedDelay(any(Runnable.class), eq(5L), eq(5L), eq(TimeUnit.SECONDS));
    }

    @Test
    @DisplayName("DISCONNECTED без запланированного реконнекта → запрашиваем реконнект")
    void disconnectedWithoutReconnectRequestsOne() {
        when(session.state()).thenReturn(MqttClientState.DISCONNECTED);
        when(session.hasReconnectScheduled()).thenReturn(false);

        watchdog.check();

        verify(session).requestReconnect();
    }

    @Test
    @DisplayName("DISCONNECTED, реконнект уже запланирован → второй не нужен")
    void disconnectedWithReconnectScheduled() {
        when(session.state()).thenReturn(MqttClientState.DISCONNECTED);
        when(session.hasReconnectScheduled()).thenReturn(true);

        watchdog.check();

        verify(session, never()).requestReconnect();
    }

    @Test
    @DisplayName("CONNECTED, но тишина дольше statusTimeout → принудительный disconnect, не повторяется сразу")
    void connectedButSilentIsDisconnectedOnce() {
        when(session.state()).thenReturn(MqttClientState.CONNECTED);
        advanceSec(STATUS_TIMEOUT_SEC + 1);
        watchdog.check();

        advanceSec(5);
        watchdog.check();

        verify(session, times(1)).forceDisconnect();
    }

    @Test
    @DisplayName("CONNECTED и тишина в пределах таймаута → не отключаем")
    void connectedWithinTimeoutIsNotDisconnected() {
        when(session.state()).thenReturn(MqttClientState.CONNECTED);
        advanceSec(FREQ_SEC);

        watchdog.check();

        verify(session, never()).forceDisconnect();
    }

    @Test
    @DisplayName("устройство молчит → шлём freq, и не чаще раза в 3×freq")
    void freqIsRepeatedNoOftenerThanThreeFreq() {
        when(session.state()).thenReturn(MqttClientState.CONNECTED);
        org.mockito.Mockito.doAnswer(i -> { tracker.freqSent("d1"); return null; }).when(freqSender).send("d1");

        advanceSec(10);
        watchdog.check(); // от устройства ничего не было → шлём
        verify(freqSender, times(1)).send("d1");

        advanceSec(15); // с момента отправки 15 с < 30 с
        watchdog.check();
        verify(freqSender, times(1)).send("d1");

        advanceSec(16); // 31 с > 30 с (общая тишина 41 с < 45 с)
        watchdog.check();
        verify(freqSender, times(2)).send("d1");
    }

    @Test
    @DisplayName("устройство присылает status → freq не шлём")
    void freqNotSentWhileDeviceReports() {
        when(session.state()).thenReturn(MqttClientState.CONNECTED);
        tracker.statusReceived("d1");
        advanceSec(FREQ_SEC);

        watchdog.check();

        verify(freqSender, never()).send(any());
    }
}
