package br.com.marcieldeg;

import java.util.Objects;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

/**
 * Resultado da resolução de filtros: a specification e o pageable prontos para
 * uso em um repositório Spring Data JPA.
 */
public final class Flexfilter<T> {

	private final Specification<T> specification;
	private final Pageable pageable;

	public Flexfilter(Specification<T> specification, Pageable pageable) {
		this.specification = Objects.requireNonNull(specification, "specification");
		this.pageable = Objects.requireNonNull(pageable, "pageable");
	}

	public static <U> Flexfilter<U> of(Specification<U> specification, Pageable pageable) {
		return new Flexfilter<U>(specification, pageable);
	}

	public Specification<T> getSpecification() {
		return specification;
	}

	public Pageable getPageable() {
		return pageable;
	}
}
