package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What the worker deletes once it is old (ADR 136): a session a week after it expired or was revoked; a session in use is
 * kept, and so is one that ended less than a week ago.
 */
@Tag("edge-cases")
class ExpiriesTest {

    @Test
    void sessionsAreDeletedAWeekAfterTheyExpiredOrWereRevokedAndLiveOnesAreKept() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person signedOut = organization.memberPerson(Role.VIEWER);
        TestOrg.Person unused = organization.memberPerson(Role.VIEWER);
        signedOut.session().post("/api/v1/auth/logout", null).expect(204);
        TestApplication.CLOCK.advance(Duration.ofDays(6));
        Jobs.purgeSessions();
        assertThat(sessions(signedOut.userId()))
                .as("revoked less than a week ago")
                .isEqualTo(1);
        assertThat(sessions(unused.userId())).as("expired less than a week ago").isEqualTo(1);
        TestApplication.CLOCK.advance(Duration.ofDays(1).plusMinutes(1));
        Jobs.purgeSessions();
        assertThat(sessions(signedOut.userId())).as("revoked a week ago").isZero();
        assertThat(sessions(unused.userId()))
                .as("its absolute limit passed less than a week ago")
                .isEqualTo(1);
        TestApplication.CLOCK.advance(Duration.ofHours(12));
        Jobs.purgeSessions();
        assertThat(sessions(unused.userId()))
                .as("its absolute limit passed a week ago")
                .isZero();
        TestOrg fresh = TestOrg.create();
        fresh.owner().get("/api/v1/me").expect(200);
        Jobs.purgeSessions();
        assertThat(sessions(fresh.ownerId)).as("a session in use").isPositive();
    }

    private static long sessions(UUID userId) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM identity.sessions WHERE user_id = :user")
                .param("user", userId)
                .query(Long.class)
                .single();
    }
}
