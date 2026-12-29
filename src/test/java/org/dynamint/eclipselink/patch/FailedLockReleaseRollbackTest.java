package org.dynamint.eclipselink.patch;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.UUID;

import org.eclipse.persistence.internal.sessions.AbstractSession;
import org.eclipse.persistence.internal.sessions.RepeatableWriteUnitOfWork;
import org.eclipse.persistence.sessions.DatabaseLogin;
import org.eclipse.persistence.sessions.Project;
import org.eclipse.persistence.sessions.server.ClientSession;
import org.eclipse.persistence.sessions.server.Server;
import org.junit.jupiter.api.Test;

class FailedLockReleaseRollbackTest {

    /** Fails where the CIR re-freeze failed: acquiring the write locks, then releasing them. */
    private static final class FailingLocksUnitOfWork extends RepeatableWriteUnitOfWork {
        FailingLocksUnitOfWork(ClientSession parent) {
            super((AbstractSession) parent, null);
        }

        @Override
        protected void acquireWriteLocks() {
            throw new NullPointerException("lock diagnostics");
        }

        @Override
        public void releaseWriteLocks() {
            throw new IllegalStateException("locks acquired half way");
        }
    }

    /**
     * When acquireWriteLocks fails and releaseWriteLocks fails in turn, the commit must still roll
     * the database transaction back: otherwise the connection returns to the pool idle in
     * transaction, holding its row locks.
     */
    @Test
    void aFailedLockReleaseStillRollsTheDatabaseTransactionBack() {
        DatabaseLogin login = new DatabaseLogin();
        login.setDriverClassName("org.h2.Driver");
        login.setConnectionString("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        login.setUserName("sa");
        login.setPassword("");
        Server server = new Project(login).createServerSession();
        server.setLogLevel(org.eclipse.persistence.logging.SessionLog.OFF);
        server.login();
        try {
            ClientSession client = server.acquireClientSession();
            FailingLocksUnitOfWork uow = new FailingLocksUnitOfWork(client);
            uow.setShouldTerminateTransaction(true);   // as EntityTransaction.commit() sets it
            uow.beginEarlyTransaction();               // as Spring's EclipseLinkJpaDialect

            assertThrows(RuntimeException.class, uow::commitTransactionAfterWriteChanges);
            assertFalse(client.isInTransaction(), "the database transaction was left open");
            client.release();
        } finally {
            server.logout();
        }
    }
}
