package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.identity.OrganizationNames;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import com.iamcesarcuellar.ledger.payments.RailParticipants;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Each organization's enrollment in the rail: the first time it needs the rail (its first key), whether it was
 * created before or after payments existed. The rail answers the same participant to a repeated enrollment with the
 * same key, so a crash or two requests at once never leave an organization with two. The key is the organization's
 * own, made by the ledger and sent with the enrollment (ADR 174).
 */
@Service
public class ParticipantService implements RailParticipants {

    private final ParticipantRepository participants;
    private final InstantPaymentRail rail;
    private final RailKeys keys;
    private final ObjectProvider<OrganizationNames> names;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public ParticipantService(
            ParticipantRepository participants,
            InstantPaymentRail rail,
            RailKeys keys,
            ObjectProvider<OrganizationNames> names,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.participants = participants;
        this.rail = rail;
        this.keys = keys;
        this.names = names;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** The organization's participant, enrolling it first when needed; no database transaction is open meanwhile. */
    @Override
    public String ensureEnrolled(UUID organizationId) {
        Optional<String> known = participants.participantOf(organizationId);
        if (known.isPresent()) {
            return known.get();
        }
        OrganizationNames lookup = names.getIfAvailable();
        String name = lookup == null
                ? organizationId.toString()
                : lookup.nameOf(organizationId).orElse(organizationId.toString());
        // The key is kept before the rail hears of it: an enrollment repeated after a crash sends the same key again.
        InstantPaymentRail.Enrollment enrollment = rail.enroll(organizationId, name, keys.keyFor(organizationId));
        if (enrollment.participantId() == null) {
            throw PaymentsProblems.railUnavailable();
        }
        transactions.executeWithoutResult(
                status -> participants.insert(organizationId, enrollment.participantId(), clock.instant()));
        return participants.participantOf(organizationId).orElseThrow();
    }

    @Override
    public Optional<String> participantOf(UUID organizationId) {
        return participants.participantOf(organizationId);
    }

    @Override
    public java.util.Map<UUID, String> enrolled() {
        return participants.all();
    }

    public Optional<UUID> organizationOf(String participantId) {
        return participants.organizationOf(participantId);
    }
}
