package ru.politech.pump.service.message;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3Publish;
import lombok.val;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.politech.pump.dto.PumpStatus;
import ru.politech.pump.message.StatusMessageHandler;
import ru.politech.pump.metrics.PumpMetrics;
import ru.politech.pump.session.impl.SessionTracker;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class StatusMessageHandlerTest {

    private static final String USER = "user1";

    @Mock
    PumpMetrics metrics;

    SessionTracker tracker = new SessionTracker(() -> 1_000L);

    StatusMessageHandler handler;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        handler = new StatusMessageHandler(metrics, new ObjectMapper(), tracker);
    }

    private static Mqtt3Publish publish(String topic, String payload) {
        return Mqtt3Publish.builder().topic(topic).payload(payload.getBytes(StandardCharsets.UTF_8)).build();
    }

    @Test
    @DisplayName("валидный status → метрики обновляются для устройства из топика, неизвестные поля игнорируются")
    void validStatusUpdatesMetrics() {
        val json = "{\"currentPressureMpa\":0.35,\"currentAmperage\":1.2,\"uptime\":100,\"someNewField\":1}";

        handler.onPublish(publish("/dev/" + USER + "/d1/status/", json));

        val captor = ArgumentCaptor.forClass(PumpStatus.class);
        verify(metrics).update(eq("d1"), captor.capture());
        assertEquals(0.35, captor.getValue().currentPressureMpa());
        assertEquals(1.2, captor.getValue().currentAmperage());
        assertEquals(100L, captor.getValue().uptime());
        verify(metrics, never()).parseError();
        assertEquals(1_000L, tracker.lastSeenMs("d1")); // активность отмечена
    }

    @Test
    @DisplayName("битый JSON → parseError, метрики устройства не трогаем")
    void invalidJsonCountsParseError() {
        handler.onPublish(publish("/dev/" + USER + "/d1/status/", "это не json"));

        verify(metrics).parseError();
        verify(metrics, never()).update(any(), any());
        assertEquals(0L, tracker.lastSeenMs("d1"));
    }

    @Test
    @DisplayName("сообщение не в топик status → игнорируется")
    void otherTopicIsIgnored() {
        handler.onPublish(publish("/dev/" + USER + "/d1/other/", "{}"));

        verifyNoInteractions(metrics);
    }

    @Test
    @DisplayName("слишком короткий топик → игнорируется, без исключения")
    void tooShortTopicIsIgnored() {
        handler.onPublish(publish("/dev/" + USER, "{}"));

        verifyNoInteractions(metrics);
    }
}
