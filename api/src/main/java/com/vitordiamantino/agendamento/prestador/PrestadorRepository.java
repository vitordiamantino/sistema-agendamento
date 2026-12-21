package com.vitordiamantino.agendamento.prestador;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PrestadorRepository extends JpaRepository<Prestador, Long> {

	List<Prestador> findByVitrineTrueOrderByNegocio();

	boolean existsByVitrineTrue();
}
