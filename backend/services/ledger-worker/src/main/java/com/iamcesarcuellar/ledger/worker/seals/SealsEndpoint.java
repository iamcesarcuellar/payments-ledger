package com.iamcesarcuellar.ledger.worker.seals;

import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.ledger.Seals.Verification;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.stereotype.Component;

/**
 * The verification of the sealed ledger (ADR 83, 109), on the worker's management endpoint {@code /actuator/seals},
 * reached only from inside the stack and with the worker's operations token (ADR 178; {@code make seals-verify} runs it
 * in the worker's container):
 *
 * <ul>
 *   <li>{@code GET /actuator/seals}: what waits for a seal over the whole ledger;</li>
 *   <li>{@code GET /actuator/seals/verify/all} or {@code /verify/<organization>}: recompute every chain, or one, and say
 *       the first seal of each that does not match and what changed, is missing or is extra. {@code ok} is false when
 *       anything does not match; the make target then ends with an error.</li>
 * </ul>
 */
@Component
@Endpoint(id = "seals")
class SealsEndpoint {

    private final Seals seals;

    SealsEndpoint(Seals seals) {
        this.seals = seals;
    }

    @ReadOperation
    public Map<String, Object> status() {
        Seals.Waiting waiting = seals.waitingEverywhere();
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("waitingEntries", waiting.entries());
        answer.put("waitingLines", waiting.lines());
        answer.put("oldestWaitingAt", waiting.oldestRecordedAt());
        answer.put("organizationsWaiting", seals.organizationsWaiting().size());
        return answer;
    }

    @ReadOperation
    public Map<String, Object> verify(@Selector String action, @Selector String target) {
        if (!"verify".equals(action)) {
            throw new IllegalArgumentException("Read verify/all or verify/<organization>");
        }
        List<Verification> results =
                "all".equals(target) ? seals.verifyAll() : List.of(seals.verify(UUID.fromString(target)));
        long broken = results.stream().filter(result -> !result.intact()).count();
        long warnings =
                results.stream().mapToLong(result -> result.warnings().size()).sum();
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("ok", broken == 0);
        answer.put("organizations", results.size());
        answer.put("broken", broken);
        answer.put("seals", results.stream().mapToLong(Verification::seals).sum());
        answer.put("entries", results.stream().mapToLong(Verification::entries).sum());
        answer.put("warnings", warnings);
        answer.put(
                "waitingEntries",
                results.stream().mapToLong(result -> result.waiting().entries()).sum());
        // Of every organization, only those that need a look; of one organization, its result whatever it is.
        answer.put(
                "results",
                results.stream()
                        .filter(result -> !"all".equals(target)
                                || !result.intact()
                                || !result.warnings().isEmpty())
                        .toList());
        return answer;
    }
}
