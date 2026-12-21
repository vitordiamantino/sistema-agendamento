package com.vitordiamantino.agendamento.agenda;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.vitordiamantino.agendamento.agenda.Horarios.Janela;
import com.vitordiamantino.agendamento.agenda.Horarios.Ocupado;
import com.vitordiamantino.agendamento.auth.UsuarioLogado;
import com.vitordiamantino.agendamento.prestador.DisponibilidadeRepository;
import com.vitordiamantino.agendamento.prestador.Prestador;
import com.vitordiamantino.agendamento.prestador.PrestadorRepository;
import com.vitordiamantino.agendamento.prestador.Servico;
import com.vitordiamantino.agendamento.prestador.ServicoRepository;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** O lado de quem marca: ver prestadores, consultar horários livres, agendar, listar e cancelar. */
@RestController
@RequestMapping("/api")
class AgendaController {

	/** Até quantos dias à frente dá para marcar. Também limita o parâmetro de data que vem na URL. */
	static final int DIAS_A_FRENTE = 60;
	static final int MAXIMO_DE_AGENDAMENTOS_FUTUROS = 10;

	record ServicoPublico(Long id, String nome, int duracaoMin, BigDecimal preco) {
	}

	record PrestadorPublico(Long id, String negocio, String fuso, List<ServicoPublico> servicos) {
	}

	record NovoAgendamento(@NotNull(message = "Escolha o serviço") Long servicoId,
			@NotNull(message = "Escolha o horário") Instant inicio) {
	}

	record AgendamentoResposta(Long id, Instant inicio, Instant fim, StatusAgendamento status, String servico,
			BigDecimal preco, Long prestadorId, String negocio, String fuso, String cliente) {
	}

	private final PrestadorRepository prestadores;
	private final ServicoRepository servicos;
	private final DisponibilidadeRepository disponibilidades;
	private final AgendamentoRepository agendamentos;
	private final JdbcClient jdbc;

	AgendaController(PrestadorRepository prestadores, ServicoRepository servicos,
			DisponibilidadeRepository disponibilidades, AgendamentoRepository agendamentos, JdbcClient jdbc) {
		this.prestadores = prestadores;
		this.servicos = servicos;
		this.disponibilidades = disponibilidades;
		this.agendamentos = agendamentos;
		this.jdbc = jdbc;
	}

	/** Só os prestadores de vitrine aparecem na lista. Os demais são encontrados pelo link que eles mesmos divulgam. */
	@GetMapping("/prestadores")
	List<PrestadorPublico> vitrine() {
		return prestadores.findByVitrineTrueOrderByNegocio().stream().map(this::publico).toList();
	}

	@GetMapping("/prestadores/{id}")
	PrestadorPublico prestador(@PathVariable Long id) {
		return publico(prestadorOu404(id));
	}

	@GetMapping("/prestadores/{id}/horarios")
	List<Instant> horarios(@PathVariable Long id, @RequestParam Long servicoId, @RequestParam LocalDate data) {
		Prestador prestador = prestadorOu404(id);
		Servico servico = servicos.findByIdAndPrestadorId(servicoId, id)
			.filter(Servico::isAtivo)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Serviço não encontrado"));
		Instant agora = Instant.now();
		LocalDate hoje = LocalDate.ofInstant(agora, prestador.getFuso());
		if (data.isBefore(hoje) || data.isAfter(hoje.plusDays(DIAS_A_FRENTE))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Data fora do período de agendamento (até 60 dias)");
		}
		return livres(prestador, servico, data, agora);
	}

