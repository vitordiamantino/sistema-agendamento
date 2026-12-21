package com.vitordiamantino.agendamento.prestador;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;

import com.vitordiamantino.agendamento.auth.UsuarioLogado;
import com.vitordiamantino.agendamento.config.Fuso;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** O lado de quem atende: perfil, serviços e grade semanal. O SecurityConfig só deixa o papel PRESTADOR chegar aqui. */
@RestController
@RequestMapping("/api/prestador")
class PrestadorController {

	private static final int MAXIMO_DE_SERVICOS = 30;
	private static final int MAXIMO_DE_JANELAS = 21;
	private static final int MAXIMO_DE_JANELAS_POR_DIA = 3;

	record Perfil(@NotBlank(message = "Informe o nome do negócio") @Size(max = 80, message = "Até 80 caracteres") String negocio,
			@NotBlank(message = "Informe o fuso horário") String fuso) {
	}

	record ServicoEntrada(@NotBlank(message = "Informe o nome") @Size(max = 60, message = "Até 60 caracteres") String nome,
			@NotNull(message = "Informe a duração") @Min(value = 10, message = "No mínimo 10 minutos") @Max(value = 480,
					message = "No máximo 8 horas") Integer duracaoMin,
			@NotNull(message = "Informe o preço") @DecimalMin(value = "0", message = "O preço não pode ser negativo") @Digits(
					integer = 8, fraction = 2, message = "Preço com até 2 casas decimais") BigDecimal preco,
			Boolean ativo) {
	}

	record ServicoResposta(Long id, String nome, int duracaoMin, BigDecimal preco, boolean ativo) {
		static ServicoResposta de(Servico s) {
			return new ServicoResposta(s.getId(), s.getNome(), s.getDuracaoMin(), s.getPreco(), s.isAtivo());
		}
	}

	record Janela(@NotNull @Min(1) @Max(7) Integer diaSemana, @NotNull LocalTime inicio, @NotNull LocalTime fim) {
	}

	private final PrestadorRepository prestadores;
	private final ServicoRepository servicos;
	private final DisponibilidadeRepository disponibilidades;

	PrestadorController(PrestadorRepository prestadores, ServicoRepository servicos,
			DisponibilidadeRepository disponibilidades) {
		this.prestadores = prestadores;
		this.servicos = servicos;
		this.disponibilidades = disponibilidades;
	}

	@GetMapping
	Perfil perfil(@AuthenticationPrincipal UsuarioLogado eu) {
		Prestador p = meuPerfil(eu);
		return new Perfil(p.getNegocio(), p.getFuso().getId());
	}

	@PutMapping
	@Transactional
	Perfil atualizarPerfil(@AuthenticationPrincipal UsuarioLogado eu, @Valid @RequestBody Perfil dados) {
		Prestador p = meuPerfil(eu);
		p.atualizar(dados.negocio().trim(), Fuso.de(dados.fuso()));
		return new Perfil(p.getNegocio(), p.getFuso().getId());
	}

	@GetMapping("/servicos")
	List<ServicoResposta> servicos(@AuthenticationPrincipal UsuarioLogado eu) {
		return servicos.findByPrestadorIdOrderByNome(eu.id()).stream().map(ServicoResposta::de).toList();
	}

	@PostMapping("/servicos")
	@ResponseStatus(HttpStatus.CREATED)
	ServicoResposta criarServico(@AuthenticationPrincipal UsuarioLogado eu, @Valid @RequestBody ServicoEntrada dados) {
		if (servicos.findByPrestadorIdOrderByNome(eu.id()).size() >= MAXIMO_DE_SERVICOS) {
			throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Limite de 30 serviços por prestador");
		}
		return ServicoResposta
			.de(servicos.save(new Servico(eu.id(), dados.nome().trim(), dados.duracaoMin(), dados.preco())));
	}

	@PutMapping("/servicos/{id}")
	@Transactional
	ServicoResposta editarServico(@AuthenticationPrincipal UsuarioLogado eu, @PathVariable Long id,
			@Valid @RequestBody ServicoEntrada dados) {
		Servico s = meuServico(eu, id);
		s.atualizar(dados.nome().trim(), dados.duracaoMin(), dados.preco(), !Boolean.FALSE.equals(dados.ativo()));
		return ServicoResposta.de(servicos.saveAndFlush(s));
	}

	/** Serviço que já tem agendamento não some: a chave estrangeira recusa e a API responde 409. Dá para desativar. */
	@DeleteMapping("/servicos/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void apagarServico(@AuthenticationPrincipal UsuarioLogado eu, @PathVariable Long id) {
		servicos.delete(meuServico(eu, id));
	}

	@GetMapping("/disponibilidade")
	List<Janela> disponibilidade(@AuthenticationPrincipal UsuarioLogado eu) {
		return disponibilidades.findByPrestadorIdOrderByDiaSemanaAscInicioAsc(eu.id())
			.stream()
			.map(d -> new Janela(d.getDiaSemana(), d.getInicio(), d.getFim()))
			.toList();
	}

	/** A grade é trocada inteira de uma vez, na mesma transação: ou vale a nova, ou continua a antiga. */
	@PutMapping("/disponibilidade")
	@Transactional
	List<Janela> definirDisponibilidade(@AuthenticationPrincipal UsuarioLogado eu,
			@RequestBody @Size(max = MAXIMO_DE_JANELAS, message = "Até 21 trechos na semana") List<@Valid @NotNull Janela> janelas) {
		List<Janela> ordenadas = janelas.stream()
			.sorted(Comparator.comparing(Janela::diaSemana).thenComparing(Janela::inicio))
			.toList();
		for (int i = 0; i < ordenadas.size(); i++) {
			Janela atual = ordenadas.get(i);
			// A grade anda de minuto em minuto: com segundos, o primeiro horário oferecido cairia antes da abertura.
			if (!atual.inicio().equals(atual.inicio().truncatedTo(ChronoUnit.MINUTES))
					|| !atual.fim().equals(atual.fim().truncatedTo(ChronoUnit.MINUTES))) {
				throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Use horas e minutos inteiros");
			}
			// A lista está em ordem de dia: se o trecho três posições atrás é do mesmo dia, este é o quarto.
			if (i >= MAXIMO_DE_JANELAS_POR_DIA
					&& ordenadas.get(i - MAXIMO_DE_JANELAS_POR_DIA).diaSemana().equals(atual.diaSemana())) {
				throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Até 3 trechos por dia");
			}
			if (!atual.fim().isAfter(atual.inicio())) {
				throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "O fim precisa ser depois do início");
			}
			if (i > 0 && ordenadas.get(i - 1).diaSemana().equals(atual.diaSemana())
					&& ordenadas.get(i - 1).fim().isAfter(atual.inicio())) {
				throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
						"Dois trechos do mesmo dia estão sobrepostos");
			}
		}
		disponibilidades.deleteByPrestadorId(eu.id());
		disponibilidades.flush();
		disponibilidades.saveAll(ordenadas.stream()
			.map(j -> new Disponibilidade(eu.id(), j.diaSemana(), j.inicio(), j.fim()))
			.toList());
		return ordenadas;
	}

	/** A sessão pode sobreviver à conta (apagada em outro aparelho): aí a resposta é 401, e não um erro interno. */
	private Prestador meuPerfil(UsuarioLogado eu) {
		return prestadores.findById(eu.id())
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sessão encerrada"));
	}

	private Servico meuServico(UsuarioLogado eu, Long id) {
		return servicos.findByIdAndPrestadorId(id, eu.id())
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Serviço não encontrado"));
	}
}
