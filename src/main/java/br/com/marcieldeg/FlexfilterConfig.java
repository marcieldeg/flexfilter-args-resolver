package br.com.marcieldeg;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.data.domain.Sort;

/**
 * Configuração do {@link FlexfilterArgumentResolver}.
 *
 * <p>Sem configuração explícita, o comportamento histórico é mantido: todos os
 * parâmetros (exceto page/size/sort) podem ser usados como filtros e qualquer
 * campo da entidade pode ser filtrado ou ordenado. Para uso em produção
 * recomenda-se configurar ao menos {@link Builder#filterPrefix(String)} e
 * {@link Builder#allowedFilterFields(Collection)}.
 */
public final class FlexfilterConfig implements Serializable {

	private static final long serialVersionUID = 1L;

	public static final int DEFAULT_PAGE = 0;
	public static final int DEFAULT_PAGE_SIZE = 50;
	public static final int DEFAULT_MAX_PAGE = 1_000_000;
	public static final int DEFAULT_MAX_PAGE_SIZE = 200;

	private final String filterPrefix;
	// as instâncias são LinkedHashSet serializáveis embrulhadas por unmodifiableSet
	@SuppressWarnings("serial")
	private final Set<String> allowedFilterFields;
	@SuppressWarnings("serial")
	private final Set<String> allowedSortFields;
	private final int defaultPage;
	private final int defaultPageSize;
	private final int maxPage;
	private final int maxPageSize;
	private final Sort defaultSort;
	// HashMap serializável; ValueConverter estende Serializable
	@SuppressWarnings("serial")
	private final Map<Class<?>, ValueConverter<?>> converters;

	private FlexfilterConfig(Builder builder) {
		if (builder.maxPage < 0)
			throw new IllegalArgumentException("maxPage must not be negative");
		if (builder.maxPageSize < 1)
			throw new IllegalArgumentException("maxPageSize must not be less than one");

		final int effectiveDefaultPage = builder.defaultPageSet ? builder.defaultPage
				: Math.min(DEFAULT_PAGE, builder.maxPage);
		final int effectiveDefaultPageSize = builder.defaultPageSizeSet ? builder.defaultPageSize
				: Math.min(DEFAULT_PAGE_SIZE, builder.maxPageSize);

		if (effectiveDefaultPage < 0)
			throw new IllegalArgumentException("defaultPage must not be negative");
		if (effectiveDefaultPageSize < 1)
			throw new IllegalArgumentException("defaultPageSize must not be less than one");
		if (effectiveDefaultPage > builder.maxPage)
			throw new IllegalArgumentException("defaultPage must not be greater than maxPage");
		if (effectiveDefaultPageSize > builder.maxPageSize)
			throw new IllegalArgumentException("defaultPageSize must not be greater than maxPageSize");

		this.filterPrefix = normalizePrefix(builder.filterPrefix);
		this.allowedFilterFields = immutableCopy(builder.allowedFilterFields);
		this.allowedSortFields = builder.allowedSortFieldsExplicitlySet
				? immutableCopy(builder.allowedSortFields)
				: this.allowedFilterFields;
		this.defaultPage = effectiveDefaultPage;
		this.defaultPageSize = effectiveDefaultPageSize;
		this.maxPage = builder.maxPage;
		this.maxPageSize = builder.maxPageSize;
		this.defaultSort = builder.defaultSort;
		this.converters = Collections.unmodifiableMap(new HashMap<>(builder.converters));

		if (defaultSort != null && allowedSortFields != null) {
			for (Sort.Order order : defaultSort)
				if (!allowedSortFields.contains(order.getProperty()))
					throw new IllegalArgumentException(
							"defaultSort property '" + order.getProperty() + "' is not in allowedSortFields");
		}
	}

	public static FlexfilterConfig defaults() {
		return builder().build();
	}

	public static Builder builder() {
		return new Builder();
	}

	private static String normalizePrefix(String prefix) {
		if (prefix == null || prefix.isBlank())
			return null;
		return prefix;
	}

	private static Set<String> immutableCopy(Set<String> values) {
		if (values == null)
			return null;
		return Collections.unmodifiableSet(new LinkedHashSet<>(values));
	}

	public String getFilterPrefix() {
		return filterPrefix;
	}

	public Set<String> getAllowedFilterFields() {
		return allowedFilterFields;
	}

	public Set<String> getAllowedSortFields() {
		return allowedSortFields;
	}

	public int getDefaultPage() {
		return defaultPage;
	}

	public int getDefaultPageSize() {
		return defaultPageSize;
	}

	public int getMaxPage() {
		return maxPage;
	}

	public int getMaxPageSize() {
		return maxPageSize;
	}

