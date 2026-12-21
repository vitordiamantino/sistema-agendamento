package com.vitordiamantino.agendamento.prestador;

import java.math.BigDecimal;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Servico {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private Long prestadorId;
	private String nome;
	private int duracaoMin;
	private BigDecimal preco;
	private boolean ativo = true;

	protected Servico() {
	}

	public Servico(Long prestadorId, String nome, int duracaoMin, BigDecimal preco) {
		this.prestadorId = prestadorId;
		atualizar(nome, duracaoMin, preco, true);
	}

	public void atualizar(String nome, int duracaoMin, BigDecimal preco, boolean ativo) {
		this.nome = nome;
		this.duracaoMin = duracaoMin;
		this.preco = preco;
		this.ativo = ativo;
	}

	public Long getId() {
		return id;
	}

	public Long getPrestadorId() {
		return prestadorId;
	}

	public String getNome() {
		return nome;
	}

	public int getDuracaoMin() {
		return duracaoMin;
	}

	public BigDecimal getPreco() {
		return preco;
	}

	public boolean isAtivo() {
		return ativo;
	}
}
