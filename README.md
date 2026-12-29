# eclipselink-full-dynamic

**`eclipselink-full-dynamic`** is a standalone, production-ready extension and distribution of **EclipseLink 5.0.2 (Jakarta Persistence 3.2)** designed for **fully dynamic and hybrid (static & dynamic) JPA data modeling**.

It enables applications to define, query, persist, and mutate relational entities entirely at runtime without requiring pre-compiled Java classes or static `.class` bytecode artifacts on disk, while offering full interoperability with traditional static JPA entities.

---

## 🌟 What This Library Brings

Standard JPA implementations typically require statically compiled `@Entity` classes available on the classpath before the `EntityManagerFactory` boots. `eclipselink-full-dynamic` unlocks modern, dynamic persistence architectures:

1. **Pure Dynamic Entities**:
   - Create new entity types and properties on the fly using `JPADynamicTypeBuilder` and `DynamicClassLoader`.
   - Access and mutate attributes flexibly via `DynamicEntity.get("propertyName")` and `DynamicEntity.set("propertyName", value)`.
   - Persist, update, delete, and query dynamic instances using standard JPA `EntityManager` operations.

2. **Hybrid Domain Models (Static ↔ Dynamic Interoperability)**:
   - Mix standard compile-time Java entity classes (`@Entity`, `@Table`, `@Id`) with dynamic entities created at runtime.
   - Establish unidirectional or bidirectional relationships (`@ManyToOne`, `@OneToMany`, `@ManyToMany`) between static POJOs and dynamic entities.

3. **Advanced Lazy Loading & Indirection**:
   - Transparent indirection (`ValueHolderInterface`) for lazy single-valued relationships across dynamic-to-static and dynamic-to-dynamic entities.
   - Collection indirection via `IndirectList` / `IndirectContainer`, fetching relational data from the database only when the collection is actually accessed.

4. **Virtual XML Mapping (`<access>VIRTUAL</access>`)**:
   - Define dynamic entities, relationships, primary keys, and sequence generators declaratively in standard `eclipselink-orm.xml` or custom XML mapping files.

5. **Type-Safe JPA Criteria API & JPQL Queries**:
   - Full support for `CriteriaBuilder`, `CriteriaQuery`, `Root`, `Join`, `Tuple` projections, aggregations (`COUNT`, `AVG`, `SUM`, `MIN`, `MAX`), `GROUP BY`, `HAVING`, and parameterized filters on dynamic types.

6. **Semi-Dynamic Polymorphic Associations**:
   - Polymorphic relationships using `VariableOneToOneMapping` targeting shared interfaces (such as `DynamicEntity`).
   - Dynamically resolve references to either static JPA classes or dynamic entities using `(OWNER_TYPE, OWNER_ID)` discriminator pairs.

7. **Runtime Performance & Weaving Optimizations**:
   - Built-in bytecode weaving patches ensuring `DynamicEntityImpl` objects maintain proper identity, change tracking, and relationship caching without classloader conflicts.

