package org.eclipse.persistence.testing.tests.jpa.dynamic.criteria;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.ParameterExpression;
import jakarta.persistence.criteria.Predicate;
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

/**
 * Test suite validating the full capabilities of the JPA Criteria API
 * when executed against Dynamic Entities and Dynamic Metamodels:
 * - Dynamic Criteria queries (Select, Where, Predicates)
 * - Dynamic Joins (OneToOne, ManyToOne, OneToMany)
 * - Projections & Tuples
 * - Group by, Aggregate functions (COUNT, AVG)
 * - Parameterized Criteria queries
 * - Range and ordering filters on dynamic entities
 */
public class DynamicCriteriaTestSuite {

    private static EntityManagerFactory emf;
    private static JPADynamicHelper helper;
    private static Server serverSession;
    private static DynamicType deptType;
    private static DynamicType empType;
    private static DynamicType projectType;

    private static final String CRIT_PU_NAME = "crit-dynamic-pu";

    private static final String PU_XML =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
        "<persistence version=\"3.0\" xmlns=\"https://jakarta.ee/xml/ns/persistence\" " +
            "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" " +
            "xsi:schemaLocation=\"https://jakarta.ee/xml/ns/persistence https://jakarta.ee/xml/ns/persistence/persistence_3_0.xsd\">" +
            "<persistence-unit name=\"" + CRIT_PU_NAME + "\" transaction-type=\"RESOURCE_LOCAL\">" +
                "<mapping-file>META-INF/criteria-orm.xml</mapping-file>" +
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
    @SuppressWarnings({"rawtypes", "unchecked"})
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
            public EntityManagerFactory createEntityManagerFactory(String emName, Map map) {
                EntityManagerSetupImpl setup = new EntityManagerSetupImpl(CRIT_PU_NAME, CRIT_PU_NAME);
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
        emf = provider.createEntityManagerFactory(CRIT_PU_NAME, dbProps);

        serverSession = JpaHelper.getServerSession(emf);
        helper = new JPADynamicHelper(emf);

        deptType = helper.getType("Department");
        empType = helper.getType("Employee");
        projectType = helper.getType("Project");

        SchemaManager sm = new SchemaManager(serverSession);
        sm.createDefaultTables(false);
    }

    @AfterClass
    public static void tearDown() {
        if (serverSession != null) {
            try {
                serverSession.executeNonSelectingSQL("DROP TABLE CRIT_PROJECT");
                serverSession.executeNonSelectingSQL("DROP TABLE CRIT_EMP");
                serverSession.executeNonSelectingSQL("DROP TABLE CRIT_DEPT");
            } catch (Exception ignored) {}
        }
        if (emf != null) {
            emf.close();
            emf = null;
        }
    }

    @Before
    public void populateSampleData() {
        EntityManager em = emf.createEntityManager();
        em.getTransaction().begin();
        em.createQuery("DELETE FROM Project").executeUpdate();
        em.createQuery("DELETE FROM Employee").executeUpdate();
        em.createQuery("DELETE FROM Department").executeUpdate();

        // Create Departments
        DynamicEntity deptIT = deptType.newDynamicEntity();
        deptIT.set("name", "Information Technology");
        DynamicEntity deptHR = deptType.newDynamicEntity();
        deptHR.set("name", "Human Resources");

        em.persist(deptIT);
        em.persist(deptHR);
        em.flush();

        // Create Employees
        DynamicEntity emp1 = empType.newDynamicEntity();
        emp1.set("name", "Alice");
        emp1.set("gender", "Female");
        emp1.set("salary", 85000.0);
        emp1.set("department", deptIT);

        DynamicEntity emp2 = empType.newDynamicEntity();
        emp2.set("name", "Bob");
        emp2.set("gender", "Male");
        emp2.set("salary", 65000.0);
        emp2.set("department", deptIT);

        DynamicEntity emp3 = empType.newDynamicEntity();
        emp3.set("name", "Claire");
        emp3.set("gender", "Female");
        emp3.set("salary", 55000.0);
        emp3.set("department", deptHR);

        DynamicEntity emp4 = empType.newDynamicEntity();
        emp4.set("name", "David");
        emp4.set("gender", "Male");
        emp4.set("salary", 45000.0);
        emp4.set("department", deptHR);

        em.persist(emp1);
        em.persist(emp2);
        em.persist(emp3);
        em.persist(emp4);

        // Create Projects
        DynamicEntity p1 = projectType.newDynamicEntity();
        p1.set("name", "Mobile Redesign");
        p1.set("budget", 80000.0);

        DynamicEntity p2 = projectType.newDynamicEntity();
        p2.set("name", "Cloud Migration");
        p2.set("budget", 500000.0);

        em.persist(p1);
        em.persist(p2);

        em.getTransaction().commit();
        em.close();

        serverSession.getIdentityMapAccessor().initializeAllIdentityMaps();
    }

