package ru.politech.pump.service.session;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.politech.pump.session.impl.SessionTracker;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionTrackerTest {

    private final AtomicLong now = new AtomicLong(1_000_000);

    private final SessionTracker tracker = new SessionTracker(now::get);

    @Test
    @DisplayName("начальная активность = время создания")
    void initialActivityIsCreationTime() {
        assertEquals(1_000_000, tracker.lastActivityMs());
    }

    @Test
    @DisplayName("конец сессии без начала (разрыв на CONNECT) → false")
    void endWithoutStartIsNotConnected() {
        assertFalse(tracker.sessionEnded());
    }

    @Test
    @DisplayName("сессия: старт, status, конец → true один раз")
    void sessionLifecycle() {
        tracker.sessionStarted();
        now.addAndGet(5_000);

        assertEquals(1, tracker.statusReceived("d1"));
        assertEquals(2, tracker.statusReceived("d1"));
        assertEquals(1_005_000, tracker.lastActivityMs());

        assertTrue(tracker.sessionEnded());
        assertFalse(tracker.sessionEnded());
    }

    @Test
    @DisplayName("новая сессия сбрасывает счётчик status")
    void newSessionResetsCounter() {
        tracker.sessionStarted();
        tracker.statusReceived("d1");
        tracker.sessionStarted();

        assertEquals(1, tracker.statusReceived("d1"));
    }

    @Test
    @DisplayName("lastSeen = максимум из status и freq по устройству")
    void lastSeenIsMaxOfStatusAndFreq() {
        assertEquals(0, tracker.lastSeenMs("d1"));

        tracker.freqSent("d1");
        now.addAndGet(1_000);
        tracker.statusReceived("d1");
        now.addAndGet(1_000);
        tracker.freqSent("d2");

        assertEquals(1_001_000, tracker.lastSeenMs("d1"));
        assertEquals(1_002_000, tracker.lastSeenMs("d2"));
    }

    @Test
    @DisplayName("touch обновляет активность")
    void touchUpdatesActivity() {
        now.addAndGet(7_000);
        tracker.touch();

        assertEquals(1_007_000, tracker.lastActivityMs());
    }
}
