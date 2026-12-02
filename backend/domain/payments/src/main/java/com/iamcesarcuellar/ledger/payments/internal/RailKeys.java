package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The keys the organizations share with the rail (ADR 174): one per organization, made the first time it enrolls and
 * kept sealed (ADR 173). A participant's key never changes once made, so each one is opened once and kept in memory;
 * a participant the ledger does not know has no key, and its messages are refused.
 */
@Component
public class RailKeys implements RailSignatures.ParticipantKeys {

    private final RailKeyRepository keys;
    private final SecretBox box;
    private final Clock clock;
    private final Map<String, byte[]> opened = new ConcurrentHashMap<>();

    public RailKeys(RailKeyRepository keys, SecretBox box, Clock clock) {
        this.keys = keys;
        this.box = box;
        this.clock = clock;
    }

    /** The organization's key, made and kept the first time; the same one every time after. */
    public String keyFor(UUID organizationId) {
        Optional<String> sealed = keys.sealedKeyOf(organizationId);
        if (sealed.isEmpty()) {
            keys.insertIfAbsent(
                    organizationId,
                    box.seal(RailSignatures.newKey(), RailKeyRepository.place(organizationId)),
                    clock.instant());
            sealed = keys.sealedKeyOf(organizationId);
        }
        return box.open(sealed.orElseThrow(), RailKeyRepository.place(organizationId));
    }

    @Override
    public Optional<byte[]> keyOf(String participant) {
        if (participant == null) {
            return Optional.empty();
        }
        byte[] known = opened.get(participant);
        if (known != null) {
            return Optional.of(known.clone());
        }
        Optional<RailKeyRepository.SealedKey> sealed = keys.sealedKeyOfParticipant(participant);
        if (sealed.isEmpty()) {
            return Optional.empty();
        }
        byte[] key = RailSignatures.keyBytes(box.open(
                sealed.get().sealed(), RailKeyRepository.place(sealed.get().organizationId())));
        opened.put(participant, key);
        return Optional.of(key.clone());
    }
}
