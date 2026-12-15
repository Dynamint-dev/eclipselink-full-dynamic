package org.eclipse.persistence.testing.tests.jpa.dynamic.patch;

import java.util.List;

import org.eclipse.persistence.internal.helper.WriteLockManager;
import org.eclipse.persistence.internal.sessions.ObjectChangeSet;
import org.junit.Test;

public class WriteLockManagerPatchTest {

    /**
     * Backport of eclipse-ee4j/eclipselink#2943: the change set of a new object whose IDENTITY id
     * is not assigned yet has a null id; the lock diagnostics must skip it instead of failing the
     * commit with a NullPointerException.
     */
    @Test
    public void anIdLessChangeSetIsSkippedByTheLockDiagnostics() {
        Thread thread = Thread.currentThread();
        try {
            WriteLockManager.populateMapThreadToObjectIdsWithChagenSet(thread, List.of(new ObjectChangeSet()));
        } finally {
            WriteLockManager.clearMapThreadToObjectIdsWithChagenSet(thread);
        }
    }
}
