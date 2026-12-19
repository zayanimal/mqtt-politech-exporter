package ru.politech.pump.mqtt.impl;

import lombok.experimental.UtilityClass;
import lombok.val;

import javax.net.ssl.TrustManagerFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyStore;
import java.security.cert.CertificateFactory;

/** Строит TrustManagerFactory из PEM-файла (сертификат брокера или его приватного CA). */
@UtilityClass
public final class TlsTrustFactory {

    /**
     * Создаёт TrustManagerFactory из PEM-файла.
     * @param pemPath путь к PEM-файлу (допустимо несколько сертификатов)
     * @return TrustManagerFactory для SSL-валидации сертификатов
     */
    public static TrustManagerFactory fromPem(String pemPath) throws Exception {
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()); // создаём пустой KeyStore
        keyStore.load(null, null); // загружаем его пустым (без пароля)

        try (val pemInputStream = Files.newInputStream(Path.of(pemPath))) { // читаем PEM-файл
            int certIndex = 0;
            for (val certificate : CertificateFactory.getInstance("X.509").generateCertificates(pemInputStream)) {
                // записываем каждый сертификат из PEM в KeyStore
                keyStore.setCertificateEntry("trusted-" + certIndex++, certificate);
            }
        }

        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()); // создаём TMF
        factory.init(keyStore); // инициализируем его KeyStore-ом

        return factory;
    }
}
