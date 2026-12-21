package com.vitordiamantino.agendamento.agenda;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface AgendamentoRepository extends JpaRepository<Agendamento, Long> {

	/** O que já está marcado e encosta no período: é o que tira horário da lista de livres. */
	@Query("""
			SELECT a FROM Agendamento a
			WHERE a.prestadorId = :prestadorId AND a.status = com.vitordiamantino.agendamento.agenda.StatusAgendamento.CONFIRMADO
			  AND a.inicio < :ate AND a.fim > :de
			""")
	List<Agendamento> confirmadosNoPeriodo(Long prestadorId, Instant de, Instant ate);

	long countByClienteIdAndStatusAndInicioAfter(Long clienteId, StatusAgendamento status, Instant depoisDe);

	// Só quem participa do agendamento o encontra: o cliente que marcou ou o prestador que atende.
	@Query("SELECT a FROM Agendamento a WHERE a.id = :id AND (a.clienteId = :usuarioId OR a.prestadorId = :usuarioId)")
	Optional<Agendamento> doParticipante(Long id, Long usuarioId);
}
