package ru.politech.pump.session.impl;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import lombok.extern.slf4j.Slf4j;
import lombok.val;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

/** Учёт активности и статистики сессии: времена status/freq по устройствам, счётчик сообщений. */
@Slf4j
@Singleton
public class SessionTracker {

    private final LongSupplier clock;

    /** Момент последней активности (получение status или отправка freq). */
    private volatile long lastActivityMs;

    /** Момент подключения (в мс). 0 — не подключены. */
    private volatile long connectedAtMs = 0;

    /** Момент получения последнего status (в мс). */
    private volatile long lastRealStatusMs = 0;

    /** Счётчик полученных сообщений status в текущей сессии. */
    private final AtomicInteger sessionMsgs = new AtomicInteger();

    /** Последнее время отправки команды freq для каждого устройства. */
    private final Map<String, Long> lastFreqMs = new ConcurrentHashMap<>();

    /** Последнее время получения status для каждого устройства. */
    private final Map<String, Long> lastStatusMs = new ConcurrentHashMap<>();

    /** Явный конструктор: начальная активность = момент создания, а Lombok не умеет инициализировать поле из другого. */
    @Inject
    public SessionTracker(LongSupplier clock) {
        this.clock = clock;
        this.lastActivityMs = clock.getAsLong();
    }

    /** Начало сессии: сброс счётчика, фиксация времени подключения и активности. */
    public void sessionStarted() {
        sessionMsgs.set(0);
        connectedAtMs = clock.getAsLong();
        lastActivityMs = clock.getAsLong();
    }

    /**
     * Конец сессии: пишет сводку в лог, если сессия была активной.
     * @return true — соединение было установлено (разрыв не на этапе CONNECT)
     */
    public boolean sessionEnded() {
        val sessionStartMs = connectedAtMs;
        if (sessionStartMs <= 0) {
            return false;
        }
        connectedAtMs = 0; // сессия завершена
        val messageCount = sessionMsgs.get();
        log.info("Сессия закончилась: длилась {} с, получено status: {}, поток status шёл {} с",
                (clock.getAsLong() - sessionStartMs) / 1000, messageCount,
                messageCount > 0 ? (lastRealStatusMs - sessionStartMs) / 1000 : 0);
        return true;
    }

    /**
     * Фиксирует получение status от устройства.
     * @return порядковый номер status в текущей сессии
     */
    public int statusReceived(String device) {
        lastActivityMs = clock.getAsLong();
        lastStatusMs.put(device, lastActivityMs);
        lastRealStatusMs = lastActivityMs;
        return sessionMsgs.incrementAndGet();
    }

    /** Фиксирует отправку freq устройству. */
    public void freqSent(String device) {
        lastFreqMs.put(device, clock.getAsLong());
    }

    /** Обновляет время активности (чтобы watchdog не повторял действие каждый проход). */
    public void touch() {
        lastActivityMs = clock.getAsLong();
    }

    /** Время последней активности, мс. */
    public long lastActivityMs() {
        return lastActivityMs;
    }

    /** Последнее время, когда от устройства был status или ему отправлялся freq (0 — никогда). */
    public long lastSeenMs(String device) {
        return Math.max(lastStatusMs.getOrDefault(device, 0L), lastFreqMs.getOrDefault(device, 0L));
    }
}
