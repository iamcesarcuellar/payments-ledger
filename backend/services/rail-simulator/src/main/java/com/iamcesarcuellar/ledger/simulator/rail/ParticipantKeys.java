package com.iamcesarcuellar.ledger.simulator.rail;

import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.simulator.SimulatorSecrets;
import com.iamcesarcuellar.ledger.simulator.messages.Signatures;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The keys of the rail's participants (ADR 174), kept sealed (ADR 173). A participant's key never changes once it
 * enrolled, so each one is opened once and kept in memory; the external participant, which never signs, has none.
 */
@Component
public class ParticipantKeys implements Signatures.Keys {

    private final ParticipantRepository participants;
    private final SecretBox box;
    private final Map<String, byte[]> opened = new ConcurrentHashMap<>();

    public ParticipantKeys(ParticipantRepository participants, SecretBox box) {
        this.participants = participants;
        this.box = box;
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
        Optional<ParticipantRepository.SealedKey> sealed = participants.sealedKeyOf(participant);
        if (sealed.isEmpty()) {
            return Optional.empty();
        }
        Optional<byte[]> key = Signatures.keyBytes(box.open(
                sealed.get().sealed(),
                SimulatorSecrets.participantKey(sealed.get().reference())));
        key.ifPresent(bytes -> opened.put(participant, bytes));
        return key.map(byte[]::clone);
    }

    /** Whether {@code key} is the one the participant of this reference enrolled with. */
    public boolean enrolledWith(String reference, String key) {
        return participants
                .sealedKeyByReference(reference)
                .map(kept -> box.open(kept, SimulatorSecrets.participantKey(reference)))
                .map(stored -> MessageDigest.isEqual(
                        stored.getBytes(StandardCharsets.US_ASCII), key.getBytes(StandardCharsets.US_ASCII)))
                .orElse(false);
    }

    /** The key sealed for the participant of this reference, as an enrollment keeps it. */
    public String seal(String reference, String key) {
        return box.seal(key, SimulatorSecrets.participantKey(reference));
    }
}
