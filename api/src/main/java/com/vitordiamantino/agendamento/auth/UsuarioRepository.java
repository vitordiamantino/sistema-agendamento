package com.vitordiamantino.agendamento.auth;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface UsuarioRepository extends JpaRepository<Usuario, Long> {

	Optional<Usuario> findByEmail(String email);

	boolean existsByEmail(String email);

	long countByDemoTrue();

	// As tabelas filhas têm ON DELETE CASCADE, então apagar o usuário leva os dados dele junto.
	@Modifying
	@Query(value = "DELETE FROM usuario WHERE demo AND criado_em < now() - INTERVAL '24 hours'", nativeQuery = true)
	int apagarDemosAntigos();
}
