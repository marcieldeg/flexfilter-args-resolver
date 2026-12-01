package br.com.marcieldeg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class FlexfilterPaginationHelperTest {

	@Test
	void usesConfiguredDefaults() {
		final Pageable pageable = FlexfilterPaginationHelper.fromFilters(new HashMap<>());

		assertThat(pageable.getPageNumber()).isZero();
		assertThat(pageable.getPageSize()).isEqualTo(FlexfilterConfig.DEFAULT_PAGE_SIZE);
		assertThat(pageable.getSort().isUnsorted()).isTrue();
	}

	@Test
	void usesExplicitDefaultPageAndSize() {
		final FlexfilterConfig config = FlexfilterConfig.builder()
				.defaultPage(3)
				.defaultPageSize(7)
				.build();

		final Pageable pageable = FlexfilterPaginationHelper.fromFilters(new HashMap<>(), config);

		assertThat(pageable.getPageNumber()).isEqualTo(3);
		assertThat(pageable.getPageSize()).isEqualTo(7);
	}

	@Test
	void readsPageAndSize() {
		final Pageable pageable = FlexfilterPaginationHelper.fromFilters(params("page", "2", "size", "10"));

		assertThat(pageable.getPageNumber()).isEqualTo(2);
		assertThat(pageable.getPageSize()).isEqualTo(10);
	}

	@Test
	void doesNotMutateTheCallerMap() {
		final Map<String, String[]> filters = params("page", "1", "size", "10", "sort", "name,desc");

		FlexfilterPaginationHelper.fromFilters(filters);

		assertThat(filters).containsKeys("page", "size", "sort");
	}

	@Test
	void acceptsUnmodifiableMap() {
		final Map<String, String[]> filters = Collections.unmodifiableMap(params("page", "1"));

		assertThat(FlexfilterPaginationHelper.fromFilters(filters).getPageNumber()).isEqualTo(1);
	}

	@Test
	void rejectsNegativePage() {
		assertThatThrownBy(() -> FlexfilterPaginationHelper.fromFilters(params("page", "-1")))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("page");
	}

	@Test
	void rejectsZeroSize() {
		assertThatThrownBy(() -> FlexfilterPaginationHelper.fromFilters(params("size", "0")))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("size");
	}

	@Test
	void rejectsNonNumericPage() {
		assertThatThrownBy(() -> FlexfilterPaginationHelper.fromFilters(params("page", "abc")))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("page");
	}

	@Test
	void rejectsSizeAboveConfiguredMaximum() {
		final FlexfilterConfig config = FlexfilterConfig.builder().maxPageSize(10).build();

		assertThatThrownBy(() -> FlexfilterPaginationHelper.fromFilters(params("size", "11"), config))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("size");
	}

	@Test
	void usesAdaptedDefaultSizeWhenMaximumIsSmallerThanDefault() {
		final FlexfilterConfig config = FlexfilterConfig.builder().maxPageSize(10).build();

		assertThat(FlexfilterPaginationHelper.fromFilters(new HashMap<>(), config).getPageSize()).isEqualTo(10);
	}

	@Test
	void rejectsPageAboveConfiguredMaximum() {
		final FlexfilterConfig config = FlexfilterConfig.builder().maxPage(5).build();

		assertThatThrownBy(() -> FlexfilterPaginationHelper.fromFilters(params("page", "6"), config))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("page");
	}

	@Test
	void parsesSortDirectionsAndMultipleProperties() {
		final Pageable pageable = FlexfilterPaginationHelper
				.fromFilters(params("sort", "name,desc", "sort", "age"));

		assertThat(pageable.getSort()).containsExactly(new Sort.Order(Sort.Direction.DESC, "name"),
				new Sort.Order(Sort.Direction.ASC, "age"));
	}

	@Test
	void rejectsInvalidSortDirection() {
		assertThatThrownBy(() -> FlexfilterPaginationHelper.fromFilters(params("sort", "name,sideways")))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("sort");
	}

	@Test
	void rejectsInvalidSortShape() {
		assertThatThrownBy(() -> FlexfilterPaginationHelper.fromFilters(params("sort", "name,asc,extra")))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("sort");
	}

	@Test
	void rejectsDisallowedSortField() {
		final FlexfilterConfig config = FlexfilterConfig.builder().allowedSortFields("name").build();

		assertThatThrownBy(() -> FlexfilterPaginationHelper.fromFilters(params("sort", "age"), config))
				.isInstanceOf(FlexfilterException.class).hasMessageContaining("not allowed");
	}

	@Test
	void appliesDefaultSortWhenSortIsMissing() {
		final FlexfilterConfig config = FlexfilterConfig.builder()
				.defaultSort(Sort.by(Sort.Direction.ASC, "name")).build();

		assertThat(FlexfilterPaginationHelper.fromFilters(new HashMap<>(), config).getSort())
				.containsExactly(new Sort.Order(Sort.Direction.ASC, "name"));
	}

	@Test
	void ignoresBlankSortValues() {
		final Pageable pageable = FlexfilterPaginationHelper.fromFilters(params("sort", "", "sort", "  "));

		assertThat(pageable.getSort().isUnsorted()).isTrue();
	}

	private static Map<String, String[]> params(String... keyValues) {
		final Map<String, String[]> params = new HashMap<>();
		for (int i = 0; i < keyValues.length; i += 2) {
			final String key = keyValues[i];
			final String value = keyValues[i + 1];
			final String[] current = params.get(key);
			if (current == null) {
				params.put(key, new String[] { value });
			} else {
				final String[] updated = Arrays.copyOf(current, current.length + 1);
				updated[current.length] = value;
				params.put(key, updated);
			}
		}
		return params;
	}
}
