package com.vitordiamantino.agendamento.agenda;

import java.time.Instant;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Agendamento {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private Long prestadorId;
	private Long clienteId;
	private Long servicoId;
	private Instant inicio;
	private Instant fim;
	@Enumerated(EnumType.STRING)
	private StatusAgendamento status = StatusAgendamento.CONFIRMADO;

	protected Agendamento() {
	}

	public Agendamento(Long prestadorId, Long clienteId, Long servicoId, Instant inicio, Instant fim) {
		this.prestadorId = prestadorId;
		this.clienteId = clienteId;
		this.servicoId = servicoId;
		this.inicio = inicio;
		this.fim = fim;
	}

	public void cancelar() {
		this.status = StatusAgendamento.CANCELADO;
	}

	public Long getId() {
		return id;
	}

	public Instant getInicio() {
		return inicio;
	}

	public Instant getFim() {
		return fim;
	}

	public StatusAgendamento getStatus() {
		return status;
	}
}
