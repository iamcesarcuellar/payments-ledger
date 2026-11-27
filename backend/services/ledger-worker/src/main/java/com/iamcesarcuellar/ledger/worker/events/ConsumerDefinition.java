package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import java.util.ArrayList;
import java.util.List;

/**
 * A consumer: its name (also its inbox's and the start of its group's and topics' names), the topics of facts it reads,
 * and what it does with each event. Its retry topics are {@code ledger.<name>.retry.<n>} and its failed topic
 * {@code ledger.<name>.failed} (ADR 77); its group is {@code ledger.<name>}, and the group that reprocesses its failed
 * topic {@code ledger.<name>.reprocess}.
 */
record ConsumerDefinition(String name, List<String> sourceTopics, Handler handler, Rebuild rebuild) {

    /** What a consumer does with one event, inside the transaction that also marks it in the inbox. */
    interface Handler {

        boolean takes(String type);

        void apply(ConsumedEvent event);
    }

    /** How a projection is rebuilt from the start of its topics; null for consumers that are not rebuilt. */
    interface Rebuild {

        /** Deletes the projection and marks it rebuilding towards these end offsets, in the caller's transaction. */
        void start(String targets);

        /** Marks the projection ready again. */
        void finish();

        /** The end offsets of a rebuild under way, as {@link #start} kept them, or null when none is. */
        String targets();
    }

    String groupId() {
        return "ledger." + name;
    }

    String reprocessGroupId() {
        return "ledger." + name + ".reprocess";
    }

    String retryTopic(int step) {
        return "ledger." + name + ".retry." + step;
    }

    String failedTopic() {
        return "ledger." + name + ".failed";
    }

    List<String> retryTopics(int steps) {
        List<String> topics = new ArrayList<>(steps);
        for (int step = 1; step <= steps; step++) {
            topics.add(retryTopic(step));
        }
        return topics;
    }

    /** 0 for a topic of facts, n for the n-th retry topic, -1 for anything else. */
    int stageOf(String topic, int steps) {
        if (sourceTopics.contains(topic)) {
            return 0;
        }
        for (int step = 1; step <= steps; step++) {
            if (retryTopic(step).equals(topic)) {
                return step;
            }
        }
        return -1;
    }
}
