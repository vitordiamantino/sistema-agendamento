package com.vitordiamantino.agendamento.config;

import java.time.ZoneId;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Fuso horário informado pelo cliente da API: só vale nome IANA de região (America/Sao_Paulo), nunca deslocamento. */
public final class Fuso {

	private Fuso() {
	}

	public static ZoneId de(String nome) {
		if (nome == null || !ZoneId.getAvailableZoneIds().contains(nome)) {
			throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Fuso horário desconhecido");
		}
		return ZoneId.of(nome);
	}
}
