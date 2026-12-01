package br.com.marcieldeg;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaBuilder.In;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

import org.springframework.data.jpa.domain.Specification;

class FlexfilterSpecification<T> implements Specification<T> {

	private static final long serialVersionUID = 3621985225091023586L;

	private static final String OPERATIONS_PATTERN = Stream.of(Operation.values()).map(Operation::name)
			.collect(Collectors.joining("|"));

	private static final Pattern FILTER_KEY_PATTERN = Pattern
			.compile("^(?<field>[A-Za-z0-9_]+)(!(?<op>(?i:" + OPERATIONS_PATTERN + ")))?$");

	private static final Set<String> OPERATION_NAMES = Stream.of(Operation.values()).map(Operation::name)
			.collect(Collectors.toSet());

	private static final char LIKE_ESCAPE_CHAR = '\\';

	private final FlexfilterConfig config;
	// ArrayList serializável embrulhada por unmodifiableList
	@SuppressWarnings("serial")
	private final List<Filter> filters;

	private FlexfilterSpecification(FlexfilterConfig config, List<Filter> filters) {
		this.config = config;
		this.filters = Collections.unmodifiableList(new ArrayList<>(filters));
	}

	static <U> FlexfilterSpecification<U> fromFilters(Map<String, String[]> filters) {
		return fromFilters(filters, FlexfilterConfig.defaults());
	}

	static <U> FlexfilterSpecification<U> fromFilters(Map<String, String[]> filters, FlexfilterConfig config) {
		Objects.requireNonNull(filters, "filters");
		Objects.requireNonNull(config, "config");

		final List<Filter> parsedFilters = new ArrayList<>();

		for (Entry<String, String[]> filter : filters.entrySet()) {
			final String rawKey = filter.getKey();
			if (rawKey == null)
				continue;

			final String key = extractFilterKey(rawKey, config);
			if (key == null)
				continue;

			final Matcher matcher = FILTER_KEY_PATTERN.matcher(key);
			if (!matcher.matches())
				throw new FlexfilterException("Invalid filter key '" + rawKey + "'");

			final String field = matcher.group("field");
			if (!config.isFilterFieldAllowed(field))
				throw new FlexfilterException("Filtering by field '" + field + "' is not allowed");

			// uma chave sem '!' é sempre tratada como nome de campo com EQ; se ela
			// coincide com um nome de operação, provavelmente o usuário esqueceu o campo
			final String opGroup = matcher.group("op");
			if (opGroup == null && OPERATION_NAMES.contains(key.toUpperCase(Locale.ROOT)))
				throw new FlexfilterException("Invalid filter key '" + rawKey
						+ "'. A bare key is treated as a field name with EQ; to use an operation use '<field>!"
						+ key.toUpperCase(Locale.ROOT) + "'");

			final Operation operation = opGroup == null ? Operation.EQ
					: Operation.valueOf(opGroup.toUpperCase(Locale.ROOT));

			final String[] values = filter.getValue();
			if (values == null || values.length == 0) {
				parsedFilters.add(new Filter(field, operation, ""));
				continue;
			}

			for (String value : values)
				parsedFilters.add(new Filter(field, operation, value == null ? "" : value));
		}

		return new FlexfilterSpecification<>(config, parsedFilters);
	}

	private static String extractFilterKey(String rawKey, FlexfilterConfig config) {
		final String prefix = config.getFilterPrefix();
		if (prefix != null) {
			if (!rawKey.startsWith(prefix))
				return null;

			final String key = rawKey.substring(prefix.length());
			if (key.isEmpty())
				throw new FlexfilterException("Invalid filter key '" + rawKey + "'");
			return key;
		}

		// comportamento legado: page/size/sort são consumidos pela paginação
		if (isPaginationKey(rawKey))
			return null;
		return rawKey;
	}

	private static boolean isPaginationKey(String key) {
		return key.equalsIgnoreCase("page") || key.equalsIgnoreCase("size") || key.equalsIgnoreCase("sort");
	}

	private Predicate predicate(Filter filter, Root<T> root, CriteriaBuilder builder) {
		final Path<?> path = path(root, filter);
		final Class<?> javaType = path.getJavaType();

		switch (filter.operation) {
		case EQ:
			return builder.equal(path, convert(filter.value, javaType, filter));
		case NE:
			return builder.notEqual(path, convert(filter.value, javaType, filter));
		case GE:
		case GT:
		case LE:
		case LT:
			return comparison(builder, path, convert(filter.value, javaType, filter), filter);
		case NL:
			return builder.isNull(path);
		case NNL:
			return builder.isNotNull(path);
		case IN:
			return in(builder, path, filter);
		case NIN:
			return in(builder, path, filter).not();
		case BW:
			return between(builder, path, filter);
		case NBW:
			return between(builder, path, filter).not();
		case LK:
			return like(builder, path, filter, LikeMode.CONTAINS);
		case NLK:
			return like(builder, path, filter, LikeMode.NOT_CONTAINS);
		case SW:
			return like(builder, path, filter, LikeMode.STARTS_WITH);
		case NSW:
			return like(builder, path, filter, LikeMode.NOT_STARTS_WITH);
		case EW:
			return like(builder, path, filter, LikeMode.ENDS_WITH);
		case NEW:
			return like(builder, path, filter, LikeMode.NOT_ENDS_WITH);
		default:
			throw new FlexfilterException("Unsupported operation " + filter.operation);
		}
	}

