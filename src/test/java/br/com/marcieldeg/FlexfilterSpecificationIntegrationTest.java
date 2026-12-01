package br.com.marcieldeg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class FlexfilterSpecificationIntegrationTest {

	private static SessionFactory sessionFactory;
	private static Person alice;
	private static Person bob;
	private static Person carol;

	@BeforeAll
	static void setUp() {
		final Configuration configuration = new Configuration();
		configuration.setProperty("hibernate.connection.driver_class", "org.h2.Driver");
		configuration.setProperty("hibernate.connection.url",
				"jdbc:h2:mem:flexfilter_it;DB_CLOSE_DELAY=-1");
		configuration.setProperty("hibernate.connection.username", "sa");
		configuration.setProperty("hibernate.connection.password", "");
		configuration.setProperty("hibernate.dialect", "org.hibernate.dialect.H2Dialect");
		configuration.setProperty("hibernate.hbm2ddl.auto", "create-drop");
		configuration.setProperty("hibernate.show_sql", "false");
		configuration.addAnnotatedClass(Person.class);

		sessionFactory = configuration.buildSessionFactory();

		alice = new Person(UUID.randomUUID(), "Alice", 30, true, 9.5, new BigDecimal("5000.00"),
				LocalDate.of(1990, 1, 1), LocalDateTime.of(2024, 1, 1, 10, 0), Status.ACTIVE, "100% real");
		bob = new Person(UUID.randomUUID(), "Bob", 40, false, 7.0, new BigDecimal("7000.00"),
				LocalDate.of(1980, 6, 15), LocalDateTime.of(2023, 6, 15, 12, 30), Status.INACTIVE, null);
		carol = new Person(UUID.randomUUID(), "Carol", 25, true, 8.0, new BigDecimal("6000.00"),
				LocalDate.of(1995, 12, 31), LocalDateTime.of(2024, 6, 1, 8, 0), Status.ACTIVE, "under_score");

		try (Session session = sessionFactory.openSession()) {
			final Transaction transaction = session.beginTransaction();
			session.persist(alice);
			session.persist(bob);
			session.persist(carol);
			transaction.commit();
		}
	}

	@AfterAll
	static void tearDown() {
		if (sessionFactory != null)
			sessionFactory.close();
	}

	@Test
	void filtersByStringEquality() {
		assertThat(find("name", "Alice")).containsExactly(alice);
	}

	@Test
	void escapesPercentInLike() {
		assertThat(find("notes!LK", "%")).containsExactly(alice);
	}

	@Test
	void escapesUnderscoreInLike() {
		assertThat(find("notes!LK", "_")).containsExactly(carol);
	}

	@Test
	void filtersByBoolean() {
		assertThat(find("active", "true")).containsExactly(alice, carol);
	}

	@Test
	void rejectsInvalidBoolean() {
		assertThatThrownBy(() -> find("active", "yes")).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("active");
	}

	@Test
	void filtersByUuid() {
		assertThat(find("id", alice.id.toString())).containsExactly(alice);
	}

	@Test
	void filtersByDoubleComparison() {
		assertThat(find("score!GE", "8.0")).containsExactly(alice, carol);
	}

	@Test
	void filtersByBigDecimalBetween() {
		assertThat(find("salary!BW", "5000,6000")).containsExactly(alice, carol);
	}

	@Test
	void filtersByLocalDateComparison() {
		assertThat(find("birthDate!GT", "1990-01-01")).containsExactly(carol);
	}

	@Test
	void filtersByLocalDateTimeIn() {
		assertThat(find("createdAt!IN", "2024-01-01T10:00:00,2024-06-01T08:00:00"))
				.containsExactly(alice, carol);
	}

	@Test
	void filtersByEnumCaseInsensitively() {
		assertThat(find("status", "ACTIVE")).containsExactly(alice, carol);
		assertThat(find("status", "active")).containsExactly(alice, carol);
	}

	@Test
	void filtersByStringIn() {
		assertThat(find("name!IN", "Alice,Bob")).containsExactly(alice, bob);
	}

	@Test
	void filtersByNin() {
		assertThat(find("status!NIN", "ACTIVE")).containsExactly(bob);
	}

	@Test
	void filtersByBetween() {
		assertThat(find("age!BW", "25,35")).containsExactly(alice, carol);
	}

	@Test
	void filtersByNull() {
		assertThat(find("notes!NL")).containsExactly(bob);
	}

	@Test
	void filtersByNotNull() {
		assertThat(find("notes!NNL")).containsExactly(alice, carol);
	}

	@Test
	void rejectsUnknownFieldAsBadRequest() {
		assertThatThrownBy(() -> find("nope", "1")).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("Unknown field");
	}

	@Test
	void rejectsFieldOutsideAllowlist() {
		final FlexfilterConfig config = FlexfilterConfig.builder().allowedFilterFields("name").build();

		assertThatThrownBy(() -> find("age", "30", config)).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("not allowed");
	}

	@Test
	void rejectsInvalidNumber() {
		assertThatThrownBy(() -> find("age", "abc")).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("age");
	}

	@Test
	void rejectsInvalidDate() {
		assertThatThrownBy(() -> find("birthDate", "abc")).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("birthDate");
	}

	@Test
	void rejectsLikeOnNonStringField() {
		assertThatThrownBy(() -> find("age!LK", "3")).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("String");
	}

	@Test
	void rejectsBetweenWithWrongNumberOfValues() {
		assertThatThrownBy(() -> find("age!BW", "1")).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("comma-separated");
	}

	@Test
	void ignoresParametersOutsideConfiguredPrefix() {
		final FlexfilterConfig config = FlexfilterConfig.builder().filterPrefix("filter.")
				.allowedFilterFields("name").build();
		final Map<String, String[]> params = new HashMap<>();
		params.put("filter.name", new String[] { "Alice" });
		params.put("lang", new String[] { "en" });

		assertThat(find(params, config)).containsExactly(alice);
	}

	private static List<Person> find(String key) {
		return find(key, "");
	}

	private static List<Person> find(String key, String value) {
		return find(Map.of(key, new String[] { value }), FlexfilterConfig.defaults());
	}

	private static List<Person> find(String key, String value, FlexfilterConfig config) {
		return find(Map.of(key, new String[] { value }), config);
	}

	private static List<Person> find(Map<String, String[]> params, FlexfilterConfig config) {
		final FlexfilterSpecification<Person> specification = FlexfilterSpecification.fromFilters(params, config);

		try (Session session = sessionFactory.openSession()) {
			final CriteriaBuilder builder = session.getCriteriaBuilder();
			final CriteriaQuery<Person> query = builder.createQuery(Person.class);
			final Root<Person> root = query.from(Person.class);
			query.where(specification.toPredicate(root, query, builder));
			query.orderBy(builder.asc(root.get("name")));
			return session.createQuery(query).getResultList();
		}
	}

	@Entity(name = "person")
	static class Person {
		@Id
		UUID id;
		String name;
		Integer age;
		Boolean active;
		Double score;
		BigDecimal salary;
		LocalDate birthDate;
		LocalDateTime createdAt;
		@Enumerated(EnumType.STRING)
		Status status;
		String notes;

		Person() {
		}

		Person(UUID id, String name, Integer age, Boolean active, Double score, BigDecimal salary,
				LocalDate birthDate, LocalDateTime createdAt, Status status, String notes) {
			this.id = id;
			this.name = name;
			this.age = age;
			this.active = active;
			this.score = score;
			this.salary = salary;
			this.birthDate = birthDate;
			this.createdAt = createdAt;
			this.status = status;
			this.notes = notes;
		}

		@Override
		public boolean equals(Object other) {
			if (this == other)
				return true;
			if (!(other instanceof Person))
				return false;
			return Objects.equals(id, ((Person) other).id);
		}

		@Override
		public int hashCode() {
			return Objects.hash(id);
		}
	}

	enum Status {
		ACTIVE, INACTIVE
	}
}
