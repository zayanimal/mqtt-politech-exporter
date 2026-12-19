package ru.politech.pump.service.message;

import com.hivemq.client.mqtt.datatypes.MqttQos;
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient;
import com.hivemq.client.mqtt.mqtt3.message.publish.Mqtt3PublishBuilder;
import lombok.val;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.politech.pump.config.Config;
import ru.politech.pump.message.FreqCommandSender;
import ru.politech.pump.session.impl.SessionTracker;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FreqCommandSenderTest {

    @Test
    @DisplayName("команда: топик /dev/<user>/<device>/in/freq/0, QoS 1, JSON с freq; время отправки отмечено")
    void sendsFreqCommand() {
        val config = new Config("localhost", 8883, "user1", "pw", null, 9400, 45, "d1", 10, "url", null, null);
        val tracker = new SessionTracker(() -> 5_000L);
        val complete = mock(Mqtt3PublishBuilder.Send.Complete.class, RETURNS_SELF);
        when(complete.send()).thenReturn(CompletableFuture.completedFuture(null));
        val send = mock(Mqtt3PublishBuilder.Send.class);
        when(send.topic(anyString())).thenReturn(complete);
        val client = mock(Mqtt3AsyncClient.class);
        when(client.publishWith()).thenReturn(send);
        val sender = new FreqCommandSender(config, tracker, () -> client);

        sender.send("d1");

        verify(send).topic("/dev/user1/d1/in/freq/0");
        verify(complete).qos(MqttQos.AT_LEAST_ONCE);
        val payload = "{\"cmd_type\":8,\"num\":18,\"freq\":10,\"req_num\":0}".getBytes(StandardCharsets.UTF_8);
        verify(complete).payload(payload);
        assertEquals(5_000L, tracker.lastSeenMs("d1"));
    }
}