	@PostMapping("/agendamentos")
	@ResponseStatus(HttpStatus.CREATED)
	@Transactional
	AgendamentoResposta agendar(@AuthenticationPrincipal UsuarioLogado eu, @Valid @RequestBody NovoAgendamento dados) {
		Servico servico = servicos.findById(dados.servicoId())
			.filter(Servico::isAtivo)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Serviço não encontrado"));
		Prestador prestador = prestadorOu404(servico.getPrestadorId());
		Instant agora = Instant.now();
		// Conferido antes de virar data: um instante absurdo (o ano um bilhão) não cabe em LocalDate.
		if (dados.inicio().isBefore(agora) || dados.inicio().isAfter(agora.plus(DIAS_A_FRENTE + 1, ChronoUnit.DAYS))) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Este horário não está mais disponível");
		}
		// Pedidos do mesmo cliente e pedidos para o mesmo prestador entram em fila até o fim da transação. Sem a fila,
		// dois INSERTs simultâneos no mesmo horário esperam um pelo outro nas constraints de exclusão e o banco derruba
		// um deles por deadlock; e a contagem do limite por cliente seria lida por todos antes de qualquer gravação.
		// Cliente sempre antes de prestador: como ninguém tem os dois papéis, a ordem das travas nunca se cruza.
		travar(eu.id());
		travar(prestador.getUsuarioId());
		LocalDate hoje = LocalDate.ofInstant(agora, prestador.getFuso());
		LocalDate dia = LocalDate.ofInstant(dados.inicio(), prestador.getFuso());
		// O horário pedido precisa ser um dos que o servidor ofereceria agora: dentro da grade, no passo certo, no
		// futuro e sem encostar em outro agendamento. O que vem do front nunca é aceito sem essa conferência.
		if (dia.isAfter(hoje.plusDays(DIAS_A_FRENTE))
				|| !livres(prestador, servico, dia, agora).contains(dados.inicio())) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "Este horário não está mais disponível");
		}
		if (agendamentos.countByClienteIdAndStatusAndInicioAfter(eu.id(), StatusAgendamento.CONFIRMADO,
				agora) >= MAXIMO_DE_AGENDAMENTOS_FUTUROS) {
			throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
					"Limite de 10 agendamentos futuros. Cancele um para marcar outro.");
		}
		Instant fim = dados.inicio().plusSeconds(servico.getDuracaoMin() * 60L);
		try {
			Agendamento novo = agendamentos
				.saveAndFlush(new Agendamento(eu.id(), servico, dados.inicio(), fim));
			return new AgendamentoResposta(novo.getId(), novo.getInicio(), novo.getFim(), novo.getStatus(),
					servico.getNome(), servico.getPreco(), prestador.getUsuarioId(), prestador.getNegocio(),
					prestador.getFuso().getId(), eu.nome());
		}
		catch (DataIntegrityViolationException e) {
			// A fila acima já evita a disputa entre requisições desta API. A constraint de exclusão continua sendo a
			// garantia: qualquer gravação que escape da fila (outra instância, um script, um erro futuro) vira 409.
			boolean doCliente = String.valueOf(e.getMostSpecificCause().getMessage()).contains("agendamento_cliente_livre");
			throw new ResponseStatusException(HttpStatus.CONFLICT, doCliente ? "Você já tem um agendamento neste horário."
					: "Este horário acabou de ser ocupado. Escolha outro.");
		}
	}

	/** O mesmo endereço serve aos dois papéis: cada um vê só os agendamentos de que participa. */
	@GetMapping("/agendamentos")
	List<AgendamentoResposta> meus(@AuthenticationPrincipal UsuarioLogado eu,
			@RequestParam(defaultValue = "false") boolean passados) {
		String periodo = passados ? "a.fim < now() ORDER BY a.inicio DESC" : "a.fim >= now() ORDER BY a.inicio";
		return jdbc.sql("""
				SELECT a.id, a.inicio, a.fim, a.status, a.servico_nome AS servico, a.preco, p.usuario_id AS prestador_id,
				       p.negocio, p.fuso, c.nome AS cliente
				FROM agendamento a
				JOIN prestador p ON p.usuario_id = a.prestador_id
				JOIN usuario c ON c.id = a.cliente_id
				WHERE (a.cliente_id = :eu OR a.prestador_id = :eu) AND
				""" + periodo + " LIMIT 200")
			.param("eu", eu.id())
			.query((rs, i) -> new AgendamentoResposta(rs.getLong("id"), rs.getTimestamp("inicio").toInstant(),
					rs.getTimestamp("fim").toInstant(), StatusAgendamento.valueOf(rs.getString("status")),
					rs.getString("servico"), rs.getBigDecimal("preco"), rs.getLong("prestador_id"),
					rs.getString("negocio"), rs.getString("fuso"), rs.getString("cliente")))
			.list();
	}

	@PostMapping("/agendamentos/{id}/cancelar")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	@Transactional
	void cancelar(@AuthenticationPrincipal UsuarioLogado eu, @PathVariable Long id) {
		Agendamento agendamento = agendamentos.doParticipante(id, eu.id())
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Agendamento não encontrado"));
		if (!agendamento.getInicio().isAfter(Instant.now())) {
			throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Este atendimento já começou");
		}
		agendamento.cancelar();
	}

	private List<Instant> livres(Prestador prestador, Servico servico, LocalDate dia, Instant agora) {
		List<Janela> janelas = disponibilidades
			.findByPrestadorIdAndDiaSemana(prestador.getUsuarioId(), dia.getDayOfWeek().getValue())
			.stream()
			.map(d -> new Janela(d.getInicio(), d.getFim()))
			.toList();
		Instant de = dia.atStartOfDay(prestador.getFuso()).toInstant();
		Instant ate = dia.plusDays(1).atStartOfDay(prestador.getFuso()).toInstant();
		List<Ocupado> ocupados = agendamentos.confirmadosNoPeriodo(prestador.getUsuarioId(), de, ate)
			.stream()
			.map(a -> new Ocupado(a.getInicio(), a.getFim()))
			.toList();
		return Horarios.livres(prestador.getFuso(), dia, janelas, servico.getDuracaoMin(), ocupados, agora);
	}

	/** Trava consultiva do Postgres, solta sozinha no commit ou no rollback. A chave é o id do usuário. */
	private void travar(Long usuarioId) {
		jdbc.sql("SELECT pg_advisory_xact_lock(:id)").param("id", usuarioId).query((rs, i) -> 0).single();
	}

	private Prestador prestadorOu404(Long id) {
		return prestadores.findById(id)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Prestador não encontrado"));
	}

	private PrestadorPublico publico(Prestador p) {
		return new PrestadorPublico(p.getUsuarioId(), p.getNegocio(), p.getFuso().getId(),
				servicos.findByPrestadorIdAndAtivoTrueOrderByNome(p.getUsuarioId())
					.stream()
					.map(s -> new ServicoPublico(s.getId(), s.getNome(), s.getDuracaoMin(), s.getPreco()))
					.toList());
	}
}
