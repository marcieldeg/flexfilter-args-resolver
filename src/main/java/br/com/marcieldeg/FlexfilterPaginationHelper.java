package br.com.marcieldeg;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.domain.Sort.Order;

public final class FlexfilterPaginationHelper {

	private FlexfilterPaginationHelper() {
	}

	public static Pageable fromFilters(Map<String, String[]> filters) {
		return fromFilters(filters, FlexfilterConfig.defaults());
	}

	public static Pageable fromFilters(Map<String, String[]> filters, FlexfilterConfig config) {
		Objects.requireNonNull(filters, "filters");
		Objects.requireNonNull(config, "config");

		// copia para não mutar o mapa recebido pelo chamador
		final Map<String, String[]> params = new HashMap<>(filters);

		final int page = removeIntParam(params, "page", config.getDefaultPage(), 0, config.getMaxPage());
		final int size = removeIntParam(params, "size", config.getDefaultPageSize(), 1, config.getMaxPageSize());

		final String[] sortValues = params.remove("sort");
		final List<Order> orderList = new ArrayList<>();
		if (sortValues != null) {
			for (String sortValue : sortValues) {
				if (sortValue == null || sortValue.isBlank())
					continue;
				orderList.add(parseOrder(sortValue, config));
			}
		}

		final Sort sort = orderList.isEmpty() ? config.getDefaultSort() : Sort.by(orderList);
		if (sort == null)
			return PageRequest.of(page, size);
		return PageRequest.of(page, size, sort);
	}

	private static Order parseOrder(String sortValue, FlexfilterConfig config) {
		final String[] sortParts = sortValue.split(",", -1);

		if (sortParts.length == 1) {
			final String property = sortParts[0].trim();
			validateSortProperty(property, sortValue, config);
			return Order.asc(property);
		}

		if (sortParts.length == 2) {
			final String property = sortParts[0].trim();
			final String direction = sortParts[1].trim();
			if (property.isEmpty() || direction.isEmpty())
				throw invalidSort(sortValue);

			validateSortProperty(property, sortValue, config);

			try {
				return new Order(Direction.fromString(direction), property);
			} catch (IllegalArgumentException e) {
				throw new FlexfilterException("Invalid 'sort' value: '" + sortValue
						+ "'. Direction must be 'asc' or 'desc'", e);
			}
		}

		throw invalidSort(sortValue);
	}

	private static void validateSortProperty(String property, String sortValue, FlexfilterConfig config) {
		if (property.isEmpty())
			throw invalidSort(sortValue);
		if (!config.isSortFieldAllowed(property))
			throw new FlexfilterException("Sorting by field '" + property + "' is not allowed");
	}

	private static FlexfilterException invalidSort(String sortValue) {
		return new FlexfilterException("Invalid 'sort' value: '" + sortValue
				+ "'. Expected '<property>' or '<property>,<asc|desc>'");
	}

	private static int removeIntParam(Map<String, String[]> filters, String key, int defaultValue, int min, int max) {
		if (!filters.containsKey(key))
			return defaultValue;

		final String[] values = filters.remove(key);
		if (values == null || values.length == 0 || values[0] == null || values[0].isBlank())
			throw new FlexfilterException("Invalid '" + key + "' value: must be a number");

		final int value;
		try {
			value = Integer.parseInt(values[0].trim());
		} catch (NumberFormatException e) {
			throw new FlexfilterException(
					"Invalid '" + key + "' value: '" + values[0] + "'. Must be a number", e);
		}

		if (value < min)
			throw new FlexfilterException(
					"Invalid '" + key + "' value: " + value + ". Must be greater than or equal to " + min);
		if (value > max)
			throw new FlexfilterException(
					"Invalid '" + key + "' value: " + value + ". Must be less than or equal to " + max);
		return value;
	}
}
