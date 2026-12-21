package com.vitordiamantino.agendamento.auth;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.vitordiamantino.agendamento.agenda.Agendamento;
import com.vitordiamantino.agendamento.agenda.AgendamentoRepository;
import com.vitordiamantino.agendamento.prestador.Disponibilidade;
import com.vitordiamantino.agendamento.prestador.DisponibilidadeRepository;
import com.vitordiamantino.agendamento.prestador.Prestador;
import com.vitordiamantino.agendamento.prestador.PrestadorRepository;
import com.vitordiamantino.agendamento.prestador.Servico;
import com.vitordiamantino.agendamento.prestador.ServicoRepository;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dados de demonstração. Na subida, garante os prestadores de vitrine (os que o visitante encontra na lista). A cada
 * clique em "testar", cria uma conta descartável, apagada na primeira limpeza depois de 24 horas.
 */
@Component
public class DemoSeeder implements ApplicationRunner {

	private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

	private final UsuarioRepository usuarios;
	private final PrestadorRepository prestadores;
	private final ServicoRepository servicos;
	private final DisponibilidadeRepository disponibilidades;
	private final AgendamentoRepository agendamentos;
	private final PasswordEncoder encoder;

	DemoSeeder(UsuarioRepository usuarios, PrestadorRepository prestadores, ServicoRepository servicos,
			DisponibilidadeRepository disponibilidades, AgendamentoRepository agendamentos, PasswordEncoder encoder) {
		this.usuarios = usuarios;
		this.prestadores = prestadores;
		this.servicos = servicos;
		this.disponibilidades = disponibilidades;
		this.agendamentos = agendamentos;
		this.encoder = encoder;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		// O plano grátis dorme: a instância quase nunca está acordada às 03:15, então a limpeza também roda na subida.
		usuarios.apagarDemosAntigos();
		if (prestadores.existsByVitrineTrue()) {
			return;
		}
		Long navalha = negocio("Barbearia Navalha", SAO_PAULO, true, false);
		servico(navalha, "Corte", 30, "45.00");
		servico(navalha, "Barba", 30, "35.00");
		servico(navalha, "Corte e barba", 60, "70.00");
		grade(navalha, 6, "09:00", "12:00", "13:00", "19:00");

		// Manaus fica uma hora atrás de São Paulo: quem marca de outro fuso vê o horário convertido.
		Long rioNegro = negocio("Estúdio Rio Negro (Manaus)", ZoneId.of("America/Manaus"), true, false);
		servico(rioNegro, "Aula de violão", 60, "90.00");
		servico(rioNegro, "Aula experimental", 30, "0.00");
		grade(rioNegro, 5, "08:00", "12:00", "14:00", "18:00");
	}

	public Usuario cliente() {
		return usuarios.save(new Usuario("Visitante", emailDescartavel(), senhaQueNinguemSabe(), Papel.CLIENTE, true));
	}

	/** Um prestador com serviços, grade e alguns agendamentos nos próximos dias, para a agenda não nascer vazia. */
	@Transactional
	public Usuario prestador() {
		Usuario dono = usuarios
			.save(new Usuario("Visitante", emailDescartavel(), senhaQueNinguemSabe(), Papel.PRESTADOR, true));
		prestadores.save(new Prestador(dono.getId(), "Estúdio de demonstração", SAO_PAULO, false));
		Servico consulta = servico(dono.getId(), "Consulta", 60, "120.00");
		Servico retorno = servico(dono.getId(), "Retorno", 30, "60.00");
		grade(dono.getId(), 5, "09:00", "12:00", "13:00", "18:00");

		Usuario cliente = usuarios
			.save(new Usuario("Marina Duarte", emailDescartavel(), senhaQueNinguemSabe(), Papel.CLIENTE, true));
		List<Agendamento> marcados = new ArrayList<>();
		LocalDate dia = LocalDate.now(SAO_PAULO);
		while (marcados.size() < 6) {
			dia = dia.plusDays(1);
			if (dia.getDayOfWeek().getValue() > 5) {
				continue;
			}
			marcados.add(marcar(cliente.getId(), consulta, dia, "10:00"));
			marcados.add(marcar(cliente.getId(), retorno, dia, "15:30"));
		}
		agendamentos.saveAll(marcados);
		return dono;
	}

	@Scheduled(cron = "0 15 3 * * *")
	@Transactional
	void apagarDemosAntigos() {
		usuarios.apagarDemosAntigos();
	}

	private Long negocio(String nome, ZoneId fuso, boolean vitrine, boolean demo) {
		Usuario dono = usuarios.save(new Usuario(nome, emailDescartavel(), senhaQueNinguemSabe(), Papel.PRESTADOR, demo));
		prestadores.save(new Prestador(dono.getId(), nome, fuso, vitrine));
		return dono.getId();
	}

	private Servico servico(Long prestadorId, String nome, int duracaoMin, String preco) {
		return servicos.save(new Servico(prestadorId, nome, duracaoMin, new BigDecimal(preco)));
	}

	/** Dois turnos por dia, de segunda até o dia informado (5 = sexta, 6 = sábado). */
	private void grade(Long prestadorId, int ateODia, String manhaDe, String manhaAte, String tardeDe, String tardeAte) {
		for (int dia = 1; dia <= ateODia; dia++) {
			disponibilidades
				.save(new Disponibilidade(prestadorId, dia, LocalTime.parse(manhaDe), LocalTime.parse(manhaAte)));
			disponibilidades
				.save(new Disponibilidade(prestadorId, dia, LocalTime.parse(tardeDe), LocalTime.parse(tardeAte)));
		}
	}

	private static Agendamento marcar(Long clienteId, Servico servico, LocalDate dia, String hora) {
		Instant inicio = dia.atTime(LocalTime.parse(hora)).atZone(SAO_PAULO).toInstant();
		return new Agendamento(clienteId, servico, inicio, inicio.plusSeconds(servico.getDuracaoMin() * 60L));
	}

	private static String emailDescartavel() {
		return "demo-" + UUID.randomUUID() + "@encaixe.invalid";
	}

	/** Ninguém entra nestas contas por senha: a sessão é aberta direto pelo botão de demonstração. */
	private String senhaQueNinguemSabe() {
		return encoder.encode(UUID.randomUUID().toString());
	}
}
