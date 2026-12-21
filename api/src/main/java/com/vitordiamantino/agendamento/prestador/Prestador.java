package com.vitordiamantino.agendamento.prestador;

import java.time.ZoneId;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

/** Perfil de quem atende. A chave é o próprio id do usuário. */
@Entity
public class Prestador {

	@Id
	private Long usuarioId;
	private String negocio;
	private String fuso;
	private boolean vitrine;

	protected Prestador() {
	}

	public Prestador(Long usuarioId, String negocio, ZoneId fuso, boolean vitrine) {
		this.usuarioId = usuarioId;
		this.negocio = negocio;
		this.fuso = fuso.getId();
		this.vitrine = vitrine;
	}

	public void atualizar(String negocio, ZoneId fuso) {
		this.negocio = negocio;
		this.fuso = fuso.getId();
	}

	public Long getUsuarioId() {
		return usuarioId;
	}

	public String getNegocio() {
		return negocio;
	}

	public ZoneId getFuso() {
		return ZoneId.of(fuso);
	}

	public boolean isVitrine() {
		return vitrine;
	}
}
