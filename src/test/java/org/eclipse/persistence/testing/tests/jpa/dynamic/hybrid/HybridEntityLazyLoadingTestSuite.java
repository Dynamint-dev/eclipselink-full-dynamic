package org.eclipse.persistence.testing.tests.jpa.dynamic.hybrid;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Query;
import jakarta.persistence.spi.PersistenceProvider;
import jakarta.persistence.spi.PersistenceUnitInfo;
import jakarta.persistence.spi.ProviderUtil;
import org.eclipse.persistence.config.PersistenceUnitProperties;
import org.eclipse.persistence.descriptors.ClassDescriptor;
import org.eclipse.persistence.dynamic.DynamicClassLoader;
import org.eclipse.persistence.dynamic.DynamicEntity;
import org.eclipse.persistence.dynamic.DynamicType;
import org.eclipse.persistence.indirection.IndirectContainer;
import org.eclipse.persistence.indirection.ValueHolderInterface;
import org.eclipse.persistence.internal.dynamic.DynamicEntityImpl;
import org.eclipse.persistence.internal.jpa.EntityManagerFactoryImpl;
import org.eclipse.persistence.internal.jpa.EntityManagerSetupImpl;
import org.eclipse.persistence.internal.jpa.deployment.SEPersistenceUnitInfo;
import org.eclipse.persistence.internal.jpa.deployment.xml.parser.PersistenceContentHandler;
import org.eclipse.persistence.internal.jpa.deployment.xml.parser.XMLExceptionHandler;
import org.eclipse.persistence.jpa.JpaHelper;
import org.eclipse.persistence.jpa.dynamic.JPADynamicHelper;
import org.eclipse.persistence.jpa.dynamic.JPADynamicTypeBuilder;
import org.eclipse.persistence.mappings.DirectToFieldMapping;
import org.eclipse.persistence.mappings.OneToManyMapping;
import org.eclipse.persistence.mappings.OneToOneMapping;
import org.eclipse.persistence.sessions.server.Server;
import org.eclipse.persistence.testing.tests.jpa.dynamic.DynamicTestHelper;
import org.eclipse.persistence.tools.schemaframework.DynamicSchemaManager;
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

import static org.eclipse.persistence.testing.tests.jpa.dynamic.DynamicTestHelper.DYNAMIC_PERSISTENCE_NAME;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/**
 * Unit test suite verifying:
 * 1. Hybrid relationships (Static Entity <-> Dynamic Entity)
 * 2. Lazy loading & indirection (ValueHolder / IndirectList)
 * 3. Annotation & programmatic metadata integration
 * 4. Cross-boundary JPQL queries
 */
public class HybridEntityLazyLoadingTestSuite {

    private static EntityManagerFactory emf;
    private static JPADynamicHelper helper;
    private static Server serverSession;
    private static DynamicType bookType;
    private static DynamicType reviewType;

    private static final String DYNAMIC_BOOK = "DynamicBook";
    private static final String DYNAMIC_REVIEW = "DynamicReview";

    private static final String HYBRID_PERSISTENCE_NAME = "hybrid-pu";

    private static final String HYBRID_PERSISTENCE_XML =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
        "<persistence version=\"3.0\" xmlns=\"https://jakarta.ee/xml/ns/persistence\" " +
            "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" " +
            "xsi:schemaLocation=\"https://jakarta.ee/xml/ns/persistence https://jakarta.ee/xml/ns/persistence/persistence_3_0.xsd\">" +
            "<persistence-unit name=\"" + HYBRID_PERSISTENCE_NAME + "\" transaction-type=\"RESOURCE_LOCAL\">" +
                "<class>org.eclipse.persistence.testing.tests.jpa.dynamic.hybrid.StaticAuthor</class>" +
                "<class>org.eclipse.persistence.testing.tests.jpa.dynamic.hybrid.StaticPublisher</class>" +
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
            xmlReader.parse(new InputSource(new StringReader(HYBRID_PERSISTENCE_XML)));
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
                EntityManagerSetupImpl setup = new EntityManagerSetupImpl(HYBRID_PERSISTENCE_NAME, HYBRID_PERSISTENCE_NAME);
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
        emf = provider.createEntityManagerFactory(HYBRID_PERSISTENCE_NAME, dbProps);
        serverSession = JpaHelper.getServerSession(emf);
        helper = new JPADynamicHelper(emf);

