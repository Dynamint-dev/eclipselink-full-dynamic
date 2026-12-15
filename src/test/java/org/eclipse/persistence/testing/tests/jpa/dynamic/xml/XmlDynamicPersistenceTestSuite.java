package org.eclipse.persistence.testing.tests.jpa.dynamic.xml;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Query;
import jakarta.persistence.spi.PersistenceProvider;
import jakarta.persistence.spi.PersistenceUnitInfo;
import jakarta.persistence.spi.ProviderUtil;
import org.eclipse.persistence.config.PersistenceUnitProperties;
import org.eclipse.persistence.dynamic.DynamicClassLoader;
import org.eclipse.persistence.dynamic.DynamicEntity;
import org.eclipse.persistence.dynamic.DynamicType;
import org.eclipse.persistence.indirection.IndirectContainer;
import org.eclipse.persistence.internal.jpa.EntityManagerFactoryImpl;
import org.eclipse.persistence.internal.jpa.EntityManagerSetupImpl;
import org.eclipse.persistence.internal.jpa.deployment.SEPersistenceUnitInfo;
import org.eclipse.persistence.internal.jpa.deployment.xml.parser.PersistenceContentHandler;
import org.eclipse.persistence.internal.jpa.deployment.xml.parser.XMLExceptionHandler;
import org.eclipse.persistence.jpa.JpaHelper;
import org.eclipse.persistence.jpa.dynamic.JPADynamicHelper;
import org.eclipse.persistence.sessions.server.Server;
import org.eclipse.persistence.testing.tests.jpa.dynamic.DynamicTestHelper;
import org.eclipse.persistence.tools.schemaframework.SchemaManager;
import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.InputStream;
import java.io.StringReader;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit test suite verifying Dynamic JPA configured via XML mapping (eclipselink-orm.xml / orm.xml):
 * 1. Virtual/Dynamic entity definition with &lt;access&gt;VIRTUAL&lt;/access&gt;
 * 2. Hybrid XML relationship with static entities (&lt;many-to-one&gt;, &lt;one-to-many&gt;)
 * 3. XML-configured Lazy loading (fetch="LAZY")
 * 4. Automatic DDL schema generation and CRUD operations
 * 5. JPQL query execution on XML-defined entities
 */
public class XmlDynamicPersistenceTestSuite {

    private static EntityManagerFactory emf;
    private static JPADynamicHelper helper;
    private static Server serverSession;
    private static DynamicClassLoader dcl;

    private static final String XML_PERSISTENCE_UNIT = "xml-dynamic-pu";
    private static final String MAPPING_FILE = "META-INF/dynamic-orm.xml";

    private static final String PU_XML =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
        "<persistence version=\"3.0\" xmlns=\"https://jakarta.ee/xml/ns/persistence\" " +
            "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" " +
            "xsi:schemaLocation=\"https://jakarta.ee/xml/ns/persistence https://jakarta.ee/xml/ns/persistence/persistence_3_0.xsd\">" +
            "<persistence-unit name=\"" + XML_PERSISTENCE_UNIT + "\" transaction-type=\"RESOURCE_LOCAL\">" +
                "<mapping-file>" + MAPPING_FILE + "</mapping-file>" +
                "<exclude-unlisted-classes>false</exclude-unlisted-classes>" +
            "</persistence-unit>" +
        "</persistence>";

    static URL inMemoryUrl = null;
    static {
        try {
            inMemoryUrl = new URL(null, "inmemory:", new URLStreamHandler() {
                @Override
                protected URLConnection openConnection(URL url) {
                    return new URLConnection(url) {
                        @Override
                        public InputStream getInputStream() {
                            return null;
                        }
                        @Override
                        public void connect() {}
                    };
                }
            });
        } catch (MalformedURLException ignored) {}
    }

