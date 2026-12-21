package com.vitordiamantino.agendamento.agenda;

import java.math.BigDecimal;
import java.time.Instant;

import com.vitordiamantino.agendamento.prestador.Servico;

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
	private String servicoNome;
	private BigDecimal preco;
	private Instant inicio;
	private Instant fim;
	@Enumerated(EnumType.STRING)
	private StatusAgendamento status = StatusAgendamento.CONFIRMADO;

	protected Agendamento() {
	}

	/** Nome e preço são copiados do serviço na hora de marcar: se ele mudar depois, o que foi combinado não muda. */
	public Agendamento(Long clienteId, Servico servico, Instant inicio, Instant fim) {
		this.prestadorId = servico.getPrestadorId();
		this.clienteId = clienteId;
		this.servicoId = servico.getId();
		this.servicoNome = servico.getNome();
		this.preco = servico.getPreco();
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
