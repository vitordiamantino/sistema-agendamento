package com.vitordiamantino.agendamento.config;

import org.junit.jupiter.api.Test;

import org.springframework.http.ProblemDetail;

import static org.assertj.core.api.Assertions.assertThat;

class ErrosHandlerTest {

	@Test
	void erroInesperadoSaiComoProblemDetailSemODetalheInterno() {
		ProblemDetail problema = new ErrosHandler().inesperado(new IllegalStateException("tabela usuario, coluna senha_hash"));

		assertThat(problema.getStatus()).isEqualTo(500);
		assertThat(problema.getDetail()).doesNotContain("senha_hash");
	}
}