	private Path<?> path(Root<T> root, Filter filter) {
		try {
			return root.get(filter.field);
		} catch (IllegalArgumentException e) {
			throw new FlexfilterException("Unknown field '" + filter.field + "'", e);
		}
	}

	private Object convert(String value, Class<?> javaType, Filter filter) {
		if (!config.supports(javaType))
			throw new FlexfilterException("Operation " + filter.operation + " is not supported for datatype "
					+ javaType.getSimpleName() + " (field '" + filter.field + "')");

		try {
			return config.convert(value, javaType);
		} catch (FlexfilterException e) {
			throw new FlexfilterException(
					"Invalid value '" + value + "' for field '" + filter.field + "': " + e.getMessage(), e);
		} catch (RuntimeException e) {
			throw new FlexfilterException(
					"Invalid value '" + value + "' for field '" + filter.field + "': " + e.getMessage(), e);
		}
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private Predicate comparison(CriteriaBuilder builder, Path<?> path, Object value, Filter filter) {
		if (!(value instanceof Comparable))
			throw new FlexfilterException(
					filter.operation + " is only supported for Comparable fields (field '" + filter.field + "')");

		final Expression expression = path;
		final Comparable comparable = (Comparable) value;
		switch (filter.operation) {
		case GE:
			return builder.greaterThanOrEqualTo(expression, comparable);
		case GT:
			return builder.greaterThan(expression, comparable);
		case LE:
			return builder.lessThanOrEqualTo(expression, comparable);
		case LT:
			return builder.lessThan(expression, comparable);
		default:
			throw new FlexfilterException("Unsupported comparison operation " + filter.operation);
		}
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private Predicate in(CriteriaBuilder builder, Path<?> path, Filter filter) {
		final String[] values = splitList(filter.value, filter);
		final In in = builder.in((Expression) path);
		for (String value : values)
			in.value(convert(value, path.getJavaType(), filter));
		return in;
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private Predicate between(CriteriaBuilder builder, Path<?> path, Filter filter) {
		final String[] values = split(filter.value, filter, 2);
		final Object start = convert(values[0], path.getJavaType(), filter);
		final Object end = convert(values[1], path.getJavaType(), filter);

		if (!(start instanceof Comparable) || !(end instanceof Comparable))
			throw new FlexfilterException(
					filter.operation + " is only supported for Comparable fields (field '" + filter.field + "')");

		return builder.between((Expression) path, (Comparable) start, (Comparable) end);
	}

	private Predicate like(CriteriaBuilder builder, Path<?> path, Filter filter, LikeMode mode) {
		if (path.getJavaType() != String.class)
			throw new FlexfilterException(
					filter.operation + " is only supported for String fields (field '" + filter.field + "')");

		@SuppressWarnings("unchecked")
		final Expression<String> expression = (Expression<String>) path;
		final String pattern = mode.prefix + escapeLike(filter.value) + mode.suffix;
		return mode.negated ? builder.notLike(expression, pattern, LIKE_ESCAPE_CHAR)
				: builder.like(expression, pattern, LIKE_ESCAPE_CHAR);
	}

	private static String[] splitList(String value, Filter filter) {
		if (value == null)
			throw new FlexfilterException(filter.operation + " requires a value");

		final String[] values = value.split(",", -1);
		for (int i = 0; i < values.length; i++)
			values[i] = values[i].trim();
		return values;
	}

	private static String[] split(String value, Filter filter, int expected) {
		final String[] values = splitList(value, filter);
		if (values.length != expected)
			throw new FlexfilterException(
					filter.operation + " expects " + expected + " comma-separated value(s)");
		return values;
	}

	/**
	 * Escapa os curingas do LIKE ('%', '_' e o próprio caractere de escape) para
	 * que valores informados pelo usuário sejam tratados literalmente.
	 */
	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

	@Override
	public Predicate toPredicate(Root<T> root, CriteriaQuery<?> query, CriteriaBuilder builder) {
		if (filters.isEmpty())
			return builder.conjunction();

		final List<Predicate> predicates = new ArrayList<>(filters.size());
		for (Filter filter : filters)
			predicates.add(predicate(filter, root, builder));

		return builder.and(predicates.toArray(new Predicate[0]));
	}

	private enum LikeMode {
		CONTAINS("%", "%", false), NOT_CONTAINS("%", "%", true), STARTS_WITH("", "%", false),
		NOT_STARTS_WITH("", "%", true), ENDS_WITH("%", "", false), NOT_ENDS_WITH("%", "", true);

		private final String prefix;
		private final String suffix;
		private final boolean negated;

		LikeMode(String prefix, String suffix, boolean negated) {
			this.prefix = prefix;
			this.suffix = suffix;
			this.negated = negated;
		}
	}

	public static enum Operation {
		EQ, NE, GT, GE, LT, LE, IN, NIN, BW, NBW, NL, NNL, LK, NLK, SW, NSW, EW, NEW
	}

	public static class Filter implements Serializable {
		private static final long serialVersionUID = 1L;

		public final String field;
		public final Operation operation;
		public final String value;

		public Filter(String field, Operation operation, String value) {
			this.field = field;
			this.operation = operation;
			this.value = value;
		}
	}
}
