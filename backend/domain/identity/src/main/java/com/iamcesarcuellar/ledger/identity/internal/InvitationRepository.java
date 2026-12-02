package com.iamcesarcuellar.ledger.identity.internal;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InvitationRepository extends JpaRepository<InvitationEntity, UUID> {

    /** The organization's open invitations, newest first. */
    @Query("""
            select i from InvitationEntity i
            where i.organizationId = :organizationId and i.acceptedAt is null and i.cancelledAt is null
            order by i.invitedAt desc, i.id desc""")
    List<InvitationEntity> findOpen(@Param("organizationId") UUID organizationId);

    /** The open invitation of the address to the organization, if there is one. */
    @Query("""
            select i from InvitationEntity i
            where i.organizationId = :organizationId and i.email = :email
              and i.acceptedAt is null and i.cancelledAt is null""")
    Optional<InvitationEntity> findOpen(@Param("organizationId") UUID organizationId, @Param("email") String email);

    /**
     * Every open invitation of the address, locked: of two acceptances at once, the second waits for the first and then
     * finds none open.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select i from InvitationEntity i
            where i.email = :email and i.acceptedAt is null and i.cancelledAt is null
            order by i.invitedAt, i.id""")
    List<InvitationEntity> findOpenOfForUpdate(@Param("email") String email);
}
