package br.com.marcieldeg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class FlexfilterSpecificationTest {

	@Test
	void rejectsInvalidKeyShape() {
		assertThatThrownBy(() -> parse(Map.of("foo[0]", new String[] { "x" }), FlexfilterConfig.defaults()))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("Invalid filter key");
	}

	@Test
	void rejectsBareOperationName() {
		assertThatThrownBy(() -> parse(Map.of("in", new String[] { "x" }), FlexfilterConfig.defaults()))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("bare key");
	}

	@Test
	void rejectsFieldOutsideAllowlist() {
		final FlexfilterConfig config = FlexfilterConfig.builder().allowedFilterFields("name").build();

		assertThatThrownBy(() -> parse(Map.of("age", new String[] { "30" }), config))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("not allowed");
	}

	@Test
	void rejectsWrongFieldCaseWhenAllowlistIsConfigured() {
		final FlexfilterConfig config = FlexfilterConfig.builder().allowedFilterFields("name").build();

		assertThatThrownBy(() -> parse(Map.of("Name", new String[] { "Alice" }), config))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("not allowed");
	}

	@Test
	void ignoresParametersOutsidePrefix() throws Exception {
		final FlexfilterConfig config = FlexfilterConfig.builder().filterPrefix("filter.").build();

		final FlexfilterSpecification<Object> spec = parse(
				Map.of("filter.name", new String[] { "Alice" }, "lang", new String[] { "en" }), config);

		assertThat(filters(spec)).hasSize(1);
		assertThat(filters(spec).get(0).field).isEqualTo("name");
	}

	@Test
	void stripsPrefixFromFilterKey() throws Exception {
		final FlexfilterConfig config = FlexfilterConfig.builder().filterPrefix("filter.").build();

		final FlexfilterSpecification<Object> spec = parse(
				Map.of("filter.name!lk", new String[] { "Ali" }), config);

		assertThat(filters(spec)).hasSize(1);
		assertThat(filters(spec).get(0).field).isEqualTo("name");
		assertThat(filters(spec).get(0).operation).isEqualTo(FlexfilterSpecification.Operation.LK);
	}

	@Test
	void prefixAllowsAFieldNamedLikePaginationParameter() throws Exception {
		final FlexfilterConfig config = FlexfilterConfig.builder().filterPrefix("filter.")
				.allowedFilterFields("size").build();

		final FlexfilterSpecification<Object> spec = parse(
				Map.of("filter.size", new String[] { "XL" }), config);

		assertThat(filters(spec)).hasSize(1);
		assertThat(filters(spec).get(0).field).isEqualTo("size");
	}

	@Test
	void legacyModeIgnoresPaginationKeys() throws Exception {
		final FlexfilterSpecification<Object> spec = parse(Map.of("page", new String[] { "1" }, "size",
				new String[] { "10" }, "sort", new String[] { "name" }, "name", new String[] { "Alice" }),
				FlexfilterConfig.defaults());

		assertThat(filters(spec)).hasSize(1);
		assertThat(filters(spec).get(0).field).isEqualTo("name");
	}

	@Test
	void preservesFieldCaseButParsesOperationCaseInsensitively() throws Exception {
		final FlexfilterSpecification<Object> spec = parse(
				Map.of("Name!lK", new String[] { "Ali" }), FlexfilterConfig.defaults());

		assertThat(filters(spec)).hasSize(1);
		assertThat(filters(spec).get(0).field).isEqualTo("Name");
		assertThat(filters(spec).get(0).operation).isEqualTo(FlexfilterSpecification.Operation.LK);
	}

	@Test
	void serializesSpecificationAndConfiguration() throws Exception {
		final FlexfilterConfig config = FlexfilterConfig.builder()
				.filterPrefix("filter.")
				.allowedFilterFields("name", "age")
				.allowedSortFields("name")
				.maxPageSize(10)
				.build();

		final FlexfilterSpecification<Object> spec = parse(
				Map.of("filter.name!LK", new String[] { "Alice" }), config);

		final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
			out.writeObject(spec);
		}

		try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
			final Object copy = in.readObject();
			assertThat(copy).isInstanceOf(FlexfilterSpecification.class);
			assertThat(filters((FlexfilterSpecification<?>) copy)).hasSize(1);
		}
	}

	@SuppressWarnings("unchecked")
	private static List<FlexfilterSpecification.Filter> filters(FlexfilterSpecification<?> spec) throws Exception {
		final Field field = FlexfilterSpecification.class.getDeclaredField("filters");
		field.setAccessible(true);
		return (List<FlexfilterSpecification.Filter>) field.get(spec);
	}

	private static FlexfilterSpecification<Object> parse(Map<String, String[]> params, FlexfilterConfig config) {
		return FlexfilterSpecification.fromFilters(params, config);
	}
}
