package org.dynamint.eclipselink.patch;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import java.util.List;

import org.eclipse.persistence.internal.helper.WriteLockManager;
import org.eclipse.persistence.internal.sessions.ObjectChangeSet;
import org.junit.jupiter.api.Test;

class WriteLockManagerPatchTest {

    /**
     * Backport of eclipse-ee4j/eclipselink#2943: the change set of a new object whose IDENTITY id
     * is not assigned yet has a null id; the lock diagnostics must skip it instead of failing the
     * commit with a NullPointerException.
     */
    @Test
    void anIdLessChangeSetIsSkippedByTheLockDiagnostics() {
        assertDoesNotThrow(() -> WriteLockManager.populateMapThreadToObjectIdsWithChagenSet(
                Thread.currentThread(), List.of(new ObjectChangeSet())));
    }
}
