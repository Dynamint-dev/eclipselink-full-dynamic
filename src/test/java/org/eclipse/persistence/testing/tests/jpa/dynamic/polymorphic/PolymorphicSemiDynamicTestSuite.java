package org.eclipse.persistence.testing.tests.jpa.dynamic.polymorphic;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.spi.PersistenceProvider;
import jakarta.persistence.spi.PersistenceUnitInfo;
import jakarta.persistence.spi.ProviderUtil;
import org.eclipse.persistence.config.PersistenceUnitProperties;
import org.eclipse.persistence.dynamic.DynamicClassLoader;
import org.eclipse.persistence.dynamic.DynamicEntity;
import org.eclipse.persistence.dynamic.DynamicType;
import org.eclipse.persistence.internal.jpa.EntityManagerFactoryImpl;
import org.eclipse.persistence.internal.jpa.EntityManagerSetupImpl;
import org.eclipse.persistence.internal.jpa.deployment.SEPersistenceUnitInfo;
import org.eclipse.persistence.internal.jpa.deployment.xml.parser.PersistenceContentHandler;
import org.eclipse.persistence.internal.jpa.deployment.xml.parser.XMLExceptionHandler;
import org.eclipse.persistence.jpa.JpaHelper;
import org.eclipse.persistence.jpa.dynamic.JPADynamicHelper;
import org.eclipse.persistence.jpa.dynamic.JPADynamicTypeBuilder;
import org.eclipse.persistence.mappings.VariableOneToOneMapping;
import org.eclipse.persistence.sessions.server.Server;
import org.eclipse.persistence.testing.tests.jpa.dynamic.DynamicTestHelper;
import org.eclipse.persistence.tools.schemaframework.SchemaManager;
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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Test suite validating semi-dynamic polymorphic relations:
 * 1. Semi-dynamic polymorphic associations (VariableOneToOneMapping) pointing to Static Entity (StaticProject) or Dynamic Entity (DynamicMedicalCare)
 * 2. Dynamic multi-type entities and polymorphic querying via Criteria and JPQL
 * 3. Navigation and lazy loading on polymorphic relationships
 */
public class PolymorphicSemiDynamicTestSuite {

    private static EntityManagerFactory emf;
    private static JPADynamicHelper helper;
    private static Server serverSession;
    private static DynamicType commentType;
    private static DynamicType careType;
    private static DynamicType taskType;

    private static final String POLY_PU_NAME = "poly-dynamic-pu";

    private static final String PU_XML =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
        "<persistence version=\"3.0\" xmlns=\"https://jakarta.ee/xml/ns/persistence\" " +
            "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" " +
            "xsi:schemaLocation=\"https://jakarta.ee/xml/ns/persistence https://jakarta.ee/xml/ns/persistence/persistence_3_0.xsd\">" +
            "<persistence-unit name=\"" + POLY_PU_NAME + "\" transaction-type=\"RESOURCE_LOCAL\">" +
                "<class>org.eclipse.persistence.testing.tests.jpa.dynamic.polymorphic.StaticProject</class>" +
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
                        public InputStream getInputStream() { return null; }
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

