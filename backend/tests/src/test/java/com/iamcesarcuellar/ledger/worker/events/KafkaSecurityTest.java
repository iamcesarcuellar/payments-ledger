package com.iamcesarcuellar.ledger.worker.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.common.events.KafkaSecurity;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.SslConfigs;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/**
 * How the Kafka clients reach the brokers (ADR 238): in the clear unless their configuration says otherwise, with nothing
 * added to their settings; over TLS with a user and a password when it does, which every client of the worker takes, and
 * with the brokers' own authority when it is named (ADR 265); and never halfway, with a protocol nobody listens to or a
 * user without its password.
 */
@Tag("unit")
class KafkaSecurityTest {

    private static final List<String> SETTINGS = List.of(
            CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, SaslConfigs.SASL_MECHANISM, SaslConfigs.SASL_JAAS_CONFIG);

    @Test
    void inTheClearUnlessTheConfigurationSaysOtherwiseWithNothingAdded() {
        ConsumerSettings settings = settings(Map.of());
        assertThat(settings.security()).isEqualTo(KafkaSecurity.NONE);
        for (Map<String, Object> client :
                List.of(settings.consumer("group", "client"), settings.producer(), settings.admin())) {
            assertThat(client).doesNotContainKeys(SETTINGS.toArray(String[]::new));
        }
        // As the configuration leaves them when nothing gives them a value.
        assertThat(settings(Map.of("security.protocol", "PLAINTEXT", "security.user", "", "security.password", ""))
                        .security()
                        .clientSettings())
                .isEmpty();
    }

    @Test
    void overTlsWithAUserEveryClientStartsWithThem() {
        ConsumerSettings settings = settings(Map.of(
                "bootstrap-servers",
                "127.0.0.1:9",
                "security.protocol",
                "SASL_SSL",
                "security.user",
                "worker",
                "security.password",
                "with \"quotes\" and a \\ of the tests"));
        assertThat(settings.security().clientSettings())
                .containsEntry("security.protocol", "SASL_SSL")
                .containsEntry("sasl.mechanism", "SCRAM-SHA-512")
                .containsEntry(
                        "sasl.jaas.config",
                        "org.apache.kafka.common.security.scram.ScramLoginModule required username=\"worker\""
                                + " password=\"with \\\"quotes\\\" and a \\\\ of the tests\";");
        assertThat(settings.toString()).contains("worker").doesNotContain("quotes");
        // The authorities the Java runtime trusts, unless one is named.
        assertThat(settings.security().clientSettings())
                .doesNotContainKeys(
                        SslConfigs.SSL_TRUSTSTORE_TYPE_CONFIG, SslConfigs.SSL_TRUSTSTORE_CERTIFICATES_CONFIG);
        assertThatCode(() -> startEveryClient(settings)).doesNotThrowAnyException();
    }

    @Test
    void theBrokersOwnAuthorityIsTheOnlyOneTheyTrust() throws GeneralSecurityException {
        Map<String, String> tls = Map.of(
                "bootstrap-servers",
                "127.0.0.1:9",
                "security.protocol",
                "SASL_SSL",
                "security.user",
                "worker",
                "security.password",
                "of-the-tests");
        String authority = anyCertificate();
        Map<String, String> named = new HashMap<>(tls);
        named.put("security.authority", "\n" + authority + "\n");
        ConsumerSettings settings = settings(named);
        assertThat(settings.security().clientSettings())
                .containsEntry("ssl.truststore.type", "PEM")
                .containsEntry("ssl.truststore.certificates", authority);
        assertThatCode(() -> startEveryClient(settings)).doesNotThrowAnyException();

        // One that is no certificate stops the client as it starts, instead of trusting anybody else.
        Map<String, String> broken = new HashMap<>(tls);
        broken.put("security.authority", "not a certificate");
        assertThatThrownBy(() -> startEveryClient(settings(broken))).isInstanceOf(KafkaException.class);
    }

    @Test
    void neverHalfway() {
        assertThatThrownBy(() -> new KafkaSecurity("SSL", null, null, null)).hasMessageContaining("not with SSL");
        assertThatThrownBy(() -> new KafkaSecurity("SASL_SSL", "worker", " ", null))
                .hasMessageContaining("a password");
        assertThatThrownBy(() -> new KafkaSecurity("SASL_SSL", null, "of-the-tests", null))
                .hasMessageContaining("a user");
    }

    /** Kafka's own clients read the settings and log their module in as they start, before they reach a broker. */
    private static void startEveryClient(ConsumerSettings settings) {
        new KafkaConsumer<byte[], byte[]>(settings.consumer("group", "client"))
                .close(org.apache.kafka.clients.consumer.CloseOptions.timeout(Duration.ZERO));
        new KafkaProducer<byte[], byte[]>(settings.producer()).close(Duration.ZERO);
        Admin.create(settings.admin()).close(Duration.ZERO);
    }

    /** One of the certificates the Java runtime trusts, in PEM, in the place of the brokers' authority's. */
    private static String anyCertificate() throws GeneralSecurityException {
        TrustManagerFactory trusted = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        trusted.init((KeyStore) null);
        X509Certificate certificate = ((X509TrustManager) trusted.getTrustManagers()[0]).getAcceptedIssuers()[0];
        return "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder(64, new byte[] {'\n'}).encodeToString(certificate.getEncoded())
                + "\n-----END CERTIFICATE-----";
    }

    private static ConsumerSettings settings(Map<String, String> properties) {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource();
        source.put("ledger.events.consumers.lag-interval", "PT10S");
        properties.forEach((name, value) -> source.put("ledger.events.consumers." + name, value));
        return new Binder(source)
                .bind("ledger.events.consumers", ConsumerSettings.class)
                .get();
    }
}
