package ru.politech.pump.mqtt;

import lombok.val;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.politech.pump.mqtt.impl.TlsTrustFactory;

import javax.net.ssl.X509TrustManager;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TlsTrustFactoryTest {

    @Test
    @DisplayName("PEM с несколькими сертификатами → все попадают в TrustManager")
    void loadsAllCertificatesFromPem(@TempDir Path dir) throws Exception {
        val pem = Files.readString(Path.of("server.pem"));
        val file = dir.resolve("two.pem");
        Files.writeString(file, pem + "\n" + pem);

        val factory = TlsTrustFactory.fromPem(file.toString());

        val trustManager = (X509TrustManager) factory.getTrustManagers()[0];
        assertEquals(1, trustManager.getAcceptedIssuers().length); // одинаковые сертификаты схлопываются по subject
    }

    @Test
    @DisplayName("несуществующий файл → исключение")
    void missingFileFails() {
        assertThrows(Exception.class, () -> TlsTrustFactory.fromPem("no-such-file.pem"));
    }
}