    /**
     * Tests basic Criteria SELECT and WHERE predicates on dynamic entity attributes.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void testBasicCriteriaSelectAndFilter() {
        EntityManager em = emf.createEntityManager();
        CriteriaBuilder cb = em.getCriteriaBuilder();

        Class empClass = empType.getJavaClass();
        CriteriaQuery cq = cb.createQuery(empClass);
        Root root = cq.from(empClass);

        // Filter: salary >= 60000 AND gender = 'Female'
        Predicate salaryPred = cb.greaterThanOrEqualTo(root.get("salary"), 60000.0);
        Predicate genderPred = cb.equal(root.get("gender"), "Female");
        cq.select(root).where(cb.and(salaryPred, genderPred));

        TypedQuery query = em.createQuery(cq);
        List<DynamicEntity> results = query.getResultList();

        assertEquals(1, results.size());
        assertEquals("Alice", results.get(0).get("name"));
        assertEquals(85000.0, (Double) results.get(0).get("salary"), 0.001);

        em.close();
    }

    /**
     * Tests Criteria JOIN between two dynamic entities.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void testCriteriaJoin() {
        EntityManager em = emf.createEntityManager();
        CriteriaBuilder cb = em.getCriteriaBuilder();

        Class empClass = empType.getJavaClass();
        CriteriaQuery cq = cb.createQuery(empClass);
        Root root = cq.from(empClass);

        Join deptJoin = root.join("department");
        cq.select(root).where(cb.equal(deptJoin.get("name"), "Information Technology"))
                .orderBy(cb.asc(root.get("name")));

        TypedQuery query = em.createQuery(cq);
        List<DynamicEntity> results = query.getResultList();

        assertEquals(2, results.size());
        assertEquals("Alice", results.get(0).get("name"));
        assertEquals("Bob", results.get(1).get("name"));

        em.close();
    }

    /**
     * Tests Criteria Tuple / Multi-select projections on dynamic attributes.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void testCriteriaTupleProjection() {
        EntityManager em = emf.createEntityManager();
        CriteriaBuilder cb = em.getCriteriaBuilder();

        Class empClass = empType.getJavaClass();
        CriteriaQuery<Tuple> cq = cb.createTupleQuery();
        Root root = cq.from(empClass);
        Join deptJoin = root.join("department");

        cq.multiselect(
                root.get("name").alias("empName"),
                root.get("salary").alias("empSalary"),
                deptJoin.get("name").alias("deptName")
        );
        cq.where(cb.equal(root.get("name"), "Alice"));

        Tuple tuple = em.createQuery(cq).getSingleResult();
        assertNotNull(tuple);
        assertEquals("Alice", tuple.get("empName"));
        assertEquals(85000.0, (Double) tuple.get("empSalary"), 0.001);
        assertEquals("Information Technology", tuple.get("deptName"));

        em.close();
    }

    /**
     * Tests Criteria Aggregations (COUNT, AVG, GROUP BY) on dynamic entities.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void testCriteriaAggregations() {
        EntityManager em = emf.createEntityManager();
        CriteriaBuilder cb = em.getCriteriaBuilder();

        Class empClass = empType.getJavaClass();
        CriteriaQuery<Object[]> cq = cb.createQuery(Object[].class);
        Root root = cq.from(empClass);
        Join deptJoin = root.join("department");

        cq.multiselect(
                deptJoin.get("name"),
                cb.count(root),
                cb.avg(root.get("salary"))
        );
        cq.groupBy(deptJoin.get("name"));
        cq.orderBy(cb.asc(deptJoin.get("name")));

        List<Object[]> results = em.createQuery(cq).getResultList();
        assertEquals(2, results.size());

        // Human Resources: 2 emps, avg = (55000 + 45000) / 2 = 50000.0
        Object[] hrRow = results.get(0);
        assertEquals("Human Resources", hrRow[0]);
        assertEquals(2L, hrRow[1]);
        assertEquals(50000.0, (Double) hrRow[2], 0.001);

        // Information Technology: 2 emps, avg = (85000 + 65000) / 2 = 75000.0
        Object[] itRow = results.get(1);
        assertEquals("Information Technology", itRow[0]);
        assertEquals(2L, itRow[1]);
        assertEquals(75000.0, (Double) itRow[2], 0.001);

        em.close();
    }

    /**
     * Tests Criteria query using ParameterExpression on dynamic attributes.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void testCriteriaParameterExpression() {
        EntityManager em = emf.createEntityManager();
        CriteriaBuilder cb = em.getCriteriaBuilder();

        Class empClass = empType.getJavaClass();
        CriteriaQuery cq = cb.createQuery(empClass);
        Root root = cq.from(empClass);

        ParameterExpression<Double> minSalaryParam = cb.parameter(Double.class, "minSalary");
        cq.select(root).where(cb.greaterThan(root.get("salary"), minSalaryParam));

        TypedQuery query = em.createQuery(cq);
        query.setParameter("minSalary", 60000.0);
        List<DynamicEntity> results = query.getResultList();

        assertEquals(2, results.size());

        em.close();
    }

    /**
     * Tests Criteria query with range and order by on dynamic entity.
     */
    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    public void testDynamicCriteriaRangeFilter() {
        EntityManager em = emf.createEntityManager();
        CriteriaBuilder cb = em.getCriteriaBuilder();

        Class projClass = projectType.getJavaClass();
        CriteriaQuery cq = cb.createQuery(projClass);
        Root root = cq.from(projClass);

        cq.select(root).where(cb.between(root.get("budget"), 50000.0, 100000.0))
                .orderBy(cb.asc(root.get("name")));

        TypedQuery query = em.createQuery(cq);
        List<DynamicEntity> projects = query.getResultList();

        assertEquals(1, projects.size());
        DynamicEntity p1 = projects.get(0);
        assertEquals("Mobile Redesign", p1.get("name"));
        assertEquals(80000.0, (Double) p1.get("budget"), 0.001);

        em.close();
    }
}