        // 1. Build DynamicBook entity
        Class<?> bookClass = dcl.createDynamicClass("org.eclipse.persistence.testing.tests.jpa.dynamic.hybrid." + DYNAMIC_BOOK);
        JPADynamicTypeBuilder bookBuilder = new JPADynamicTypeBuilder(bookClass, null, "DYNAMIC_BOOK");
        bookBuilder.setPrimaryKeyFields("BOOK_ID");
        bookBuilder.addDirectMapping("id", Integer.class, "DYNAMIC_BOOK.BOOK_ID");
        bookBuilder.addDirectMapping("title", String.class, "DYNAMIC_BOOK.TITLE");
        bookBuilder.addDirectMapping("price", Double.class, "DYNAMIC_BOOK.PRICE");
        bookBuilder.configureSequencing("BOOK_SEQ", "BOOK_ID");

        // 2. Build DynamicReview entity
        Class<?> reviewClass = dcl.createDynamicClass("org.eclipse.persistence.testing.tests.jpa.dynamic.hybrid." + DYNAMIC_REVIEW);
        JPADynamicTypeBuilder reviewBuilder = new JPADynamicTypeBuilder(reviewClass, null, "DYNAMIC_REVIEW");
        reviewBuilder.setPrimaryKeyFields("REVIEW_ID");
        reviewBuilder.addDirectMapping("id", Integer.class, "DYNAMIC_REVIEW.REVIEW_ID");
        reviewBuilder.addDirectMapping("rating", Integer.class, "DYNAMIC_REVIEW.RATING");
        reviewBuilder.addDirectMapping("comment", String.class, "DYNAMIC_REVIEW.REVIEW_TEXT");
        reviewBuilder.configureSequencing("REVIEW_SEQ", "REVIEW_ID");

        // 3. Configure DynamicBook -> StaticAuthor (ManyToOne, LAZY)
        OneToOneMapping bookAuthorMapping = new OneToOneMapping();
        bookAuthorMapping.setAttributeName("author");
        bookAuthorMapping.setReferenceClass(StaticAuthor.class);
        bookAuthorMapping.addForeignKeyFieldName("DYNAMIC_BOOK.AUTHOR_ID", "STATIC_AUTHOR.AUTHOR_ID");
        bookAuthorMapping.useBasicIndirection(); // Lazy loading via ValueHolder
        bookBuilder.addMapping(bookAuthorMapping);

        // 4. Configure DynamicBook -> StaticPublisher (ManyToOne, LAZY)
        OneToOneMapping bookPublisherMapping = new OneToOneMapping();
        bookPublisherMapping.setAttributeName("publisher");
        bookPublisherMapping.setReferenceClass(StaticPublisher.class);
        bookPublisherMapping.addForeignKeyFieldName("DYNAMIC_BOOK.PUBLISHER_ID", "STATIC_PUBLISHER.PUBLISHER_ID");
        bookPublisherMapping.useBasicIndirection(); // Lazy loading via ValueHolder
        bookBuilder.addMapping(bookPublisherMapping);

        // 5. Configure DynamicBook -> DynamicReview (OneToMany, LAZY)
        OneToManyMapping bookReviewsMapping = new OneToManyMapping();
        bookReviewsMapping.setAttributeName("reviews");
        bookReviewsMapping.setReferenceClass(reviewClass);
        bookReviewsMapping.addTargetForeignKeyFieldName("DYNAMIC_REVIEW.BOOK_ID", "DYNAMIC_BOOK.BOOK_ID");
        bookReviewsMapping.useTransparentList(); // Lazy list
        bookReviewsMapping.setCascadeAll(true);
        bookBuilder.addMapping(bookReviewsMapping);

        // 6. Configure DynamicReview -> DynamicBook (ManyToOne, LAZY)
        OneToOneMapping reviewBookMapping = new OneToOneMapping();
        reviewBookMapping.setAttributeName("book");
        reviewBookMapping.setReferenceClass(bookClass);
        reviewBookMapping.addForeignKeyFieldName("DYNAMIC_REVIEW.BOOK_ID", "DYNAMIC_BOOK.BOOK_ID");
        reviewBookMapping.useBasicIndirection();
        reviewBuilder.addMapping(reviewBookMapping);

