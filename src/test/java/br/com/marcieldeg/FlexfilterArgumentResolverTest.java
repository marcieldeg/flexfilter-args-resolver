package br.com.marcieldeg;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.context.request.ServletWebRequest;

class FlexfilterArgumentResolverTest {

	@Test
	void supportsFlexfilterParameters() throws Exception {
		final FlexfilterArgumentResolver resolver = new FlexfilterArgumentResolver();

		assertThat(resolver.supportsParameter(filterParameter())).isTrue();
		assertThat(resolver.supportsParameter(otherParameter())).isFalse();
	}

	@Test
	void resolvesDefaultPaginationAndSpecification() throws Exception {
		final MockHttpServletRequest request = new MockHttpServletRequest();
		request.addParameter("page", "1");
		request.addParameter("size", "5");

		final Flexfilter<?> resolved = resolve(request, FlexfilterConfig.defaults());

		assertThat(resolved.getPageable().getPageNumber()).isEqualTo(1);
		assertThat(resolved.getPageable().getPageSize()).isEqualTo(5);
		assertThat(resolved.getSpecification()).isNotNull();
	}

	@Test
	void prefixIgnoresUnrelatedParameters() throws Exception {
		final FlexfilterConfig config = FlexfilterConfig.builder().filterPrefix("filter.")
				.allowedFilterFields("name").build();
		final MockHttpServletRequest request = new MockHttpServletRequest();
		request.addParameter("filter.name", "Alice");
		request.addParameter("lang", "en");

		final Flexfilter<?> resolved = resolve(request, config);

		assertThat(resolved.getSpecification()).isNotNull();
	}

	@Test
	void rejectsDisallowedFilterField() throws Exception {
		final FlexfilterConfig config = FlexfilterConfig.builder().allowedFilterFields("name").build();
		final MockHttpServletRequest request = new MockHttpServletRequest();
		request.addParameter("age", "30");

		assertThatThrownBy(() -> resolve(request, config)).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("not allowed");
	}

	@Test
	void rejectsPageAboveMaximum() throws Exception {
		final FlexfilterConfig config = FlexfilterConfig.builder().maxPage(5).build();
		final MockHttpServletRequest request = new MockHttpServletRequest();
		request.addParameter("page", "6");

		assertThatThrownBy(() -> resolve(request, config)).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("page");
	}

	@Test
	void rejectsSizeAboveMaximum() throws Exception {
		final FlexfilterConfig config = FlexfilterConfig.builder().maxPageSize(10).build();
		final MockHttpServletRequest request = new MockHttpServletRequest();
		request.addParameter("size", "11");

		assertThatThrownBy(() -> resolve(request, config)).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("size");
	}

	@Test
	void rejectsDisallowedSortField() throws Exception {
		final FlexfilterConfig config = FlexfilterConfig.builder().allowedSortFields("name").build();
		final MockHttpServletRequest request = new MockHttpServletRequest();
		request.addParameter("sort", "age,desc");

		assertThatThrownBy(() -> resolve(request, config)).isInstanceOf(FlexfilterException.class)
				.hasMessageContaining("not allowed");
	}

	@Test
	void mapsFlexfilterExceptionToBadRequest() {
		final ResponseStatus annotation = FlexfilterException.class.getAnnotation(ResponseStatus.class);

		assertThat(annotation).isNotNull();
		assertThat(annotation.value()).isEqualTo(HttpStatus.BAD_REQUEST);
	}

	private static Flexfilter<?> resolve(MockHttpServletRequest request, FlexfilterConfig config) throws Exception {
		return new FlexfilterArgumentResolver(config).resolveArgument(filterParameter(), null,
				new ServletWebRequest(request), null);
	}

	private static MethodParameter filterParameter() throws Exception {
		final Method method = Controller.class.getDeclaredMethod("handle", Flexfilter.class);
		return new MethodParameter(method, 0);
	}

	private static MethodParameter otherParameter() throws Exception {
		final Method method = Controller.class.getDeclaredMethod("other", String.class);
		return new MethodParameter(method, 0);
	}

	static class Controller {
		void handle(Flexfilter<Object> filter) {
		}

		void other(String value) {
		}
	}
}