8. **Commit Robustness**:
   - A change set without an id yet no longer fails the commit in the write-lock diagnostics (backport of eclipse-ee4j/eclipselink#2943).
   - The database transaction is rolled back even when releasing the write locks fails, so no connection returns to the pool idle in transaction.

9. **Optional Canonical Metamodel Lookup**:
   - Applications that generate no canonical metamodel classes (`Entity_`) can skip their costly class loader lookup with `-Declipselink-full-dynamic.canonical-metamodel=false`. The lookup stays enabled by default.

---

## 📦 Project Structure

```
eclipselink-full-dynamic/
├── pom.xml                                  # Standalone Maven POM (org.eclipselink-full-dynamic:5.0.2.1)
├── src/
│   ├── main/java/org/eclipse/persistence/   # Core patched EclipseLink sources (19 classes)
│   │   ├── config/                          # PersistenceUnitProperties
│   │   ├── descriptors/                     # ClassDescriptor, InheritancePolicy
│   │   ├── dynamic/                         # DynamicClassWriter, DynamicTypeBuilder
│   │   ├── internal/dynamic/                # DynamicEntityImpl, DynamicTypeImpl, PropertiesPolicy
│   │   ├── internal/helper/                 # WriteLockManager
│   │   ├── internal/sessions/               # UnitOfWorkImpl
│   │   ├── internal/jpa/                    # EntityManagerSetupImpl, MetadataProcessor, ClassWeaver
│   │   ├── jpa/dynamic/                     # DynamicIdentityPolicy
│   │   ├── mappings/converters/             # EnumTypeConverter
│   │   └── tools/schemaframework/           # SchemaManager
│   └── test/
│       ├── resources/META-INF/
│       │   ├── dynamic-orm.xml              # XML mapping for virtual and hybrid entities
│       │   └── criteria-orm.xml             # XML mapping for Criteria API dynamic test suite
│       └── java/org/eclipse/persistence/testing/tests/jpa/dynamic/
│           ├── DynamicTestHelper.java       # Test EMF manager (in-memory H2 database)
│           ├── DynamicEmployeeEntityComparator.java
│           ├── QuerySQLTracker.java         # SQL statement tracker & execution counter
│           ├── AllTests.java                # Global dynamic test suite (excludes patch/)
│           ├── simple/                      # Fundamental dynamic tests (CRUD, composite keys, JPQL)
│           │   ├── SimpleTypeTestSuite.java
│           │   ├── SimpleTypeCompositeKeyTestSuite.java
│           │   ├── SimpleQueryTestSuite.java
│           │   ├── mappings/                # 1:1, 1:N, N:N, Aggregate objects, Multi-Table mappings
│           │   └── sequencing/              # Default, Table, and UnaryTable dynamic sequencing
│           ├── employee/                    # Complex dynamic Employee system (queries, updates, merge)
│           │   ├── DynamicEmployeeSystem.java
│           │   ├── EmployeeQueriesTestSuite.java
│           │   ├── EmployeeUpdateTestSuite.java
│           │   ├── EmployeeSparseMergeTestSuite.java
│           │   └── MappingConfigTestSuite.java
│           ├── hybrid/                      # Hybrid Static / Dynamic entities & Lazy Loading
│           │   ├── StaticAuthor.java        # Standard JPA annotated static entity
│           │   ├── StaticPublisher.java     # Standard JPA annotated static entity
│           │   └── HybridEntityLazyLoadingTestSuite.java
│           ├── xml/                         # Virtual XML dynamic entity persistence
│           │   ├── XmlStaticCompany.java    # Static entity declared in ORM XML
│           │   └── XmlDynamicPersistenceTestSuite.java
│           ├── criteria/                    # JPA Criteria API on Dynamic Metamodels
│           │   └── DynamicCriteriaTestSuite.java
│           ├── polymorphic/                 # Semi-dynamic Polymorphic relationships
│           │   ├── StaticProject.java       # Static entity implementing DynamicEntity
│           │   └── PolymorphicSemiDynamicTestSuite.java
│           └── patch/                       # Regression tests of the commit and metamodel patches
```

---

## 🚀 Quick Start & Usage Examples

### 1. Defining Dynamic Entities Programmatically

```java
DynamicClassLoader dcl = helper.getDynamicClassLoader();

// 1. Create dynamic classes
Class<?> deptClass = dcl.createDynamicClass("model.Department");
Class<?> empClass = dcl.createDynamicClass("model.Employee");

// 2. Build Department type
JPADynamicTypeBuilder deptBuilder = new JPADynamicTypeBuilder(deptClass, null, "DEPT");
deptBuilder.setPrimaryKeyFields("DEPT_ID");
deptBuilder.addDirectMapping("id", int.class, "DEPT.DEPT_ID");
deptBuilder.addDirectMapping("name", String.class, "DEPT.NAME");
deptBuilder.configureSequencing("DEPT_SEQ", "DEPT_ID");

// 3. Build Employee type with lazy Many-to-One relationship
JPADynamicTypeBuilder empBuilder = new JPADynamicTypeBuilder(empClass, null, "EMP");
empBuilder.setPrimaryKeyFields("EMP_ID");
empBuilder.addDirectMapping("id", int.class, "EMP.EMP_ID");
empBuilder.addDirectMapping("name", String.class, "EMP.NAME");
empBuilder.addDirectMapping("salary", double.class, "EMP.SALARY");
empBuilder.addOneToOneMapping("department", deptBuilder.getType(), "DEPT_ID");

// 4. Register types with the persistence context
helper.addTypes(true, true, deptBuilder.getType(), empBuilder.getType());
```

---

### 2. Creating, Persisting & Querying Dynamic Entities

```java
EntityManager em = emf.createEntityManager();
em.getTransaction().begin();

DynamicEntity itDept = helper.getType("Department").newDynamicEntity();
itDept.set("name", "Engineering");
em.persist(itDept);

DynamicEntity alice = helper.getType("Employee").newDynamicEntity();
alice.set("name", "Alice");
alice.set("salary", 95000.0);
alice.set("department", itDept);
em.persist(alice);

em.getTransaction().commit();

// Standard JPQL queries work seamlessly on dynamic entity aliases:
List<DynamicEntity> engineers = em.createQuery(
    "SELECT e FROM Employee e WHERE e.department.name = :dept AND e.salary >= :minSalary",
    DynamicEntity.class
)
.setParameter("dept", "Engineering")
.setParameter("minSalary", 80000.0)
.getResultList();

for (DynamicEntity emp : engineers) {
    System.out.println(emp.get("name") + " -> " + emp.get("salary"));
}
em.close();
```

---

### 3. JPA Criteria API with Dynamic Entities

```java
EntityManager em = emf.createEntityManager();
CriteriaBuilder cb = em.getCriteriaBuilder();

Class<?> empClass = helper.getType("Employee").getJavaClass();
CriteriaQuery<Tuple> cq = cb.createTupleQuery();
Root<?> root = cq.from(empClass);
Join<?, ?> deptJoin = root.join("department");

cq.multiselect(
    root.get("name").alias("empName"),
    root.get("salary").alias("empSalary"),
    deptJoin.get("name").alias("deptName")
);
cq.where(cb.greaterThanOrEqualTo(root.get("salary"), 60000.0));

List<Tuple> results = em.createQuery(cq).getResultList();
for (Tuple tuple : results) {
    String name = (String) tuple.get("empName");
    Double salary = (Double) tuple.get("empSalary");
    String dept = (String) tuple.get("deptName");
}
em.close();
```

---

### 4. Semi-Dynamic Polymorphic Associations (`VariableOneToOneMapping`)

```java
// VariableOneToOneMapping points polymorphically to either a Static Entity or a Dynamic Entity
VariableOneToOneMapping voto = new VariableOneToOneMapping();
voto.setAttributeName("owner");
voto.setReferenceClass(DynamicEntity.class);
voto.setTypeFieldName("POLY_COMMENT.OWNER_TYPE");
voto.addForeignQueryKeyName("POLY_COMMENT.OWNER_ID", "id");
voto.addClassIndicator(StaticProject.class, "StaticProject");
voto.addClassIndicator(dynamicCareClass, "DynamicMedicalCare");
voto.useBasicIndirection();

commentBuilder.addMapping(voto);
```

---

## 🛠️ Build and Test

### Prerequisites
- Java 17+
- Apache Maven 3.8+

### Run the full unit test suite (192 tests):
```bash
mvn test
```

### Build the shaded release JAR & unzip sources for inspection:
```bash
mvn clean package
```

The output artifacts will be created in `target/`:
- `target/eclipselink-full-dynamic-5.0.2.jar` (standalone shaded Uber-JAR)
- `target/eclipselink-full-dynamic-5.0.2-sources.jar` (shaded sources)
- `target/sources-eclipselink-full-dynamic/` (unpacked source directory for IDE / analysis)

---

## 📄 License & Notices

This project is a derivative work of EclipseLink and is dual-licensed under:
* **[Eclipse Public License - v 2.0 (EPL-2.0)](LICENSE.md#1-eclipse-public-license---v-20)**
* **[Eclipse Distribution License - v 1.0 (EDL-1.0 / BSD-3-Clause)](LICENSE.md#2-eclipse-distribution-license---v-10-bsd-3-clause)**

`SPDX-License-Identifier: EPL-2.0 OR BSD-3-Clause`

For full copyright notices, modification disclosures, and third-party software attribution, see [`NOTICE.md`](NOTICE.md).
