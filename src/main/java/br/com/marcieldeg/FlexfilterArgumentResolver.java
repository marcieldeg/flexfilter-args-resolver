package br.com.marcieldeg;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.springframework.core.MethodParameter;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

public class FlexfilterArgumentResolver implements HandlerMethodArgumentResolver {

	private final FlexfilterConfig config;

	public FlexfilterArgumentResolver() {
		this(FlexfilterConfig.defaults());
	}

	public FlexfilterArgumentResolver(FlexfilterConfig config) {
		this.config = Objects.requireNonNull(config, "config");
	}

	@Override
	public boolean supportsParameter(MethodParameter parameter) {
		return Flexfilter.class.isAssignableFrom(parameter.getParameterType());
	}

	@Override
	public Flexfilter<?> resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
			NativeWebRequest webRequest, WebDataBinderFactory binderFactory) throws Exception {
		final Map<String, String[]> params = new HashMap<>(webRequest.getParameterMap());

		final Pageable pageable = FlexfilterPaginationHelper.fromFilters(params, config);
		final Specification<?> specification = FlexfilterSpecification.fromFilters(params, config);

		return new Flexfilter<>(specification, pageable);
	}
}
