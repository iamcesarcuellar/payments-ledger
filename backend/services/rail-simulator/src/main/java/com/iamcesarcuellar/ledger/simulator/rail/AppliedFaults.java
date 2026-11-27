package com.iamcesarcuellar.ledger.simulator.rail;

import java.util.List;
import java.util.Map;

/** The faults an operation took when it started, with their seconds and copies. */
public record AppliedFaults(Map<String, Fault> faults) {

    public static final AppliedFaults NONE = new AppliedFaults(Map.of());

    public boolean has(String kind) {
        return faults.containsKey(kind);
    }

    public int seconds(String kind) {
        Fault fault = faults.get(kind);
        return fault == null ? 0 : fault.seconds();
    }

    public int copies() {
        Fault fault = faults.get(Fault.DUPLICATE);
        return fault == null ? 1 : fault.copies();
    }

    public List<String> kinds() {
        return Fault.KINDS.stream().filter(faults::containsKey).toList();
    }
}
