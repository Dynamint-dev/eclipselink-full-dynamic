package org.eclipse.persistence.testing.tests.jpa.dynamic.patch;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertThrows;

import java.util.UUID;

import org.eclipse.persistence.internal.sessions.AbstractSession;
import org.eclipse.persistence.internal.sessions.RepeatableWriteUnitOfWork;
import org.eclipse.persistence.logging.SessionLog;
import org.eclipse.persistence.sessions.DatabaseLogin;
import org.eclipse.persistence.sessions.Project;
import org.eclipse.persistence.sessions.server.ClientSession;
import org.eclipse.persistence.sessions.server.Server;
import org.junit.Test;

/**
 * When acquireWriteLocks fails and releaseWriteLocks fails in turn, the commit must still roll the
 * database transaction back: otherwise the connection returns to the pool idle in transaction,
 * holding its row locks. The original failure is the one reported.
 */
public class FailedLockReleaseRollbackTest {

    /** Fails to acquire the write locks, then to release them. */
    private static final class FailingLocksUnitOfWork extends RepeatableWriteUnitOfWork {
        private final Throwable acquireFailure;

        FailingLocksUnitOfWork(ClientSession parent, Throwable acquireFailure) {
            super((AbstractSession) parent, null);
            this.acquireFailure = acquireFailure;
        }

        @Override
        protected void acquireWriteLocks() {
            if (acquireFailure instanceof Error) {
                throw (Error) acquireFailure;
            }
            throw (RuntimeException) acquireFailure;
        }

        @Override
        public void releaseWriteLocks() {
            throw new IllegalStateException("locks acquired half way");
        }
    }

    @Test
    public void aRuntimeExceptionStillRollsTheDatabaseTransactionBack() {
        assertRolledBack(new NullPointerException("lock diagnostics"));
    }

    @Test
    public void anErrorStillRollsTheDatabaseTransactionBack() {
        assertRolledBack(new AssertionError("lock diagnostics"));
    }

    private static void assertRolledBack(Throwable acquireFailure) {
        DatabaseLogin login = new DatabaseLogin();
        login.setDriverClassName("org.h2.Driver");
        login.setConnectionString("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        login.setUserName("sa");
        login.setPassword("");
        Server server = new Project(login).createServerSession();
        server.setLogLevel(SessionLog.OFF);
        server.login();
        try {
            ClientSession client = server.acquireClientSession();
            FailingLocksUnitOfWork uow = new FailingLocksUnitOfWork(client, acquireFailure);
            uow.setShouldTerminateTransaction(true); // as EntityTransaction.commit() sets it
            uow.beginEarlyTransaction();

            Throwable thrown = assertThrows(Throwable.class, uow::commitTransactionAfterWriteChanges);
            assertFalse("the database transaction was left open", client.isInTransaction());
            assertSame("the original failure must be reported", acquireFailure, thrown);
            client.release();
        } finally {
            server.logout();
        }
    }
}
