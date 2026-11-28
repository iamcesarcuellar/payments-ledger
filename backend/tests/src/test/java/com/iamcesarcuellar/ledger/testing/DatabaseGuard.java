package com.iamcesarcuellar.ledger.testing;

import org.junit.platform.launcher.LauncherSession;
import org.junit.platform.launcher.LauncherSessionListener;

/**
 * The guard at start-up (ADR 124): before the first test is even discovered, a run that needs the database checks that
 * it reached the test one, and refuses to start otherwise. The set that needs no database skips it; any of its tests that
 * tried to connect would meet the same check in {@link TestDatabase#connect()}.
 */
public class DatabaseGuard implements LauncherSessionListener {

    @Override
    public void launcherSessionOpened(LauncherSession session) {
        if (TestRun.needsDatabase()) {
            TestDatabase.verify();
        }
    }
}
