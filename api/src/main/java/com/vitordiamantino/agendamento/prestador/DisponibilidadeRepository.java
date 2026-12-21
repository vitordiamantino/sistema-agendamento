package com.vitordiamantino.agendamento.prestador;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface DisponibilidadeRepository extends JpaRepository<Disponibilidade, Long> {

	List<Disponibilidade> findByPrestadorIdOrderByDiaSemanaAscInicioAsc(Long prestadorId);

	List<Disponibilidade> findByPrestadorIdAndDiaSemana(Long prestadorId, int diaSemana);

	void deleteByPrestadorId(Long prestadorId);
}
