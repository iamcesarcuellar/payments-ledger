package com.iamcesarcuellar.ledger.common.invariants;

import java.time.Duration;

/**
 * The properties of the invariants ({@code ledger.invariants.*}): how many identifiers a failing result keeps as
 * examples; how long an evaluation may hold its organization before another may take it ({@code lease}, for a process
 * that died while evaluating); the longest a statement of a check may run; how long the API waits for an evaluation asked
 * for now before answering that it goes on ({@code request-wait}); and the outbox's retention, with the margin by which
 * the rule of events stays clear of it.
 */
public record InvariantSettings(
        int exampleLimit,
        Duration lease,
        Duration statementTimeout,
        Duration requestWait,
        Duration outboxRetention,
        Duration horizonMargin) {}
