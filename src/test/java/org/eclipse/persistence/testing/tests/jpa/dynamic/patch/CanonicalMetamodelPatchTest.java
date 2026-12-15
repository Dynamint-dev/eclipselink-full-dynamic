package org.eclipse.persistence.testing.tests.jpa.dynamic.patch;

import static org.junit.Assert.assertThrows;

import java.lang.reflect.Proxy;

import jakarta.persistence.metamodel.Metamodel;

import org.eclipse.persistence.internal.jpa.EntityManagerSetupImpl;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** The canonical metamodel lookup runs by default, and can be switched off. */
public class CanonicalMetamodelPatchTest {

    private static final String PROPERTY = "eclipselink-full-dynamic.canonical-metamodel";

    private String previous;

    private static final class LookupStarted extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private static final class Setup extends EntityManagerSetupImpl {
        Setup() {
            super("canonical-metamodel", "canonical-metamodel");
        }

        /** Fails with LookupStarted as soon as the metamodel is read. */
        void initialize() {
            initializeCanonicalMetamodel((Metamodel) Proxy.newProxyInstance(
                    Metamodel.class.getClassLoader(), new Class<?>[] {Metamodel.class},
                    (proxy, method, args) -> {
                        throw new LookupStarted();
                    }));
        }
    }

    @Before
    public void saveProperty() {
        previous = System.clearProperty(PROPERTY);
    }

    @After
    public void restoreProperty() {
        if (previous == null) {
            System.clearProperty(PROPERTY);
        } else {
            System.setProperty(PROPERTY, previous);
        }
    }

    @Test
    public void theLookupRunsByDefault() {
        assertThrows(LookupStarted.class, () -> new Setup().initialize());
    }

    @Test
    public void theLookupIsSkippedWhenDisabled() {
        System.setProperty(PROPERTY, "false");
        new Setup().initialize();
    }
}
