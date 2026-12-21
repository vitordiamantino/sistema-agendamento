package com.vitordiamantino.agendamento.prestador;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ServicoRepository extends JpaRepository<Servico, Long> {

	List<Servico> findByPrestadorIdOrderByNome(Long prestadorId);

	List<Servico> findByPrestadorIdAndAtivoTrueOrderByNome(Long prestadorId);

	// O dono entra na própria consulta: serviço de outro prestador simplesmente não é encontrado.
	Optional<Servico> findByIdAndPrestadorId(Long id, Long prestadorId);
}