    @BeforeClass
    public static void setUp() {
        PersistenceContentHandler contentHandler = new PersistenceContentHandler();
        try {
            SAXParserFactory spf = SAXParserFactory.newInstance();
            spf.setNamespaceAware(true);
            SAXParser sp = spf.newSAXParser();
            XMLReader xmlReader = sp.getXMLReader();
            xmlReader.setErrorHandler(new XMLExceptionHandler());
            xmlReader.setContentHandler(contentHandler);
            xmlReader.parse(new InputSource(new StringReader(PU_XML)));
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse PU XML", e);
        }

        final SEPersistenceUnitInfo puInfo = contentHandler.getPersistenceUnits().get(0);
        puInfo.setPersistenceUnitRootUrl(inMemoryUrl);

        dcl = new DynamicClassLoader(Thread.currentThread().getContextClassLoader());
        puInfo.setClassLoader(dcl);

        PersistenceProvider provider = new PersistenceProvider() {
            @Override
            public EntityManagerFactory createEntityManagerFactory(jakarta.persistence.PersistenceConfiguration configuration) {
                return null;
            }

            @Override
            public EntityManagerFactory createContainerEntityManagerFactory(PersistenceUnitInfo info, Map map) {
                return null;
            }

            @Override
            @SuppressWarnings({"rawtypes", "unchecked"})
            public EntityManagerFactory createEntityManagerFactory(String emName, Map map) {
                EntityManagerSetupImpl setup = new EntityManagerSetupImpl(XML_PERSISTENCE_UNIT, XML_PERSISTENCE_UNIT);
                map.put(PersistenceUnitProperties.WEAVING, "static");
                setup.predeploy(puInfo, map);
                return new EntityManagerFactoryImpl(setup, map);
            }

            @Override
            public ProviderUtil getProviderUtil() {
                return null;
            }

            @Override
            public void generateSchema(PersistenceUnitInfo info, Map map) {}

            @Override
            public boolean generateSchema(String persistenceUnitName, Map map) {
                return false;
            }
        };

        Map<String, Object> dbProps = DynamicTestHelper.getDatabaseProperties();
        dbProps.put(PersistenceUnitProperties.CLASSLOADER, dcl);
        emf = provider.createEntityManagerFactory(XML_PERSISTENCE_UNIT, dbProps);

        serverSession = JpaHelper.getServerSession(emf);
        helper = new JPADynamicHelper(emf);

        // Generate schema for XML-defined tables
        SchemaManager sm = new SchemaManager(serverSession);
        sm.createDefaultTables(false);
    }

    @AfterClass
    public static void tearDown() {
        if (serverSession != null) {
            try {
                serverSession.executeNonSelectingSQL("DROP TABLE XML_DYNAMIC_MEMBER");
                serverSession.executeNonSelectingSQL("DROP TABLE XML_DYNAMIC_DEPT");
                serverSession.executeNonSelectingSQL("DROP TABLE XML_STATIC_COMPANY");
            } catch (Exception ignored) {}
        }
        if (emf != null) {
            emf.close();
            emf = null;
        }
    }

    @Before
    public void populateData() {
        EntityManager em = emf.createEntityManager();
        em.getTransaction().begin();

        // 1. Create static company
        XmlStaticCompany company = new XmlStaticCompany("Acme Corp", "France");
        em.persist(company);
        em.flush();

        // 2. Create dynamic department from XML mapping
        DynamicType deptType = helper.getType("XmlDynamicDepartment");
        assertNotNull("XmlDynamicDepartment type must exist in metamodel", deptType);
        DynamicEntity dept = deptType.newDynamicEntity();
        dept.set("name", "Engineering");
        dept.set("budget", 250000.0);
        dept.set("company", company);
        em.persist(dept);
        em.flush();

        // 3. Create dynamic members from XML mapping
        DynamicType memberType = helper.getType("XmlDynamicMember");
        assertNotNull("XmlDynamicMember type must exist in metamodel", memberType);

        DynamicEntity member1 = memberType.newDynamicEntity();
        member1.set("fullName", "Alice Martin");
        member1.set("role", "Architect");
        member1.set("department", dept);

        DynamicEntity member2 = memberType.newDynamicEntity();
        member2.set("fullName", "Bob Dupont");
        member2.set("role", "Developer");
        member2.set("department", dept);

        em.persist(member1);
        em.persist(member2);

        em.getTransaction().commit();
        em.close();

        serverSession.getIdentityMapAccessor().initializeAllIdentityMaps();
    }