	public Sort getDefaultSort() {
		return defaultSort;
	}

	public boolean isFilterFieldAllowed(String field) {
		return allowedFilterFields == null || allowedFilterFields.contains(field);
	}

	public boolean isSortFieldAllowed(String field) {
		return allowedSortFields == null || allowedSortFields.contains(field);
	}

	boolean supports(Class<?> targetType) {
		return converters.containsKey(targetType) || targetType.isEnum();
	}

	Object convert(String rawValue, Class<?> targetType) {
		Objects.requireNonNull(rawValue, "rawValue");
		Objects.requireNonNull(targetType, "targetType");

		final ValueConverter<?> converter = converters.get(targetType);
		if (converter != null) {
			final Object converted = converter.apply(rawValue);
			if (converted == null)
				throw new FlexfilterException("Converter for '" + targetType.getSimpleName() + "' returned null");
			return converted;
		}

		if (targetType.isEnum())
			return convertEnum(rawValue, targetType);

		throw new FlexfilterException("Unsupported datatype '" + targetType.getSimpleName() + "'");
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private static Object convertEnum(String rawValue, Class<?> targetType) {
		final String value = rawValue.trim();
		for (Object constant : targetType.getEnumConstants()) {
			if (((Enum) constant).name().equalsIgnoreCase(value))
				return constant;
		}
		throw new FlexfilterException(
				"Invalid value '" + rawValue + "' for enum " + targetType.getSimpleName());
	}

	private static Map<Class<?>, ValueConverter<?>> defaultConverters() {
		final Map<Class<?>, ValueConverter<?>> converters = new HashMap<>();
		converters.put(String.class, value -> value);
		converters.put(Boolean.class, FlexfilterConfig::toBoolean);
		converters.put(boolean.class, FlexfilterConfig::toBoolean);
		converters.put(Long.class, value -> Long.valueOf(trim(value)));
		converters.put(long.class, value -> Long.valueOf(trim(value)));
		converters.put(Integer.class, value -> Integer.valueOf(trim(value)));
		converters.put(int.class, value -> Integer.valueOf(trim(value)));
		converters.put(Short.class, value -> Short.valueOf(trim(value)));
		converters.put(short.class, value -> Short.valueOf(trim(value)));
		converters.put(Byte.class, value -> Byte.valueOf(trim(value)));
		converters.put(byte.class, value -> Byte.valueOf(trim(value)));
		converters.put(Double.class, value -> Double.valueOf(trim(value)));
		converters.put(double.class, value -> Double.valueOf(trim(value)));
		converters.put(Float.class, value -> Float.valueOf(trim(value)));
		converters.put(float.class, value -> Float.valueOf(trim(value)));
		converters.put(BigDecimal.class, value -> new BigDecimal(trim(value)));
		converters.put(BigInteger.class, value -> new BigInteger(trim(value)));
		converters.put(Character.class, FlexfilterConfig::toCharacter);
		converters.put(char.class, FlexfilterConfig::toCharacter);
		converters.put(UUID.class, value -> UUID.fromString(trim(value)));
		converters.put(LocalDate.class, value -> LocalDate.parse(trim(value)));
		converters.put(LocalDateTime.class, value -> LocalDateTime.parse(trim(value)));
		converters.put(LocalTime.class, value -> LocalTime.parse(trim(value)));
		converters.put(Instant.class, value -> Instant.parse(trim(value)));
		converters.put(OffsetDateTime.class, value -> OffsetDateTime.parse(trim(value)));
		converters.put(ZonedDateTime.class, value -> ZonedDateTime.parse(trim(value)));
		converters.put(java.sql.Date.class, value -> java.sql.Date.valueOf(trim(value)));
		converters.put(java.sql.Time.class, value -> java.sql.Time.valueOf(trim(value)));
		converters.put(java.sql.Timestamp.class, value -> java.sql.Timestamp.valueOf(trim(value)));
		converters.put(Date.class, FlexfilterConfig::toDate);
		return converters;
	}

	private static Boolean toBoolean(String value) {
		final String trimmed = trim(value);
		if ("true".equalsIgnoreCase(trimmed))
			return Boolean.TRUE;
		if ("false".equalsIgnoreCase(trimmed))
			return Boolean.FALSE;
		throw new FlexfilterException("Expected 'true' or 'false' but got '" + value + "'");
	}

	private static Character toCharacter(String value) {
		if (value.length() != 1)
			throw new FlexfilterException("Expected a single character but got '" + value + "'");
		return value.charAt(0);
	}

	private static Date toDate(String value) {
		final String trimmed = trim(value);
		try {
			return Date.from(Instant.parse(trimmed));
		} catch (RuntimeException ignored) {
			// tenta os formatos abaixo
		}
		try {
			return Date.from(OffsetDateTime.parse(trimmed).toInstant());
		} catch (RuntimeException ignored) {
			// tenta os formatos abaixo
		}
		try {
			return Date.from(LocalDate.parse(trimmed).atStartOfDay(ZoneId.systemDefault()).toInstant());
		} catch (RuntimeException ignored) {
			// tenta o formato local de data/hora abaixo
		}
		try {
			return Date.from(LocalDateTime.parse(trimmed).atZone(ZoneId.systemDefault()).toInstant());
		} catch (RuntimeException e) {
			throw new FlexfilterException("Invalid date '" + value
					+ "'. Use ISO-8601 (ex.: 2024-01-31, 2024-01-31T10:15:30Z ou 2024-01-31T10:15:30)", e);
		}
	}

	private static String trim(String value) {
		return value == null ? "" : value.trim();
	}

	/**
	 * Conversor serializável para permitir que specifications possam ser
	 * serializadas (contrato de {@code Specification}).
	 */
	@FunctionalInterface
	public interface ValueConverter<T> extends Function<String, T>, Serializable {
	}

	public static final class Builder {
		private String filterPrefix;
		private Set<String> allowedFilterFields;
		private Set<String> allowedSortFields;
		private boolean allowedSortFieldsExplicitlySet;
		private int defaultPage = DEFAULT_PAGE;
		private int defaultPageSize = DEFAULT_PAGE_SIZE;
		private boolean defaultPageSet;
		private boolean defaultPageSizeSet;
		private int maxPage = DEFAULT_MAX_PAGE;
		private int maxPageSize = DEFAULT_MAX_PAGE_SIZE;
		private Sort defaultSort;
		private final Map<Class<?>, ValueConverter<?>> converters = defaultConverters();

		private Builder() {
		}

		/**
		 * Prefixo obrigatório para parâmetros de filtro. Ex.: {@code filter.} faz
		 * com que apenas {@code filter.name!LK=x} seja interpretado como filtro.
		 * Parâmetros fora do prefixo são ignorados. {@code null}/blank mantém o
		 * comportamento legado (todos os parâmetros viram filtros).
		 */
		public Builder filterPrefix(String filterPrefix) {
			this.filterPrefix = filterPrefix;
			return this;
		}

		/**
		 * Campos permitidos para filtro. {@code null} permite todos (comportamento
		 * legado); um conjunto vazio nega todos. Quando não configurado
		 * explicitamente, {@link #allowedSortFields(Collection)} usa o mesmo
		 * conjunto.
		 */
		public Builder allowedFilterFields(Collection<String> fields) {
			this.allowedFilterFields = fields == null ? null : new LinkedHashSet<>(fields);
			return this;
		}

		public Builder allowedFilterFields(String... fields) {
			return allowedFilterFields(fields == null ? null : new LinkedHashSet<>(Arrays.asList(fields)));
		}

		/**
		 * Campos permitidos para ordenação. {@code null} permite todos. Se não for
		 * chamado e houver allowlist de filtros, a ordenação usa os mesmos campos.
		 */
		public Builder allowedSortFields(Collection<String> fields) {
			this.allowedSortFieldsExplicitlySet = true;
			this.allowedSortFields = fields == null ? null : new LinkedHashSet<>(fields);
			return this;
		}

		public Builder allowedSortFields(String... fields) {
			return allowedSortFields(fields == null ? null : new LinkedHashSet<>(Arrays.asList(fields)));
		}

		public Builder defaultPage(int defaultPage) {
			this.defaultPage = defaultPage;
			this.defaultPageSet = true;
			return this;
		}

		public Builder defaultPageSize(int defaultPageSize) {
			this.defaultPageSize = defaultPageSize;
			this.defaultPageSizeSet = true;
			return this;
		}

		public Builder maxPage(int maxPage) {
			this.maxPage = maxPage;
			return this;
		}

		public Builder maxPageSize(int maxPageSize) {
			this.maxPageSize = maxPageSize;
			return this;
		}

		public Builder defaultSort(Sort defaultSort) {
			this.defaultSort = defaultSort;
			return this;
		}

		/**
		 * Registra/sobrescreve um conversor para um tipo de campo. Útil para tipos
		 * customizados ou formatos de data específicos.
		 */
		public <T> Builder converter(Class<T> type, ValueConverter<T> converter) {
			this.converters.put(Objects.requireNonNull(type, "type"), Objects.requireNonNull(converter, "converter"));
			return this;
		}

		public FlexfilterConfig build() {
			return new FlexfilterConfig(this);
		}
	}
}
