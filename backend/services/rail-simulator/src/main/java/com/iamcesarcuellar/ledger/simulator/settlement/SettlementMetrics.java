package com.iamcesarcuellar.ledger.simulator.settlement;

import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Close;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** Business metrics of the rail's settlement day: closes, files published and the differences put in them. */
@Component
public class SettlementMetrics {

    private final MeterRegistry meters;

    public SettlementMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    void dayClosed(Close close) {
        Counter.builder("rail.settlement.days.closed")
                .description("Settlement days the rail closed")
                .register(meters)
                .increment();
        Counter.builder("rail.settlement.lines")
                .description("Lines of the settlement files written at the closes")
                .register(meters)
                .increment(close.lines());
    }

    void filePublished(boolean repeated) {
        Counter.builder("rail.settlement.files.published")
                .description(
                        "Settlement files published in the participants' mailboxes, the second copy of a repeated file apart")
                .tag("copy", repeated ? "repeated" : "first")
                .register(meters)
                .increment();
    }

    void differencePut(String kind, boolean applied) {
        Counter.builder("rail.settlement.differences")
                .description(
                        "Differences asked for the settlement files, by kind: applied, or not applied for lack of a line")
                .tag("kind", kind)
                .tag("outcome", applied ? "applied" : "not_applied")
                .register(meters)
                .increment();
    }

    public void mailboxRead(String outcome) {
        Counter.builder("rail.settlement.mailbox.reads")
                .description("Participants' reads of their mailbox and downloads of their files, by outcome")
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }
}