    @After
    public void cleanData() {
        EntityManager em = emf.createEntityManager();
        em.getTransaction().begin();
        em.createQuery("DELETE FROM XmlDynamicMember m").executeUpdate();
        em.createQuery("DELETE FROM XmlDynamicDepartment d").executeUpdate();
        em.createQuery("DELETE FROM XmlStaticCompany c").executeUpdate();
        em.getTransaction().commit();
        em.close();
        serverSession.getIdentityMapAccessor().initializeAllIdentityMaps();
    }

    /**
     * Verifies that virtual/dynamic entities configured purely via XML can be queried and traversed.
     */
    @Test
    public void testXmlDynamicEntityCRUD() {
        EntityManager em = emf.createEntityManager();

        DynamicEntity dept = (DynamicEntity) em.createQuery("SELECT d FROM XmlDynamicDepartment d WHERE d.name = 'Engineering'")
                .getSingleResult();
        assertNotNull(dept);
        assertEquals("Engineering", dept.get("name"));
        assertEquals(250000.0, (Double) dept.get("budget"), 0.001);

        // Verify lazy ManyToOne to static company
        XmlStaticCompany company = dept.get("company");
        assertNotNull("Static company should be loaded via XML relation", company);
        assertEquals("Acme Corp", company.getName());
        assertEquals("France", company.getCountry());

        em.close();
    }

    /**
     * Verifies lazy loading of OneToMany relation mapped in XML on static entity.
     */
    @Test
    public void testXmlStaticToDynamicLazyLoading() {
        EntityManager em = emf.createEntityManager();

        XmlStaticCompany company = (XmlStaticCompany) em.createQuery("SELECT c FROM XmlStaticCompany c WHERE c.name = 'Acme Corp'")
                .getSingleResult();
        assertNotNull(company);

        List<DynamicEntity> depts = company.getDepartments();
        assertNotNull("Departments collection should exist", depts);

        if (depts instanceof IndirectContainer ic) {
            assertFalse("Collection should not be initialized before access", ic.isInstantiated());
        }

        // Trigger loading
        assertEquals(1, depts.size());
        DynamicEntity dept = depts.get(0);
        assertEquals("Engineering", dept.get("name"));

        if (depts instanceof IndirectContainer ic) {
            assertTrue("Collection should now be instantiated", ic.isInstantiated());
        }

        em.close();
    }

    /**
     * Verifies XML-configured lazy loading between two dynamic entities (Department -> Members).
     */
    @Test
    public void testXmlDynamicToDynamicLazyLoading() {
        EntityManager em = emf.createEntityManager();

        DynamicEntity dept = (DynamicEntity) em.createQuery("SELECT d FROM XmlDynamicDepartment d WHERE d.name = 'Engineering'")
                .getSingleResult();
        assertNotNull(dept);

        List<DynamicEntity> members = dept.get("members");
        assertNotNull("Members list must be present", members);

        if (members instanceof IndirectContainer ic) {
            assertFalse("Members list should be uninstantiated", ic.isInstantiated());
        }

        // Trigger loading
        assertEquals(2, members.size());

        if (members instanceof IndirectContainer ic) {
            assertTrue("Members list should now be instantiated", ic.isInstantiated());
        }

        em.close();
    }

    /**
     * Verifies cross-cutting JPQL queries using XML mappings.
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testXmlDynamicJPQLQueries() {
        EntityManager em = emf.createEntityManager();

        // 1. Query members filtered by company country
        Query q1 = em.createQuery("SELECT m FROM XmlDynamicMember m WHERE m.department.company.country = :country ORDER BY m.fullName");
        q1.setParameter("country", "France");
        List<DynamicEntity> members = q1.getResultList();
        assertEquals(2, members.size());
        assertEquals("Alice Martin", members.get(0).get("fullName"));
        assertEquals("Bob Dupont", members.get(1).get("fullName"));

        // 2. Query company by dynamic member role
        Query q2 = em.createQuery("SELECT c FROM XmlStaticCompany c JOIN c.departments d JOIN d.members m WHERE m.role = :role");
        q2.setParameter("role", "Architect");
        XmlStaticCompany company = (XmlStaticCompany) q2.getSingleResult();
        assertEquals("Acme Corp", company.getName());

        em.close();
    }
}
