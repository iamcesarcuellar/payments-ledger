package com.iamcesarcuellar.ledger.common.ids;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * Who did something, as every record that names its actor tells it: a person signed in to the panel, an API token of the
 * organization, or the system itself (ADR 48, 103). The kind travels in the actor's identifier ({@link Actors#kindOf}),
 * so no module reads another's tables to tell them apart.
 */
public enum ActorKind {
    PERSON,
    TOKEN,
    SYSTEM;

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }
}
