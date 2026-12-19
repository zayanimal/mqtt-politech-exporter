package ru.politech.pump.mqtt.impl;

import com.hivemq.client.mqtt.mqtt3.exceptions.Mqtt3ConnAckException;
import com.hivemq.client.mqtt.mqtt3.exceptions.Mqtt3DisconnectException;
import com.hivemq.client.mqtt.mqtt3.message.connect.connack.Mqtt3ConnAckReturnCode;
import lombok.experimental.UtilityClass;
import lombok.val;

/** Классифицирует причину разрыва: был ли это отказ авторизации на CONNECT. */
@UtilityClass
public final class AuthFailureDetector {

    /**
     * Отказ авторизации на CONNECT:
     *  - CONNACK BAD_USER_NAME_OR_PASSWORD или NOT_AUTHORIZED;
     *  - CONNACK с нестандартным кодом, который HiveMQ не может декодировать («Exception while decoding CONNACK:
     *    wrong return code») — так брокер отвечает на просроченный токен; клиент в этом случае бросает
     *    Mqtt3DisconnectException, а не Mqtt3ConnAckException. Считается отказом только до установки соединения.
     *
     * @param cause причина разрыва
     * @param wasConnected true — соединение было установлено до разрыва
     */
    public static boolean isAuthRejected(Throwable cause, boolean wasConnected) {
        if (cause instanceof Mqtt3ConnAckException ex) {
            val code = ex.getMqttMessage().getReturnCode();
            return code == Mqtt3ConnAckReturnCode.BAD_USER_NAME_OR_PASSWORD || code == Mqtt3ConnAckReturnCode.NOT_AUTHORIZED;
        }

        return !wasConnected && cause instanceof Mqtt3DisconnectException
                && cause.getMessage() != null && cause.getMessage().contains("decoding CONNACK");
    }
}
