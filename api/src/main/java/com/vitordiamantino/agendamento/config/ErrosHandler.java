package com.vitordiamantino.agendamento.config;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Erros dos controladores no formato Problem Details (RFC 9457). O 401 sem sessão e o 403 de CSRF ou de papel saem antes
 * daqui, direto do Spring Security, e o front os trata pelo status.
 */
@RestControllerAdvice
class ErrosHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ErrosHandler.class);

	@Override
	protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		Map<String, String> campos = new LinkedHashMap<>();
		ex.getBindingResult().getFieldErrors().forEach(e -> campos.putIfAbsent(e.getField(), e.getDefaultMessage()));
		ProblemDetail problema = ex.getBody();
		problema.setDetail("Confira os campos destacados");
		problema.setProperty("campos", campos);
		return handleExceptionInternal(ex, problema, headers, status, request);
	}

	// Última barreira: as constraints do banco (UNIQUE, CHECK, chave estrangeira) viram 409 em vez de 500.
	@ExceptionHandler(DataIntegrityViolationException.class)
	ProblemDetail conflito() {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Já existe um registro igual ou ele está em uso");
	}

	// O que ninguém previu também sai como Problem Details: a causa vai para o log, nunca para a resposta.
	@ExceptionHandler(Exception.class)
	ProblemDetail inesperado(Exception ex) {
		log.error("Erro não tratado", ex);
		return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Algo deu errado. Tente de novo.");
	}
}
