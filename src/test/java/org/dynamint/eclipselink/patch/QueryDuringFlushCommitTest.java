package org.dynamint.eclipselink.patch;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;
import java.util.UUID;

import org.eclipse.persistence.internal.sessions.AbstractSession;
import org.eclipse.persistence.internal.sessions.RepeatableWriteUnitOfWork;
import org.eclipse.persistence.internal.sessions.UnitOfWorkChangeSet;
import org.eclipse.persistence.queries.DataModifyQuery;
import org.eclipse.persistence.queries.DataReadQuery;
import org.eclipse.persistence.queries.SQLCall;
import org.eclipse.persistence.sessions.DatabaseLogin;
import org.eclipse.persistence.sessions.Project;
import org.eclipse.persistence.sessions.SessionEvent;
import org.eclipse.persistence.sessions.SessionEventAdapter;
import org.eclipse.persistence.sessions.server.ClientSession;
import org.eclipse.persistence.sessions.server.Server;
import org.junit.jupiter.api.Test;

class QueryDuringFlushCommitTest {

    /** Opens the flush, which JPA reaches through EntityManager.flush(). */
    private static final class FlushableUnitOfWork extends RepeatableWriteUnitOfWork {
        FlushableUnitOfWork(ClientSession parent) {
            super((AbstractSession) parent, null);
        }

        void flushChanges() {
            commitToDatabaseWithPreBuiltChangeSet(new UnitOfWorkChangeSet(this), false, false);
        }
    }

    /**
     * A JPA query run by a listener while the changes are being written asks for an early transaction
     * (QueryImpl.executeReadQuery). One is already open: opening a second level left the commit
     * closing that level only, and the connection went back to the pool uncommitted, its work lost
     * without an error.
     */
    @Test
    void aQueryRunDuringTheFlushDoesNotLoseTheCommit() {
        DatabaseLogin login = new DatabaseLogin();
        login.setDriverClassName("org.h2.Driver");
        login.setConnectionString("jdbc:h2:mem:" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1");
        login.setUserName("sa");
        login.setPassword("");
        Server server = new Project(login).createServerSession();
        server.setLogLevel(org.eclipse.persistence.logging.SessionLog.OFF);
        server.login();
        try {
            server.executeQuery(new DataModifyQuery(new SQLCall("CREATE TABLE T (ID INT)")));
            ClientSession client = server.acquireClientSession();
            FlushableUnitOfWork uow = new FlushableUnitOfWork(client);
            uow.getEventManager().addListener(new SessionEventAdapter() {
                @Override
                public void prepareUnitOfWork(SessionEvent event) {
                    uow.beginEarlyTransaction();       // as QueryImpl does
                }
            });
            uow.beginEarlyTransaction();               // as Spring's EclipseLinkJpaDialect
            uow.executeQuery(new DataModifyQuery(new SQLCall("INSERT INTO T VALUES (1)")));

            uow.flushChanges();
            uow.commitTransactionAfterWriteChanges();

            assertFalse(client.isInTransaction(), "the database transaction was left open");
            client.release();
            List<?> rows = (List<?>) server.executeQuery(new DataReadQuery(new SQLCall("SELECT ID FROM T")));
            assertEquals(1, rows.size(), "the row was committed");
        } finally {
            server.logout();
        }
    }
}
