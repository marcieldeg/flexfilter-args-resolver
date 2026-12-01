# flexfilter-args-resolver

`FlexfilterArgumentResolver` is a tool to help create dynamic filters in Spring web applications. With it, you can use URL parameters to create routes with complex and flexible filters in a totally dynamic way. You can filter by the fields of the return model (except exotic data types), and it already includes pagination and sorting parameters.

Example:

```
http://localhost:8080/api/persons?page=0&size=10&sort=birthDate,DESC&name!SW=Marciel&age!GE=35&age!LE=45&country!LK=BRASIL
```

Requirements: Java 17+ and Spring Boot 3.x (Jakarta EE).

### 1 - Usage

i. Create a configuration class implementing `WebMvcConfigurer` and register the resolver with a `FlexfilterConfig`:

```java
@Configuration
public class ResolverConfig implements WebMvcConfigurer {

	@Override
	public void addArgumentResolvers(List<HandlerMethodArgumentResolver> argumentResolvers) {
		FlexfilterConfig config = FlexfilterConfig.builder()
				// only parameters starting with "filter." are treated as filters
				.filterPrefix("filter.")
				// null = all fields, empty = no fields
				.allowedFilterFields("name", "age", "country", "birthDate")
				// optional: defaults to the filter allowlist
				.allowedSortFields("name", "birthDate")
				.defaultPageSize(20)
				.maxPageSize(100)
				.build();

		argumentResolvers.add(new FlexfilterArgumentResolver(config));
	}
}
```

> Do not extend `WebMvcConfigurationSupport` in a Spring Boot application: it disables part of Spring Boot's MVC auto-configuration. Implement `WebMvcConfigurer` instead.

The no-argument constructor keeps the legacy behavior (all fields are filterable and sortable):

```java
argumentResolvers.add(new FlexfilterArgumentResolver());
```

For production, configure at least `filterPrefix` and `allowedFilterFields`. Without an allowlist, any entity field can be used in filters, including sensitive or expensive columns.

With the configuration above, filter parameters must be prefixed:

```
/api/persons?page=0&size=10&sort=name,asc&filter.name!LK=Marciel&filter.age!GE=35
```

`page`, `size` and `sort` remain unprefixed. Parameters outside the configured prefix are ignored, which also means that typos in filter names are silently ignored.

ii. In your repository, create a method like this:

```java
@Repository
public interface PersonRepository extends JpaRepository<Person, UUID>, JpaSpecificationExecutor<Person> {
	default Page<Person> findFiltered(Flexfilter<Person> filters) {
		return findAll(filters.getSpecification(), filters.getPageable());
	}
}
```

iii. Propagate the method to your service and your controller.

That's all.

### Configuration options

| Option | Default | Description |
| --- | --- | --- |
| `filterPrefix(String)` | `null` | Required prefix for filter parameters. `null`/blank keeps the legacy behavior (every parameter except `page`/`size`/`sort` is a filter). |
| `allowedFilterFields(Collection<String>)` | `null` | Fields accepted in filters. `null` allows all; an empty collection denies all. Field names are case-sensitive. |
| `allowedSortFields(Collection<String>)` | filter allowlist | Fields accepted in `sort`. When not configured, the filter allowlist is reused. `null` allows all. |
| `defaultPage(int)` | `0` | Page used when `page` is omitted. |
| `defaultPageSize(int)` | `50` | Page size used when `size` is omitted. |
| `maxPage(int)` | `1_000_000` | Maximum accepted `page`. |
| `maxPageSize(int)` | `200` | Maximum accepted `size`. |
| `defaultSort(Sort)` | `null` | Sort applied when no `sort` parameter is present. Must respect `allowedSortFields`. |
| `converter(Class<T>, ValueConverter<T>)` | built-in | Overrides/adds a converter for a field type. The converter may be a lambda or method reference and is serializable. |

Invalid configuration values fail fast with `IllegalArgumentException` at startup. Invalid request values fail with `FlexfilterException`, mapped to HTTP 400.

Example of a custom date format:

```java
FlexfilterConfig config = FlexfilterConfig.builder()
		.converter(LocalDate.class, value -> LocalDate.parse(value, DateTimeFormatter.ofPattern("dd/MM/yyyy")))
		.build();
```

### Pagination and sorting

`page` is **zero-based** (the Spring Data default): `page=0` returns the first page. If `page` is omitted it defaults to `0`, and `size` defaults to `50`. Values outside the configured limits are rejected with HTTP 400; they are not silently clamped.

Sorting accepts repeated parameters:

```
?sort=name,asc&sort=birthDate,desc
```

A single value without a direction defaults to ascending (`?sort=name`). Invalid directions, malformed values and fields outside the allowlist result in HTTP 400.

### Predefined suffix modifiers

| Suffix | Meaning |
| --- | --- |
| `EQ` | equals (default) |
| `NE` | not equals |
| `GT` | greater than |
| `GE` | greater than or equal |
| `LT` | lower than |
| `LE` | lower than or equal |
| `IN` | in (`IN ('list', 'of', 'values')`); comma-separated values |
| `NIN` | not in (`NOT IN (...)`); comma-separated values |
| `BW` | between (`BETWEEN 'value1' AND 'value2'`); exactly two comma-separated values |
| `NBW` | not between; exactly two comma-separated values |
| `NL` | is null (the value is ignored) |
| `NNL` | is not null (the value is ignored) |
| `LK` | like anywhere in the string (`LIKE '%VALUE%'`) |
| `NLK` | not like anywhere in the string |
| `SW` | starts with (`LIKE 'VALUE%'`) |
| `NSW` | not starts with |
| `EW` | ends with (`LIKE '%VALUE'`) |
| `NEW` | not ends with |

