package ru.politech.pump.mqtt;

import com.hivemq.client.mqtt.mqtt3.exceptions.Mqtt3ConnAckException;
import com.hivemq.client.mqtt.mqtt3.exceptions.Mqtt3DisconnectException;
import com.hivemq.client.mqtt.mqtt3.message.connect.connack.Mqtt3ConnAckReturnCode;
import lombok.val;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import ru.politech.pump.mqtt.impl.AuthFailureDetector;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthFailureDetectorTest {

    private static Mqtt3ConnAckException connAck(Mqtt3ConnAckReturnCode code) {
        val ex = mock(Mqtt3ConnAckException.class, RETURNS_DEEP_STUBS);
        when(ex.getMqttMessage().getReturnCode()).thenReturn(code);
        return ex;
    }

    private static Mqtt3DisconnectException decodingError() {
        val ex = mock(Mqtt3DisconnectException.class);
        when(ex.getMessage()).thenReturn("Exception while decoding CONNACK: wrong return code");
        return ex;
    }

    @Test
    @DisplayName("BAD_USER_NAME_OR_PASSWORD и NOT_AUTHORIZED → отказ авторизации")
    void authCodesAreRejections() {
        assertTrue(AuthFailureDetector.isAuthRejected(connAck(Mqtt3ConnAckReturnCode.BAD_USER_NAME_OR_PASSWORD), false));
        assertTrue(AuthFailureDetector.isAuthRejected(connAck(Mqtt3ConnAckReturnCode.NOT_AUTHORIZED), false));
    }

    @Test
    @DisplayName("иной код CONNACK → не отказ")
    void otherConnAckCodeIsNotRejection() {
        assertFalse(AuthFailureDetector.isAuthRejected(connAck(Mqtt3ConnAckReturnCode.SERVER_UNAVAILABLE), false));
    }

    @Test
    @DisplayName("«decoding CONNACK» до установки соединения → отказ")
    void decodingErrorBeforeConnectIsRejection() {
        assertTrue(AuthFailureDetector.isAuthRejected(decodingError(), false));
    }

    @Test
    @DisplayName("«decoding CONNACK» после установки соединения → не отказ")
    void decodingErrorAfterConnectIsNotRejection() {
        assertFalse(AuthFailureDetector.isAuthRejected(decodingError(), true));
    }

    @Test
    @DisplayName("прочие причины → не отказ")
    void otherCausesAreNotRejection() {
        assertFalse(AuthFailureDetector.isAuthRejected(new RuntimeException("разрыв"), false));
        assertFalse(AuthFailureDetector.isAuthRejected(mock(Mqtt3DisconnectException.class), false)); // message == null
    }
}
