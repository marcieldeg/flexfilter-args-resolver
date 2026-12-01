package br.com.marcieldeg;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Erro de entrada do cliente (filtro, paginação ou ordenação inválidos).
 * Resulta em HTTP 400 quando propagado por um controller Spring MVC.
 */
@ResponseStatus(HttpStatus.BAD_REQUEST)
public class FlexfilterException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public FlexfilterException(String message) {
		super(message);
	}

	public FlexfilterException(String message, Throwable cause) {
		super(message, cause);
	}
}