        final DynamicClassLoader dcl = new DynamicClassLoader(Thread.currentThread().getContextClassLoader());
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
                EntityManagerSetupImpl setup = new EntityManagerSetupImpl(POLY_PU_NAME, POLY_PU_NAME);
                map.put(PersistenceUnitProperties.WEAVING, "false");
                setup.predeploy(puInfo, map);
                return new EntityManagerFactoryImpl(setup, map);
            }

            @Override
            public ProviderUtil getProviderUtil() { return null; }
            @Override
            public void generateSchema(PersistenceUnitInfo info, Map map) {}
            @Override
            public boolean generateSchema(String persistenceUnitName, Map map) { return false; }
        };

        Map<String, Object> dbProps = DynamicTestHelper.getDatabaseProperties();
        dbProps.put(PersistenceUnitProperties.CLASSLOADER, dcl);
        emf = provider.createEntityManagerFactory(POLY_PU_NAME, dbProps);

        serverSession = JpaHelper.getServerSession(emf);
        helper = new JPADynamicHelper(emf);

        // Register Interface descriptor for DynamicEntity so VariableOneToOne knows it's a polymorphic interface
        org.eclipse.persistence.descriptors.RelationalDescriptor interfaceDescriptor = new org.eclipse.persistence.descriptors.RelationalDescriptor();
        interfaceDescriptor.setJavaInterface(DynamicEntity.class);
        interfaceDescriptor.descriptorIsForInterface();
        serverSession.getProject().addDescriptor(interfaceDescriptor);

        // 1. Dynamic MedicalCare entity
        Class<?> careClass = dcl.createDynamicClass("model.poly.DynamicMedicalCare");
        JPADynamicTypeBuilder careBuilder = new JPADynamicTypeBuilder(careClass, null, "POLY_CARE");
        careBuilder.setPrimaryKeyFields("CARE_ID");
        careBuilder.addDirectMapping("id", int.class, "CARE_ID");
        careBuilder.addDirectMapping("ssn", String.class, "SSN");
        careBuilder.configureSequencing("POLY_CARE_SEQ", "CARE_ID");

        // 2. Dynamic Polymorphic Comment entity (points to StaticProject OR DynamicMedicalCare via VariableOneToOne)
        Class<?> commentClass = dcl.createDynamicClass("model.poly.PolymorphicComment");
        JPADynamicTypeBuilder commentBuilder = new JPADynamicTypeBuilder(commentClass, null, "POLY_COMMENT");
        commentBuilder.setPrimaryKeyFields("COMMENT_ID");
        commentBuilder.addDirectMapping("id", int.class, "COMMENT_ID");
        commentBuilder.addDirectMapping("content", String.class, "CONTENT");
        commentBuilder.configureSequencing("POLY_CMT_SEQ", "COMMENT_ID");

        // Variable 1:1 mapping on Comment -> Owner (can be StaticProject or DynamicMedicalCare)
        VariableOneToOneMapping varOwnerMapping = new VariableOneToOneMapping();
        varOwnerMapping.setAttributeName("owner");
        varOwnerMapping.setReferenceClass(DynamicEntity.class);
        varOwnerMapping.setTypeFieldName("POLY_COMMENT.OWNER_TYPE");
        varOwnerMapping.addForeignQueryKeyName("POLY_COMMENT.OWNER_ID", "id");
        varOwnerMapping.addClassIndicator(StaticProject.class, "StaticProject");
        varOwnerMapping.addClassIndicator(careClass, "DynamicMedicalCare");
        varOwnerMapping.useBasicIndirection();
        commentBuilder.addMapping(varOwnerMapping);

        // 3. Dynamic Task entity with type discrimination
        Class<?> taskClass = dcl.createDynamicClass("model.poly.Task");
        JPADynamicTypeBuilder taskBuilder = new JPADynamicTypeBuilder(taskClass, null, "POLY_TASK");
        taskBuilder.setPrimaryKeyFields("TASK_ID");
        taskBuilder.addDirectMapping("id", int.class, "POLY_TASK.TASK_ID");
        taskBuilder.addDirectMapping("title", String.class, "POLY_TASK.TITLE");
        taskBuilder.addDirectMapping("taskType", String.class, "POLY_TASK.TASK_TYPE");
        taskBuilder.addDirectMapping("severity", String.class, "POLY_TASK.SEVERITY");
        taskBuilder.addDirectMapping("estimatedDays", Integer.class, "POLY_TASK.EST_DAYS");
        taskBuilder.configureSequencing("POLY_TASK_SEQ", "TASK_ID");

        careType = careBuilder.getType();
        commentType = commentBuilder.getType();
        taskType = taskBuilder.getType();

        helper.addTypes(false, false, careType, commentType, taskType);

        SchemaManager sm = new SchemaManager(serverSession);
        sm.createDefaultTables(false);
    }

    @AfterClass
    public static void tearDown() {
        if (serverSession != null) {
            try {
                serverSession.executeNonSelectingSQL("DROP TABLE POLY_TASK");
                serverSession.executeNonSelectingSQL("DROP TABLE POLY_COMMENT");
                serverSession.executeNonSelectingSQL("DROP TABLE POLY_CARE");
                serverSession.executeNonSelectingSQL("DROP TABLE POLY_STATIC_PROJECT");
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
        em.createQuery("DELETE FROM PolymorphicComment c").executeUpdate();
        em.createQuery("DELETE FROM DynamicMedicalCare m").executeUpdate();
        em.createQuery("DELETE FROM StaticProject p").executeUpdate();
        em.createQuery("DELETE FROM Task t").executeUpdate();

        // 1. Create Static Project & Dynamic MedicalCare
        StaticProject staticProj = new StaticProject("Project Apollo", 1500000.0);
        em.persist(staticProj);

        DynamicEntity dynamicCare = careType.newDynamicEntity();
        dynamicCare.set("ssn", "FR-123456789");
        em.persist(dynamicCare);
        em.flush();

        // 2. Create Polymorphic Comments pointing to StaticProject and DynamicMedicalCare
        DynamicEntity comment1 = commentType.newDynamicEntity();
        comment1.set("content", "Milestone 1 completed for Apollo");
        comment1.set("owner", staticProj);

        DynamicEntity comment2 = commentType.newDynamicEntity();
        comment2.set("content", "Medical coverage validated");
        comment2.set("owner", dynamicCare);

        em.persist(comment1);
        em.persist(comment2);

        // 3. Create Polymorphic Tasks (Bug & Feature)
        DynamicEntity bug = taskType.newDynamicEntity();
        bug.set("title", "Fix memory leak in buffer");
        bug.set("taskType", "BUG");
        bug.set("severity", "CRITICAL");

        DynamicEntity feature = taskType.newDynamicEntity();
        feature.set("title", "Add OAuth2 authentication");
        feature.set("taskType", "FEATURE");
        feature.set("estimatedDays", 5);

        em.persist(bug);
        em.persist(feature);

        em.getTransaction().commit();
        em.close();

        serverSession.getIdentityMapAccessor().initializeAllIdentityMaps();
    }

    /**
     * Verifies polymorphic navigation from dynamic entity to static vs dynamic targets.
     */
    @Test
    public void testPolymorphicSemiDynamicAssociation() {
        EntityManager em = emf.createEntityManager();

        // 1. Retrieve comment pointing to StaticProject
        DynamicEntity c1 = (DynamicEntity) em.createQuery("SELECT c FROM PolymorphicComment c WHERE c.content LIKE '%Apollo%'")
                .getSingleResult();
        assertNotNull(c1);
        Object owner1 = c1.get("owner");
        assertNotNull("Owner should be loaded", owner1);
        assertTrue("Owner should be an instance of StaticProject", owner1 instanceof StaticProject);
        StaticProject proj = (StaticProject) owner1;
        assertEquals("Project Apollo", proj.getName());
        assertEquals(1500000.0, proj.getBudget(), 0.001);

        // 2. Retrieve comment pointing to DynamicMedicalCare
        DynamicEntity c2 = (DynamicEntity) em.createQuery("SELECT c FROM PolymorphicComment c WHERE c.content LIKE '%Medical%'")
                .getSingleResult();
        assertNotNull(c2);
        Object owner2 = c2.get("owner");
        assertNotNull("Owner should be loaded", owner2);
        assertTrue("Owner should be an instance of DynamicEntity (DynamicMedicalCare)", owner2 instanceof DynamicEntity);
        DynamicEntity care = (DynamicEntity) owner2;
        assertEquals("FR-123456789", care.get("ssn"));

        em.close();
    }

    /**
     * Verifies querying polymorphic dynamic tasks with filters.
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testPolymorphicTaskQuery() {
        EntityManager em = emf.createEntityManager();

        List<DynamicEntity> features = em.createQuery("SELECT t FROM Task t WHERE t.taskType = 'FEATURE'")
                .getResultList();

        assertEquals(1, features.size());
        DynamicEntity t1 = features.get(0);
        assertEquals("Add OAuth2 authentication", t1.get("title"));
        assertEquals(5, (int) t1.get("estimatedDays"));

        em.close();
    }

    /**
     * Verifies JPQL querying polymorphic tasks by type and severity.
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testSpecificTaskQuery() {
        EntityManager em = emf.createEntityManager();

        List<DynamicEntity> bugs = em.createQuery("SELECT t FROM Task t WHERE t.taskType = 'BUG' AND t.severity = 'CRITICAL'")
                .getResultList();
        assertEquals(1, bugs.size());
        assertEquals("Fix memory leak in buffer", bugs.get(0).get("title"));

        em.close();
    }
}
