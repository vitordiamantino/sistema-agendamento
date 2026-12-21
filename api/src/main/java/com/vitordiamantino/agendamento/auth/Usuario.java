package com.vitordiamantino.agendamento.auth;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class Usuario {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;
	private String nome;
	private String email;
	private String senhaHash;
	@Enumerated(EnumType.STRING)
	private Papel papel;
	private boolean demo;

	protected Usuario() {
	}

	public Usuario(String nome, String email, String senhaHash, Papel papel, boolean demo) {
		this.nome = nome;
		this.email = email;
		this.senhaHash = senhaHash;
		this.papel = papel;
		this.demo = demo;
	}

	public Long getId() {
		return id;
	}

	public String getNome() {
		return nome;
	}

	public String getEmail() {
		return email;
	}

	public String getSenhaHash() {
		return senhaHash;
	}

	public Papel getPapel() {
		return papel;
	}

	public boolean isDemo() {
		return demo;
	}
}