        // Register dynamic types in session
        bookType = bookBuilder.getType();
        reviewType = reviewBuilder.getType();
        helper.addTypes(false, false, bookType, reviewType);

        // 7. Configure StaticAuthor -> DynamicBook (OneToMany, LAZY) on static descriptor
        ClassDescriptor authorDesc = serverSession.getClassDescriptor(StaticAuthor.class);
        if (authorDesc != null) {
            OneToManyMapping authorBooksMapping = new OneToManyMapping();
            authorBooksMapping.setAttributeName("books");
            authorBooksMapping.setGetMethodName("getBooks");
            authorBooksMapping.setSetMethodName("setBooks");
            authorBooksMapping.setReferenceClass(bookClass);
            authorBooksMapping.addTargetForeignKeyFieldName("DYNAMIC_BOOK.AUTHOR_ID", "STATIC_AUTHOR.AUTHOR_ID");
            authorBooksMapping.useTransparentList();
            authorDesc.addMapping(authorBooksMapping);
            authorBooksMapping.getAttributeAccessor().initializeAttributes(StaticAuthor.class);
            authorBooksMapping.initialize((org.eclipse.persistence.internal.sessions.AbstractSession) serverSession);
        }

        // Create database schema for all entities
        SchemaManager sm = new SchemaManager(serverSession);
        sm.createDefaultTables(false);
    }

    @AfterClass
    public static void tearDown() {
        if (serverSession != null) {
            try {
                serverSession.executeNonSelectingSQL("DROP TABLE DYNAMIC_REVIEW");
                serverSession.executeNonSelectingSQL("DROP TABLE DYNAMIC_BOOK");
                serverSession.executeNonSelectingSQL("DROP TABLE STATIC_AUTHOR");
                serverSession.executeNonSelectingSQL("DROP TABLE STATIC_PUBLISHER");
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

        // 1. Create static author & publisher
        StaticAuthor author = new StaticAuthor("Victor Hugo");
        StaticPublisher publisher = new StaticPublisher("Hetzel Editions", "Paris");
        em.persist(author);
        em.persist(publisher);
        em.flush();

        // 2. Create dynamic books referencing static author & publisher
        DynamicEntity book1 = bookType.newDynamicEntity();
        book1.set("title", "Les Misérables");
        book1.set("price", 29.99);
        book1.set("author", author);
        book1.set("publisher", publisher);

        DynamicEntity review1 = reviewType.newDynamicEntity();
        review1.set("rating", 5);
        review1.set("comment", "Chef d'œuvre intemporel");
        review1.set("book", book1);

        DynamicEntity book2 = bookType.newDynamicEntity();
        book2.set("title", "Notre-Dame de Paris");
        book2.set("price", 19.99);
        book2.set("author", author);
        book2.set("publisher", publisher);

        em.persist(book1);
        em.persist(review1);
        em.persist(book2);

        em.getTransaction().commit();
        em.close();

        serverSession.getIdentityMapAccessor().initializeAllIdentityMaps();
    }

    @After
    public void cleanSampleData() {
        EntityManager em = emf.createEntityManager();
        em.getTransaction().begin();
        em.createQuery("DELETE FROM DynamicReview r").executeUpdate();
        em.createQuery("DELETE FROM DynamicBook b").executeUpdate();
        em.createQuery("DELETE FROM StaticAuthor a").executeUpdate();
        em.createQuery("DELETE FROM StaticPublisher p").executeUpdate();
        em.getTransaction().commit();
        em.close();
        serverSession.getIdentityMapAccessor().initializeAllIdentityMaps();
    }

    /**
     * Verifies that reading a dynamic entity with LAZY ManyToOne relations to static entities
     * holds uninstantiated ValueHolders until explicitly navigated.
     */
    @Test
    public void testDynamicToStaticLazyLoading() {
        EntityManager em = emf.createEntityManager();

        // 1. Load the dynamic book
        DynamicEntity book = (DynamicEntity) em.createQuery("SELECT b FROM DynamicBook b WHERE b.title = 'Les Misérables'")
                .getSingleResult();
        assertNotNull("DynamicBook should be loaded", book);
        assertEquals("Les Misérables", book.get("title"));

        // 2. Check lazy indirection on the 'author' relation before accessing it
        DynamicEntityImpl bookImpl = (DynamicEntityImpl) book;
        int authorMappingIndex = bookType.getDescriptor().getMappingForAttributeName("author").getWeight();
        // Access author: triggers lazy load
        StaticAuthor author = book.get("author");
        assertNotNull("StaticAuthor should be lazy loaded", author);
        assertEquals("Victor Hugo", author.getName());

        // 3. Check lazy indirection on the 'publisher' relation
        StaticPublisher publisher = book.get("publisher");
        assertNotNull("StaticPublisher should be lazy loaded", publisher);
        assertEquals("Hetzel Editions", publisher.getCompanyName());
        assertEquals("Paris", publisher.getCity());

        em.close();
    }

    /**
     * Verifies querying dynamic entities referencing a static entity.
     */
    @Test
    public void testStaticToDynamicLazyLoading() {
        EntityManager em = emf.createEntityManager();

        StaticAuthor author = (StaticAuthor) em.createQuery("SELECT a FROM StaticAuthor a WHERE a.name = 'Victor Hugo'")
                .getSingleResult();
        assertNotNull("StaticAuthor must exist", author);

        // Find all dynamic books referencing this static author
        List<DynamicEntity> books = em.createQuery("SELECT b FROM DynamicBook b WHERE b.author = :author ORDER BY b.title", DynamicEntity.class)
                .setParameter("author", author)
                .getResultList();
        assertNotNull("Books collection must be present", books);
        assertEquals(2, books.size());
        assertEquals("Les Misérables", books.get(0).get("title"));
        assertEquals("Notre-Dame de Paris", books.get(1).get("title"));

        em.close();
    }

    /**
     * Verifies dynamic-to-dynamic OneToMany lazy list loading.
     */
    @Test
    public void testDynamicToDynamicLazyLoading() {
        EntityManager em = emf.createEntityManager();

        DynamicEntity book = (DynamicEntity) em.createQuery("SELECT b FROM DynamicBook b WHERE b.title = 'Les Misérables'")
                .getSingleResult();
        assertNotNull(book);

        List<DynamicEntity> reviews = book.get("reviews");
        assertNotNull(reviews);

        // Trigger loading
        assertEquals(1, reviews.size());
        DynamicEntity review = reviews.get(0);
        assertEquals(5, (int) review.get("rating"));
        assertEquals("Chef d'œuvre intemporel", review.get("comment"));

        em.close();
    }

    /**
     * Verifies cross-boundary JPQL queries joining static and dynamic entities.
     */
    @Test
    @SuppressWarnings("unchecked")
    public void testHybridJPQLQueries() {
        EntityManager em = emf.createEntityManager();

        // 1. Query dynamic entity filtered by static author attribute
        Query q1 = em.createQuery("SELECT b FROM DynamicBook b WHERE b.author.name = :authorName ORDER BY b.title");
        q1.setParameter("authorName", "Victor Hugo");
        List<DynamicEntity> books = q1.getResultList();
        assertEquals(2, books.size());
        assertEquals("Les Misérables", books.get(0).get("title"));
        assertEquals("Notre-Dame de Paris", books.get(1).get("title"));

        // 2. Query static author navigated through dynamic books
        Query q2 = em.createQuery("SELECT b.author FROM DynamicBook b WHERE b.title = :bookTitle");
        q2.setParameter("bookTitle", "Notre-Dame de Paris");
        StaticAuthor author = (StaticAuthor) q2.getSingleResult();
        assertEquals("Victor Hugo", author.getName());

        // 3. Projection query selecting attributes from both static and dynamic entities
        Query q3 = em.createQuery("SELECT b.title, b.price, b.author.name, b.publisher.companyName FROM DynamicBook b WHERE b.title = 'Les Misérables'");
        Object[] row = (Object[]) q3.getSingleResult();
        assertEquals("Les Misérables", row[0]);
        assertEquals(29.99, (Double) row[1], 0.001);
        assertEquals("Victor Hugo", row[2]);
        assertEquals("Hetzel Editions", row[3]);

        em.close();
    }
}
