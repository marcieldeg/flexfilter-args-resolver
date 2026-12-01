package br.com.marcieldeg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;

class FlexfilterConfigTest {

	@Test
	void allowsEverythingByDefault() {
		final FlexfilterConfig config = FlexfilterConfig.defaults();

		assertThat(config.isFilterFieldAllowed("anything")).isTrue();
		assertThat(config.isSortFieldAllowed("anything")).isTrue();
		assertThat(config.getFilterPrefix()).isNull();
	}

	@Test
	void emptyAllowlistDeniesEverything() {
		final FlexfilterConfig config = FlexfilterConfig.builder().allowedFilterFields().build();

		assertThat(config.isFilterFieldAllowed("name")).isFalse();
	}

	@Test
	void sortFieldsDefaultToFilterFields() {
		final FlexfilterConfig config = FlexfilterConfig.builder().allowedFilterFields("name").build();

		assertThat(config.isSortFieldAllowed("name")).isTrue();
		assertThat(config.isSortFieldAllowed("age")).isFalse();
	}

	@Test
	void explicitSortFieldsOverrideFilterFields() {
		final FlexfilterConfig config = FlexfilterConfig.builder().allowedFilterFields("name")
				.allowedSortFields("age").build();

		assertThat(config.isFilterFieldAllowed("name")).isTrue();
		assertThat(config.isSortFieldAllowed("name")).isFalse();
		assertThat(config.isSortFieldAllowed("age")).isTrue();
	}

	@Test
	void blankPrefixIsTreatedAsAbsent() {
		assertThat(FlexfilterConfig.builder().filterPrefix("  ").build().getFilterPrefix()).isNull();
	}

	@Test
	void rejectsDefaultSortOutsideAllowlist() {
		assertThatThrownBy(() -> FlexfilterConfig.builder().allowedSortFields("name")
				.defaultSort(Sort.by("age")).build()).isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("allowedSortFields");
	}

	@Test
	void supportsCustomConverters() {
		final FlexfilterConfig config = FlexfilterConfig.builder()
				.converter(URI.class, URI::create).build();

		assertThat(config.convert("https://example.com", URI.class))
				.isEqualTo(URI.create("https://example.com"));
	}

	@Test
	void convertsJavaUtilDateFromIsoDate() {
		final FlexfilterConfig config = FlexfilterConfig.defaults();
		final Date expected = Date.from(LocalDate.of(2024, 1, 31)
				.atStartOfDay(ZoneId.systemDefault()).toInstant());

		assertThat(config.convert("2024-01-31", Date.class)).isEqualTo(expected);
	}
}
