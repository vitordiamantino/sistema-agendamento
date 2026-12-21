package com.vitordiamantino.agendamento;

import java.math.BigDecimal;
import java.net.URI;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.vitordiamantino.agendamento.agenda.Agendamento;
import com.vitordiamantino.agendamento.agenda.AgendamentoRepository;
import com.vitordiamantino.agendamento.auth.Papel;
import com.vitordiamantino.agendamento.auth.Usuario;
import com.vitordiamantino.agendamento.auth.UsuarioLogado;
import com.vitordiamantino.agendamento.auth.UsuarioRepository;
import com.vitordiamantino.agendamento.prestador.Disponibilidade;
import com.vitordiamantino.agendamento.prestador.DisponibilidadeRepository;
import com.vitordiamantino.agendamento.prestador.Prestador;
import com.vitordiamantino.agendamento.prestador.PrestadorRepository;
import com.vitordiamantino.agendamento.prestador.Servico;
import com.vitordiamantino.agendamento.prestador.ServicoRepository;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A API pelo HTTP, com Postgres de verdade: conflito de horário, papéis e isolamento entre contas. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AgendamentoApiTest {

	private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

	@Autowired
	MockMvc mvc;

	@Autowired
	UsuarioRepository usuarios;

	@Autowired
	PrestadorRepository prestadores;

	@Autowired
	ServicoRepository servicos;

	@Autowired
	DisponibilidadeRepository disponibilidades;

	@Autowired
	AgendamentoRepository agendamentos;

	@Autowired
	JdbcClient jdbc;

	@Autowired
	ApplicationRunner naSubida;

	// ---------- a regra central: dois agendamentos não ocupam o mesmo horário ----------

	@Test
	void oBancoRecusaDoisAgendamentosSobrepostosDoMesmoPrestador() {
		Servico corte = servicoDeUmNovoPrestador(30);
		Instant dez = proximaSegundaAs("10:00");
		agendamentos.saveAndFlush(marcar(corte, novoCliente(), dez, 30));

		// Começa 15 minutos depois, ainda dentro do atendimento anterior. Vai direto ao repositório, sem passar
		// pela conferência do controller: quem tem que barrar é a constraint.
		assertThatThrownBy(() -> agendamentos.saveAndFlush(marcar(corte, novoCliente(), dez.plusSeconds(900), 30)))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("agendamento_prestador_livre");
	}

	@Test
	void agendamentosEncostadosSaoPermitidos() {
		Servico corte = servicoDeUmNovoPrestador(30);
		Instant dez = proximaSegundaAs("10:00");

		agendamentos.saveAndFlush(marcar(corte, novoCliente(), dez, 30));
		agendamentos.saveAndFlush(marcar(corte, novoCliente(), dez.plusSeconds(1800), 30));

		assertThat(confirmados(corte.getPrestadorId())).isEqualTo(2);
	}

	@Test
	void oMesmoClienteNaoFicaEmDoisLugaresAoMesmoTempo() {
		Usuario cliente = novoCliente();
		Instant dez = proximaSegundaAs("10:00");
		agendamentos.saveAndFlush(marcar(servicoDeUmNovoPrestador(60), cliente, dez, 60));

		assertThatThrownBy(() -> agendamentos.saveAndFlush(marcar(servicoDeUmNovoPrestador(60), cliente, dez, 60)))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("agendamento_cliente_livre");
	}

	// Repetido de propósito: uma rodada só, com a JVM fria, passava mesmo quando a corrida terminava em deadlock.
	@RepeatedTest(10)
	void oitoPedidosSimultaneosPeloMesmoHorarioSoUmConsegue() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Instant dez = proximaSegundaAs("10:00");
		String corpo = "{\"servicoId\":%d,\"inicio\":\"%s\"}".formatted(corte.getId(), dez);
		int pedidos = 8;
		CountDownLatch largada = new CountDownLatch(1);
		List<Future<Integer>> respostas = new ArrayList<>();
		try (ExecutorService fila = Executors.newFixedThreadPool(pedidos)) {
			for (int i = 0; i < pedidos; i++) {
				Usuario cliente = novoCliente();
				respostas.add(fila.submit(() -> {
					largada.await();
					return mvc
						.perform(post("/api/agendamentos").with(logado(cliente))
							.with(csrf())
							.contentType(MediaType.APPLICATION_JSON)
							.content(corpo))
						.andReturn()
						.getResponse()
						.getStatus();
				}));
			}
			largada.countDown();
		}

		List<Integer> status = new ArrayList<>();
		for (Future<Integer> resposta : respostas) {
			status.add(resposta.get());
		}
		assertThat(status).filteredOn(s -> s == 201).hasSize(1);
		assertThat(status).filteredOn(s -> s == 409).hasSize(pedidos - 1);
		assertThat(confirmados(corte.getPrestadorId())).isEqualTo(1);
	}

	@Test
	void horarioAgendadoSaiDaListaECancelarDevolve() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario cliente = novoCliente();
		Instant dez = proximaSegundaAs("10:00");
		String horarios = "/api/prestadores/%d/horarios?servicoId=%d&data=%s".formatted(corte.getPrestadorId(),
				corte.getId(), LocalDate.ofInstant(dez, SAO_PAULO));

		mvc.perform(get(horarios).with(logado(cliente)))
			.andExpect(status().isOk())
			// Grade de 09:00 às 12:00, atendimento de 30 minutos: seis horários.
			.andExpect(jsonPath("$", hasSize(6)))
			.andExpect(jsonPath("$", hasItem(dez.toString())));

		Agendamento marcado = agendamentos.saveAndFlush(marcar(corte, cliente, dez, 30));
		mvc.perform(get(horarios).with(logado(cliente)))
			.andExpect(jsonPath("$", hasSize(5)))
			.andExpect(jsonPath("$", not(hasItem(dez.toString()))));

		mvc.perform(post("/api/agendamentos/" + marcado.getId() + "/cancelar").with(logado(cliente)).with(csrf()))
			.andExpect(status().isNoContent());
		mvc.perform(get(horarios).with(logado(cliente))).andExpect(jsonPath("$", hasSize(6)));
		// O cancelado continua no histórico, e o horário pode ser marcado de novo.
		agendamentos.saveAndFlush(marcar(corte, novoCliente(), dez, 30));
	}

	@Test
	void horarioForaDaGradeOuDoPassoNaoEAceitoMesmoVindoDireto() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario cliente = novoCliente();

		for (String hora : List.of("08:00", "10:10", "11:45", "12:00")) {
			mvc.perform(post("/api/agendamentos").with(logado(cliente))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"servicoId\":%d,\"inicio\":\"%s\"}".formatted(corte.getId(), proximaSegundaAs(hora))))
				.andExpect(status().isConflict());
		}
		// No passado e além dos 60 dias também não.
		for (Instant fora : List.of(Instant.now().minusSeconds(3600), proximaSegundaAs("10:00").plusSeconds(70 * 86400L))) {
			mvc.perform(post("/api/agendamentos").with(logado(cliente))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"servicoId\":%d,\"inicio\":\"%s\"}".formatted(corte.getId(), fora)))
				.andExpect(status().isConflict());
		}
		assertThat(confirmados(corte.getPrestadorId())).isZero();
	}

	@Test
	void dataForaDoPeriodoNaConsultaDeHorariosEhRecusada() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario cliente = novoCliente();
		String base = "/api/prestadores/%d/horarios?servicoId=%d&data=".formatted(corte.getPrestadorId(), corte.getId());

		mvc.perform(get(base + LocalDate.now(SAO_PAULO).minusDays(1)).with(logado(cliente)))
			.andExpect(status().isBadRequest());
		mvc.perform(get(base + LocalDate.now(SAO_PAULO).plusDays(61)).with(logado(cliente)))
			.andExpect(status().isBadRequest());
		mvc.perform(get(base + "9999-12-31").with(logado(cliente))).andExpect(status().isBadRequest());
		mvc.perform(get(base + "amanha").with(logado(cliente))).andExpect(status().isBadRequest());
	}

	// ---------- papéis e isolamento ----------

	@Test
	void semSessaoRespondeNaoAutorizado() throws Exception {
		mvc.perform(get("/api/prestadores")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/agendamentos")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/prestador/servicos")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/auth/me")).andExpect(status().isNoContent());
	}

	@Test
	void escritaSemTokenDeCsrfEhRecusada() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);

		mvc.perform(post("/api/agendamentos").with(logado(novoCliente()))
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"servicoId\":%d,\"inicio\":\"%s\"}".formatted(corte.getId(), proximaSegundaAs("10:00"))))
			.andExpect(status().isForbidden());
	}

	@Test
	void clienteNaoEntraNaAreaDoPrestadorEPrestadorNaoAgenda() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario dono = usuarios.findById(corte.getPrestadorId()).orElseThrow();
		Usuario cliente = novoCliente();

		mvc.perform(get("/api/prestador/servicos").with(logado(cliente))).andExpect(status().isForbidden());
		mvc.perform(put("/api/prestador/disponibilidade").with(logado(cliente))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("[]")).andExpect(status().isForbidden());
		mvc.perform(post("/api/agendamentos").with(logado(dono))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"servicoId\":%d,\"inicio\":\"%s\"}".formatted(corte.getId(), proximaSegundaAs("10:00"))))
			.andExpect(status().isForbidden());
	}

	@Test
	void prestadorNaoAlteraServicoDeOutro() throws Exception {
		Servico corteDaAna = servicoDeUmNovoPrestador(30);
		Usuario bruno = usuarios.findById(servicoDeUmNovoPrestador(30).getPrestadorId()).orElseThrow();
		String corpo = "{\"nome\":\"Invasão\",\"duracaoMin\":30,\"preco\":1.00}";

		mvc.perform(put("/api/prestador/servicos/" + corteDaAna.getId()).with(logado(bruno))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(corpo)).andExpect(status().isNotFound());
		mvc.perform(delete("/api/prestador/servicos/" + corteDaAna.getId()).with(logado(bruno)).with(csrf()))
			.andExpect(status().isNotFound());

		assertThat(servicos.findById(corteDaAna.getId())).get().extracting(Servico::getNome).isEqualTo("Corte");
	}

	@Test
	void soQuemParticipaVeOuCancelaOAgendamento() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario dono = usuarios.findById(corte.getPrestadorId()).orElseThrow();
		Usuario ana = novoCliente();
		Usuario intruso = novoCliente();
		Usuario outroPrestador = usuarios.findById(servicoDeUmNovoPrestador(30).getPrestadorId()).orElseThrow();
		Agendamento daAna = agendamentos.saveAndFlush(marcar(corte, ana, proximaSegundaAs("10:00"), 30));
		String cancelar = "/api/agendamentos/" + daAna.getId() + "/cancelar";

		mvc.perform(get("/api/agendamentos").with(logado(intruso))).andExpect(jsonPath("$", hasSize(0)));
		mvc.perform(get("/api/agendamentos").with(logado(outroPrestador))).andExpect(jsonPath("$", hasSize(0)));
		mvc.perform(post(cancelar).with(logado(intruso)).with(csrf())).andExpect(status().isNotFound());
		mvc.perform(post(cancelar).with(logado(outroPrestador)).with(csrf())).andExpect(status().isNotFound());

		mvc.perform(get("/api/agendamentos").with(logado(ana)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].servico").value("Corte"));
		mvc.perform(get("/api/agendamentos").with(logado(dono)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].cliente").value("Cliente de teste"));
		// O prestador também pode cancelar o que está na agenda dele.
		mvc.perform(post(cancelar).with(logado(dono)).with(csrf())).andExpect(status().isNoContent());
		assertThat(confirmados(corte.getPrestadorId())).isZero();
	}

	@Test
	void gradeSobrepostaOuInvertidaEhRecusadaEAGradeAntigaContinua() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario dono = usuarios.findById(corte.getPrestadorId()).orElseThrow();
		String sobreposta = "[{\"diaSemana\":2,\"inicio\":\"09:00\",\"fim\":\"12:00\"},{\"diaSemana\":2,\"inicio\":\"11:00\",\"fim\":\"13:00\"}]";
		String invertida = "[{\"diaSemana\":2,\"inicio\":\"12:00\",\"fim\":\"09:00\"}]";
		String diaInexistente = "[{\"diaSemana\":8,\"inicio\":\"09:00\",\"fim\":\"12:00\"}]";

		for (String corpo : List.of(sobreposta, invertida)) {
			mvc.perform(put("/api/prestador/disponibilidade").with(logado(dono))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(corpo)).andExpect(status().isUnprocessableEntity());
		}
		mvc.perform(put("/api/prestador/disponibilidade").with(logado(dono))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(diaInexistente)).andExpect(status().isBadRequest());
		mvc.perform(get("/api/prestador/disponibilidade").with(logado(dono)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].diaSemana").value(1));

		mvc.perform(put("/api/prestador/disponibilidade").with(logado(dono))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("[{\"diaSemana\":3,\"inicio\":\"14:00\",\"fim\":\"18:00\"},{\"diaSemana\":2,\"inicio\":\"09:00\",\"fim\":\"12:00\"}]"))
			.andExpect(status().isOk());
		mvc.perform(get("/api/prestador/disponibilidade").with(logado(dono)))
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].diaSemana").value(2));
	}

	@Test
	void servicoComAgendamentoNaoPodeSerApagado() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario dono = usuarios.findById(corte.getPrestadorId()).orElseThrow();
		agendamentos.saveAndFlush(marcar(corte, novoCliente(), proximaSegundaAs("10:00"), 30));

		mvc.perform(delete("/api/prestador/servicos/" + corte.getId()).with(logado(dono)).with(csrf()))
			.andExpect(status().isConflict());
		assertThat(servicos.findById(corte.getId())).isPresent();
	}

	// ---------- cadastro e demonstração ----------

	@Test
	void cadastroDePrestadorCriaOPerfilEFusoInventadoEhRecusado() throws Exception {
		String modelo = "{\"nome\":\"Lia\",\"email\":\"%s\",\"senha\":\"segredo-longo\",\"papel\":\"PRESTADOR\",\"negocio\":\"Ateliê da Lia\",\"fuso\":\"%s\"}";
		String email = UUID.randomUUID() + "@teste.dev";

		mvc.perform(post("/api/auth/cadastro").with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(modelo.formatted(UUID.randomUUID() + "@teste.dev", "Marte/Olympus")))
			.andExpect(status().isUnprocessableEntity());
		mvc.perform(post("/api/auth/cadastro").with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content(modelo.formatted(email, "America/Manaus")))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.papel").value("PRESTADOR"));

		Usuario lia = usuarios.findByEmail(email).orElseThrow();
		assertThat(prestadores.findById(lia.getId())).get().extracting(p -> p.getFuso().getId()).isEqualTo("America/Manaus");
		// O fuso recusado não deixou usuário pela metade no banco.
		assertThat(jdbc.sql("SELECT count(*) FROM usuario u WHERE papel = 'PRESTADOR' AND NOT EXISTS (SELECT 1 FROM prestador p WHERE p.usuario_id = u.id)")
			.query(Long.class)
			.single()).isZero();
	}

	@Test
	void vitrineTemOsDoisNegociosSemeadosEODemoPrestadorNasceComAgenda() throws Exception {
		Usuario cliente = novoCliente();

		mvc.perform(get("/api/prestadores").with(logado(cliente)))
			.andExpect(jsonPath("$", hasSize(2)))
			.andExpect(jsonPath("$[0].negocio").value("Barbearia Navalha"))
			.andExpect(jsonPath("$[0].servicos", hasSize(3)))
			.andExpect(jsonPath("$[1].fuso").value("America/Manaus"));

		MockHttpSession sessao = new MockHttpSession();
		mvc.perform(post("/api/auth/demo?papel=PRESTADOR").with(csrf()).session(sessao))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.papel").value("PRESTADOR"));
		// Três dias úteis, dois atendimentos por dia.
		mvc.perform(get("/api/agendamentos").session(sessao)).andExpect(jsonPath("$", hasSize(6)));
		mvc.perform(get("/api/prestador/servicos").session(sessao)).andExpect(jsonPath("$", hasSize(2)));
	}

	// ---------- achados da revisão ----------

	@RepeatedTest(3)
	void limiteDeDezHorariosFuturosValeTambemComPedidosSimultaneos() throws Exception {
		Usuario cliente = novoCliente();
		int pedidos = 18;
		CountDownLatch largada = new CountDownLatch(1);
		List<Future<Integer>> respostas = new ArrayList<>();
		try (ExecutorService fila = Executors.newFixedThreadPool(pedidos)) {
			for (int i = 0; i < pedidos; i++) {
				// Dezoito horários diferentes, de 09:00 a 17:30, pedidos pela mesma conta ao mesmo tempo. Cada um com um
				// prestador: se fosse o mesmo, a fila dele já bastaria e o teste não provaria a fila do cliente.
				Servico corte = servicoDeUmNovoPrestador(30, "18:00");
				Instant horario = proximaSegundaAs("09:00").plusSeconds(i * 1800L);
				respostas.add(fila.submit(() -> {
					largada.await();
					return agendar(cliente, corte, horario);
				}));
			}
			largada.countDown();
		}

		List<Integer> status = new ArrayList<>();
		for (Future<Integer> resposta : respostas) {
			status.add(resposta.get());
		}
		assertThat(status).filteredOn(s -> s == 201).hasSize(10);
		assertThat(status).filteredOn(s -> s == 422).hasSize(8);
	}

	@Test
	void servicoDesativadoNaoApareceNemPodeSerAgendado() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario cliente = novoCliente();
		corte.atualizar("Corte", 30, new BigDecimal("45.00"), false);
		servicos.saveAndFlush(corte);

		assertThat(agendar(cliente, corte, proximaSegundaAs("10:00"))).isEqualTo(404);
		mvc.perform(get("/api/prestadores/%d/horarios?servicoId=%d&data=%s".formatted(corte.getPrestadorId(),
				corte.getId(), LocalDate.ofInstant(proximaSegundaAs("10:00"), SAO_PAULO)))
			.with(logado(cliente))).andExpect(status().isNotFound());
		mvc.perform(get("/api/prestadores/" + corte.getPrestadorId()).with(logado(cliente)))
			.andExpect(jsonPath("$.servicos", hasSize(0)));
	}

	@Test
	void consultaDeHorariosNaoAceitaServicoDeOutroPrestador() throws Exception {
		Servico daAna = servicoDeUmNovoPrestador(30);
		Servico doBruno = servicoDeUmNovoPrestador(30);

		mvc.perform(get("/api/prestadores/%d/horarios?servicoId=%d&data=%s".formatted(daAna.getPrestadorId(),
				doBruno.getId(), LocalDate.ofInstant(proximaSegundaAs("10:00"), SAO_PAULO)))
			.with(logado(novoCliente()))).andExpect(status().isNotFound());
	}

	@Test
	void atendimentoQueJaComecouNaoPodeSerCancelado() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario cliente = novoCliente();
		Agendamento emCurso = agendamentos
			.saveAndFlush(marcar(corte, cliente, Instant.now().minusSeconds(600), 30));

		mvc.perform(post("/api/agendamentos/" + emCurso.getId() + "/cancelar").with(logado(cliente)).with(csrf()))
			.andExpect(status().isUnprocessableEntity());
		assertThat(confirmados(corte.getPrestadorId())).isEqualTo(1);
	}

	@Test
	void agendamentoCanceladoNaoPrendeOClienteNaqueleHorario() {
		Usuario cliente = novoCliente();
		Instant dez = proximaSegundaAs("10:00");
		Agendamento desistiu = marcar(servicoDeUmNovoPrestador(60), cliente, dez, 60);
		desistiu.cancelar();
		agendamentos.saveAndFlush(desistiu);

		agendamentos.saveAndFlush(marcar(servicoDeUmNovoPrestador(60), cliente, dez, 60));
	}

	@Test
	void soDaParaMarcarAteSessentaDiasAFrente() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		LocalDate ultimoDia = LocalDate.now(SAO_PAULO).plusDays(60);
		for (LocalDate dia : List.of(ultimoDia, ultimoDia.plusDays(1))) {
			disponibilidades.save(new Disponibilidade(corte.getPrestadorId(), dia.getDayOfWeek().getValue(),
					LocalTime.parse("00:00"), LocalTime.parse("01:00")));
		}

		assertThat(agendar(novoCliente(), corte, ultimoDia.atStartOfDay(SAO_PAULO).toInstant())).isEqualTo(201);
		assertThat(agendar(novoCliente(), corte, ultimoDia.plusDays(1).atStartOfDay(SAO_PAULO).toInstant()))
			.isEqualTo(409);
	}

	@Test
	void instanteAbsurdoRespondeConflitoENaoErroInterno() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario cliente = novoCliente();

		assertThat(agendar(cliente, corte, Instant.MAX)).isEqualTo(409);
		assertThat(agendar(cliente, corte, Instant.MIN)).isEqualTo(409);
	}

	@Test
	void gradeComElementoNuloComSegundosOuComTrechosDemaisNoDiaEhRecusada() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario dono = usuarios.findById(corte.getPrestadorId()).orElseThrow();
		String quatroNoDia = "[{\"diaSemana\":2,\"inicio\":\"08:00\",\"fim\":\"09:00\"},{\"diaSemana\":2,\"inicio\":\"10:00\",\"fim\":\"11:00\"},"
				+ "{\"diaSemana\":2,\"inicio\":\"12:00\",\"fim\":\"13:00\"},{\"diaSemana\":2,\"inicio\":\"14:00\",\"fim\":\"15:00\"}]";

		mvc.perform(put("/api/prestador/disponibilidade").with(logado(dono))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("[null]")).andExpect(status().isBadRequest());
		for (String corpo : List.of("[{\"diaSemana\":2,\"inicio\":\"09:00:30\",\"fim\":\"10:00\"}]",
				"[{\"diaSemana\":2,\"inicio\":\"09:00\",\"fim\":\"10:00:59.999999999\"}]", quatroNoDia)) {
			mvc.perform(put("/api/prestador/disponibilidade").with(logado(dono))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content(corpo)).andExpect(status().isUnprocessableEntity());
		}
		mvc.perform(get("/api/prestador/disponibilidade").with(logado(dono)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].diaSemana").value(1));
	}

	@Test
	void sessaoDeContaApagadaNaoViraErroInterno() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario dono = usuarios.findById(corte.getPrestadorId()).orElseThrow();
		usuarios.deleteById(dono.getId());

		mvc.perform(get("/api/prestador").with(logado(dono))).andExpect(status().isUnauthorized());
		mvc.perform(put("/api/prestador").with(logado(dono))
			.with(csrf())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"negocio\":\"Fantasma\",\"fuso\":\"America/Sao_Paulo\"}")).andExpect(status().isUnauthorized());
	}

	@Test
	void nomeEPrecoCombinadosNaoMudamQuandoOServicoEhEditadoDepois() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario cliente = novoCliente();
		assertThat(agendar(cliente, corte, proximaSegundaAs("10:00"))).isEqualTo(201);

		corte.atualizar("Corte premium", 30, new BigDecimal("90.00"), true);
		servicos.saveAndFlush(corte);

		mvc.perform(get("/api/agendamentos").with(logado(cliente)))
			.andExpect(jsonPath("$", hasSize(1)))
			.andExpect(jsonPath("$[0].servico").value("Corte"))
			.andExpect(jsonPath("$[0].preco").value(45.00));
	}

	// ---------- conta ----------

	@Test
	void loginSoEntraComASenhaCertaTrocaOIdDaSessaoENaoGuardaOHash() throws Exception {
		String ip = "203.0.113.21";
		String email = UUID.randomUUID() + "@teste.dev";
		mvc.perform(post("/api/auth/cadastro").with(csrf())
			.header("CF-Connecting-IP", ip)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"nome\":\"Ana\",\"email\":\"%s\",\"senha\":\"segredo-longo\",\"papel\":\"CLIENTE\"}".formatted(email)))
			.andExpect(status().isCreated());
		String login = "{\"email\":\"%s\",\"senha\":\"%s\"}";

		mvc.perform(post("/api/auth/login").with(csrf())
			.header("CF-Connecting-IP", ip)
			.contentType(MediaType.APPLICATION_JSON)
			.content(login.formatted(email, "senha-errada"))).andExpect(status().isUnauthorized());
		mvc.perform(post("/api/auth/login").with(csrf())
			.header("CF-Connecting-IP", ip)
			.contentType(MediaType.APPLICATION_JSON)
			.content(login.formatted("ninguem@teste.dev", "segredo-longo"))).andExpect(status().isUnauthorized());

		MockHttpSession sessao = new MockHttpSession();
		String idAntes = sessao.getId();
		mvc.perform(post("/api/auth/login").with(csrf())
			.header("CF-Connecting-IP", ip)
			.session(sessao)
			.contentType(MediaType.APPLICATION_JSON)
			.content(login.formatted(email, "segredo-longo")))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.email").value(email))
			.andExpect(jsonPath("$.senhaHash").doesNotExist());
		assertThat(sessao.getId()).isNotEqualTo(idAntes);
		SecurityContext contexto = (SecurityContext) sessao.getAttribute("SPRING_SECURITY_CONTEXT");
		assertThat(((UsuarioLogado) contexto.getAuthentication().getPrincipal()).senhaHash()).isNull();
	}

	@Test
	void senhaQuePassaDe72BytesEhRecusadaSemErroInterno() throws Exception {
		String ip = "203.0.113.22";
		String modelo = "{\"nome\":\"Ana\",\"email\":\"%s\",\"senha\":\"%s\",\"papel\":\"CLIENTE\"}";

		// 37 letras "ç" são 37 caracteres e 74 bytes: passam na contagem de caracteres, mas o BCrypt recusa.
		mvc.perform(post("/api/auth/cadastro").with(csrf())
			.header("CF-Connecting-IP", ip)
			.contentType(MediaType.APPLICATION_JSON)
			.content(modelo.formatted(UUID.randomUUID() + "@teste.dev", "ç".repeat(37))))
			.andExpect(status().isUnprocessableEntity());
		mvc.perform(post("/api/auth/cadastro").with(csrf())
			.header("CF-Connecting-IP", ip)
			.contentType(MediaType.APPLICATION_JSON)
			.content(modelo.formatted(UUID.randomUUID() + "@teste.dev", "ç".repeat(36)))).andExpect(status().isCreated());
		// No login a senha longa é só uma senha errada.
		mvc.perform(post("/api/auth/login").with(csrf())
			.header("CF-Connecting-IP", ip)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"ninguem@teste.dev\",\"senha\":\"%s\"}".formatted("ç".repeat(60))))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void apagarContaLevaTudoOQueEhDela() throws Exception {
		Servico corte = servicoDeUmNovoPrestador(30);
		Usuario dono = usuarios.findById(corte.getPrestadorId()).orElseThrow();
		Usuario cliente = novoCliente();
		agendamentos.saveAndFlush(marcar(corte, cliente, proximaSegundaAs("10:00"), 30));

		mvc.perform(delete("/api/auth/conta").with(logado(dono)).with(csrf())).andExpect(status().isNoContent());

		assertThat(usuarios.findById(dono.getId())).isEmpty();
		assertThat(servicos.findById(corte.getId())).isEmpty();
		assertThat(jdbc.sql("SELECT count(*) FROM agendamento WHERE prestador_id = ?")
			.param(dono.getId())
			.query(Long.class)
			.single()).isZero();
		// O cliente que tinha horário com ela continua existindo.
		assertThat(usuarios.findById(cliente.getId())).isPresent();
	}

	@Test
	void limpezaNaSubidaApagaSoContaDeDemonstracaoComMaisDeUmDia() throws Exception {
		Usuario demoAntigo = usuarios
			.save(new Usuario("Visitante", UUID.randomUUID() + "@teste.dev", "{noop}x", Papel.CLIENTE, true));
		Usuario demoNovo = usuarios
			.save(new Usuario("Visitante", UUID.randomUUID() + "@teste.dev", "{noop}x", Papel.CLIENTE, true));
		Usuario realAntigo = novoCliente();
		jdbc.sql("UPDATE usuario SET criado_em = now() - INTERVAL '2 days' WHERE id IN (?, ?)")
			.params(demoAntigo.getId(), realAntigo.getId())
			.update();

		// O plano grátis dorme e quase nunca está acordado na hora da limpeza agendada: ela roda também na subida.
		naSubida.run(new DefaultApplicationArguments());

		assertThat(usuarios.findById(demoAntigo.getId())).isEmpty();
		assertThat(usuarios.findById(demoNovo.getId())).isPresent();
		assertThat(usuarios.findById(realAntigo.getId())).isPresent();
	}

	@Test
	void comOTetoDeContasDeDemonstracaoAtingidoNaoAbreMaisUma() throws Exception {
		jdbc.sql("""
				INSERT INTO usuario (nome, email, senha_hash, papel, demo)
				SELECT 'Teto', 'teto-' || n || '@teste.invalid', '{noop}x', 'CLIENTE', TRUE FROM generate_series(1, 500) n
				""").update();
		try {
			mvc.perform(post("/api/auth/demo").with(csrf()).header("CF-Connecting-IP", "203.0.113.23"))
				.andExpect(status().isTooManyRequests());
		}
		finally {
			jdbc.sql("DELETE FROM usuario WHERE email LIKE 'teto-%@teste.invalid'").update();
		}
	}

	@Test
	void limiteDeTentativasNaoEhContornadoCodificandoALetraDaUrl() throws Exception {
		String ip = "203.0.113.24";
		String corpo = "{\"email\":\"ninguem@teste.dev\",\"senha\":\"qualquer-uma\"}";
		for (int i = 0; i < 20; i++) {
			mvc.perform(post("/api/auth/login").with(csrf())
				.header("CF-Connecting-IP", ip)
				.contentType(MediaType.APPLICATION_JSON)
				.content(corpo)).andExpect(status().isUnauthorized());
		}
		mvc.perform(post("/api/auth/login").with(csrf())
			.header("CF-Connecting-IP", ip)
			.contentType(MediaType.APPLICATION_JSON)
			.content(corpo)).andExpect(status().isTooManyRequests());

		// "%6c" é a letra "l": o Spring decodifica e entrega na mesma rota, então o filtro tem de contar igual.
		mvc.perform(post(URI.create("/api/auth/%6cogin")).with(csrf())
			.header("CF-Connecting-IP", ip)
			.contentType(MediaType.APPLICATION_JSON)
			.content(corpo)).andExpect(status().isTooManyRequests());
	}

	// ---------- apoio ----------

	/** Um prestador novo em São Paulo que atende de segunda, das 09:00 às 12:00, com um serviço "Corte". */
	private Servico servicoDeUmNovoPrestador(int duracaoMin) {
		return servicoDeUmNovoPrestador(duracaoMin, "12:00");
	}

	private Servico servicoDeUmNovoPrestador(int duracaoMin, String fechaAs) {
		Usuario dono = usuarios
			.save(new Usuario("Prestador de teste", UUID.randomUUID() + "@teste.dev", "{noop}x", Papel.PRESTADOR, false));
		prestadores.save(new Prestador(dono.getId(), "Negócio de teste", SAO_PAULO, false));
		disponibilidades.save(new Disponibilidade(dono.getId(), 1, LocalTime.parse("09:00"), LocalTime.parse(fechaAs)));
		return servicos.save(new Servico(dono.getId(), "Corte", duracaoMin, new BigDecimal("45.00")));
	}

	private Usuario novoCliente() {
		return usuarios
			.save(new Usuario("Cliente de teste", UUID.randomUUID() + "@teste.dev", "{noop}x", Papel.CLIENTE, false));
	}

	/** Pede o horário pela API, como o front faz, e devolve o status da resposta. */
	private int agendar(Usuario cliente, Servico servico, Instant inicio) throws Exception {
		return mvc
			.perform(post("/api/agendamentos").with(logado(cliente))
				.with(csrf())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"servicoId\":%d,\"inicio\":\"%s\"}".formatted(servico.getId(), inicio)))
			.andReturn()
			.getResponse()
			.getStatus();
	}

	private static Agendamento marcar(Servico servico, Usuario cliente, Instant inicio, int minutos) {
		return new Agendamento(cliente.getId(), servico, inicio, inicio.plusSeconds(minutos * 60L));
	}

	private static Instant proximaSegundaAs(String hora) {
		return LocalDate.now(SAO_PAULO)
			.with(TemporalAdjusters.next(DayOfWeek.MONDAY))
			.atTime(LocalTime.parse(hora))
			.atZone(SAO_PAULO)
			.toInstant();
	}

	private long confirmados(Long prestadorId) {
		return jdbc.sql("SELECT count(*) FROM agendamento WHERE prestador_id = ? AND status = 'CONFIRMADO'")
			.param(prestadorId)
			.query(Long.class)
			.single();
	}

	private static RequestPostProcessor logado(Usuario usuario) {
		return user(UsuarioLogado.de(usuario));
	}
}