A key without a suffix is treated as `EQ`: `?name=Alice`. Operation suffixes are case-insensitive (`name!lk`), while field names are case-sensitive. A bare key that matches an operation name (for example, `?in=...`) is rejected to avoid ambiguity; use `in!EQ=...` if the entity really has a field named `in`.

`LK`, `NLK`, `SW`, `NSW`, `EW` and `NEW` are only supported for `String` fields. `GT`, `GE`, `LT`, `LE`, `BW` and `NBW` require a `Comparable` type. The `%`, `_` and `\` characters in LIKE values are escaped, so they are matched literally. Multiple filters are combined with `AND`.

### Supported types

Built-in converters:

- `String`
- `Boolean` / `boolean` (`true`/`false`, case-insensitive)
- `Integer` / `int`, `Long` / `long`, `Short` / `short`, `Byte` / `byte`, `Double` / `double`, `Float` / `float`
- `BigDecimal`, `BigInteger`
- `Character` / `char`
- `UUID`
- enums, matched by constant name, case-insensitively (`ACTIVE`, `active`)
- `LocalDate` (`2024-01-31`), `LocalDateTime` (`2024-01-31T10:15:30`), `LocalTime`, `Instant`, `OffsetDateTime`, `ZonedDateTime`
- `java.sql.Date`, `java.sql.Time`, `java.sql.Timestamp`
- `java.util.Date` (ISO-8601: `LocalDate`, `Instant`, `OffsetDateTime`, or `LocalDateTime` in the system time zone)

All values are converted and bound through the JPA criteria API; they are never interpolated into SQL. Field names are resolved from the entity metamodel and are restricted to the pattern `[A-Za-z0-9_]+`.

### Error handling

`FlexfilterException` is annotated with `@ResponseStatus(HttpStatus.BAD_REQUEST)`, so invalid filter values, pagination and sorting, as well as fields outside the configured allowlists, result in HTTP 400. Messages identify the offending field/value, for example:

```
Invalid value 'abc' for field 'age': For input string: "abc"
```

Unknown fields are detected when the specification is executed by the repository and also result in HTTP 400. To customize the response body, handle `FlexfilterException` in an `@ExceptionHandler`/`@RestControllerAdvice`.

Sort properties are validated against the allowlist, but they are resolved against the entity metamodel by Spring Data JPA. A property that is allowed but does not exist on the entity is reported by Spring Data (`PropertyReferenceException`); keep `allowedSortFields` aligned with the entity or map that exception to HTTP 400 as well.

### Examples

1.
```
http://localhost:8080/api/persons?name!SW=Marciel&age!BW=35,45&country!LK=BRASIL
```
Result SQL:
```sql
select *
  from persons
 where name like 'Marciel%'
   and age between 35 and 45
   and country like '%BRASIL%'
```

2.
```
http://localhost:8080/api/cities?name=VITORIA&zipcode!NL&country!NIN=BRASIL,ITALIA&population!GT=20000
```
Result SQL:
```sql
select *
  from cities
 where name = 'VITORIA'
   and zipcode is null
   and country not in ('BRASIL','ITALIA')
   and population > 20000
```

### Limitations

- Filters are combined with `AND`; there is no OR grouping or nested property/join support. Field keys must be simple names matching `[A-Za-z0-9_]+` (no dots), and they refer to entity attribute names, not database column names.
- String values are used literally (they are not trimmed); `IN`/`NIN` items and most non-String converters (numbers, booleans, enums, dates/times) trim surrounding whitespace.
- Only the first `page` and `size` value is used when a parameter is repeated.
- Enum matching uses `Enum.name()`, not a database-specific or JSON representation. `@Enumerated(EnumType.STRING)` is recommended.
- With a `filterPrefix`, unprefixed parameters are ignored instead of rejected, so a misspelled filter does not produce an error by itself.
- In legacy mode (no prefix), entity fields named `page`, `size` or `sort` cannot be used in filters because those names are reserved for pagination. Configure a prefix to use them.
- Sort properties are validated against the allowlist but not resolved against the entity metamodel; an allowed property that does not exist on the entity is reported by Spring Data JPA, not by this library.
- Only JPA specifications are provided; the library is not a generic SQL builder.

### Migration notes

- `new FlexfilterArgumentResolver()` still allows every field, but configuring a prefix and allowlists is strongly recommended.
- `page` is now zero-based by default (`page=0` is the first page; the previous default effectively started at page 1). `page=0` is accepted, and malformed or out-of-range `page`/`size` and malformed `sort` values return HTTP 400 instead of 500.
- `Flexfilter` is immutable: the `setSpecification` and `setPageable` methods were removed. Use the constructor or `Flexfilter.of(...)`.
- `%`, `_` and `\` in LIKE-family values (`LK`/`NLK`/`SW`/`NSW`/`EW`/`NEW`) are escaped and matched literally. Previously they acted as SQL wildcards.
- `Filter` and `FlexfilterSpecification` are serializable, and `FlexfilterConfig` can be serialized together with the specification.
