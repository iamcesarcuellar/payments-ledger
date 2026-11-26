package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.identity.Role;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MembershipRepository extends JpaRepository<MembershipEntity, UUID> {

    Optional<MembershipEntity> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);

    long countByOrganizationIdAndRole(UUID organizationId, Role role);

    @Query("""
            select new com.iamcesarcuellar.ledger.identity.internal.OrganizationMembershipView(
                o.id, o.name, m.role, o.createdAt)
            from MembershipEntity m join OrganizationEntity o on o.id = m.organizationId
            where m.userId = :userId
            order by o.name, o.id""")
    List<OrganizationMembershipView> findOrganizationsOf(@Param("userId") UUID userId);

    @Query("""
            select new com.iamcesarcuellar.ledger.identity.internal.OrganizationMembershipView(
                o.id, o.name, m.role, o.createdAt)
            from MembershipEntity m join OrganizationEntity o on o.id = m.organizationId
            where m.userId = :userId and o.id = :organizationId""")
    Optional<OrganizationMembershipView> findOrganizationOf(
            @Param("userId") UUID userId, @Param("organizationId") UUID organizationId);

    @Query("""
            select new com.iamcesarcuellar.ledger.identity.internal.MemberView(
                u.id, u.email, u.displayName, m.role, m.createdAt)
            from MembershipEntity m join UserEntity u on u.id = m.userId
            where m.organizationId = :organizationId
            order by m.createdAt, u.email""")
    List<MemberView> findMembers(@Param("organizationId") UUID organizationId);

    @Query("""
            select new com.iamcesarcuellar.ledger.identity.internal.MemberView(
                u.id, u.email, u.displayName, m.role, m.createdAt)
            from MembershipEntity m join UserEntity u on u.id = m.userId
            where m.organizationId = :organizationId and m.userId = :userId""")
    Optional<MemberView> findMember(@Param("organizationId") UUID organizationId, @Param("userId") UUID userId);
}
