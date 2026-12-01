package com.iamcesarcuellar.ledger.api.events;

import com.iamcesarcuellar.ledger.common.events.EventCatalog.Topic;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.errors.TopicExistsException;

/**
 * Declares the topics of facts by code, as the broker creates none on its own (ADR 78): each with its partitions and
 * replicas, and kept for good, by time and by size, because projections are rebuilt from them. A topic that exists is
 * left as it is. The relay declares them before it publishes for the first time, and again after a failure.
 */
class TopicDeclarations {

    private final RelaySettings settings;

    TopicDeclarations(RelaySettings settings) {
        this.settings = settings;
    }

    void ensure(List<Topic> topics) {
        try (Admin admin = Admin.create(settings.adminConfig())) {
            List<NewTopic> wanted = topics.stream()
                    .map(topic -> new NewTopic(topic.name(), topic.partitions(), settings.replicationFactor())
                            .configs(Map.of(
                                    "cleanup.policy", "delete",
                                    "retention.ms", "-1",
                                    "retention.bytes", "-1",
                                    "min.insync.replicas", Integer.toString(settings.minInsyncReplicas()))))
                    .toList();
            admin.createTopics(wanted).values().forEach((name, created) -> {
                try {
                    created.get(10, TimeUnit.SECONDS);
                } catch (ExecutionException failed) {
                    if (!(failed.getCause() instanceof TopicExistsException)) {
                        throw new IllegalStateException(
                                "Topic " + name + " could not be declared: " + failed.getCause());
                    }
                } catch (TimeoutException | InterruptedException late) {
                    throw new IllegalStateException("Topic " + name + " could not be declared in time");
                }
            });
        }
    }
}
