package com.vitordiamantino.agendamento.prestador;

import java.time.LocalTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

/** Um trecho da grade semanal: das tantas às tantas, na hora local do prestador, em um dia da semana. */
@Entity
public class Disponibilidade {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private Long prestadorId;
	private int diaSemana;
	private LocalTime inicio;
	private LocalTime fim;

	protected Disponibilidade() {
	}

	public Disponibilidade(Long prestadorId, int diaSemana, LocalTime inicio, LocalTime fim) {
		this.prestadorId = prestadorId;
		this.diaSemana = diaSemana;
		this.inicio = inicio;
		this.fim = fim;
	}

	public int getDiaSemana() {
		return diaSemana;
	}

	public LocalTime getInicio() {
		return inicio;
	}

	public LocalTime getFim() {
		return fim;
	}
}
