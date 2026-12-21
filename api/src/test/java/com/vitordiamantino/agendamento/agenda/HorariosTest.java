package com.vitordiamantino.agendamento.agenda;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import com.vitordiamantino.agendamento.agenda.Horarios.Janela;
import com.vitordiamantino.agendamento.agenda.Horarios.Ocupado;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class HorariosTest {

	private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");
	private static final ZoneId NOVA_YORK = ZoneId.of("America/New_York");
	private static final LocalDate DIA = LocalDate.of(2027, 3, 10);
	private static final Instant ONTEM = Instant.parse("2027-03-09T00:00:00Z");

	private static List<Janela> das(String inicio, String fim) {
		return List.of(new Janela(LocalTime.parse(inicio), LocalTime.parse(fim)));
	}

	private static List<String> horas(List<Instant> instantes, ZoneId fuso) {
		return instantes.stream().map(i -> i.atZone(fuso).toLocalTime().toString()).toList();
	}

	@Test
	void geraUmHorarioACadaMeiaHoraEnquantoOAtendimentoCabeNaJanela() {
		List<Instant> livres = Horarios.livres(SAO_PAULO, DIA, das("09:00", "11:00"), 60, List.of(), ONTEM);

		// 10:30 fica de fora: um atendimento de 60 minutos terminaria às 11:30, depois do fim da janela.
		assertThat(horas(livres, SAO_PAULO)).containsExactly("09:00", "09:30", "10:00");
		// São Paulo está 3 horas atrás de UTC: 09:00 de lá é 12:00 UTC.
		assertThat(livres.getFirst()).isEqualTo(Instant.parse("2027-03-10T12:00:00Z"));
	}

	@Test
	void tiraOQueEncostaEmAgendamentoExistenteMasAceitaComecarQuandoOOutroTermina() {
		Ocupado dasDezAsOnze = new Ocupado(Instant.parse("2027-03-10T13:00:00Z"), Instant.parse("2027-03-10T14:00:00Z"));

		List<Instant> livres = Horarios.livres(SAO_PAULO, DIA, das("09:00", "12:00"), 30, List.of(dasDezAsOnze), ONTEM);

		assertThat(horas(livres, SAO_PAULO)).containsExactly("09:00", "09:30", "11:00", "11:30");
	}

	@Test
	void atendimentoLongoNaoCabeNoBuracoEntreDoisAgendamentos() {
		Ocupado dasDezAsOnze = new Ocupado(Instant.parse("2027-03-10T13:00:00Z"), Instant.parse("2027-03-10T14:00:00Z"));

		List<Instant> livres = Horarios.livres(SAO_PAULO, DIA, das("09:00", "12:00"), 60, List.of(dasDezAsOnze), ONTEM);

		// 09:30 terminaria às 10:30, por cima do agendamento das 10:00.
		assertThat(horas(livres, SAO_PAULO)).containsExactly("09:00", "11:00");
	}

	@Test
	void naoOfereceHorarioQueJaPassou() {
		Instant dezEQuinze = Instant.parse("2027-03-10T13:15:00Z");

		List<Instant> livres = Horarios.livres(SAO_PAULO, DIA, das("09:00", "11:00"), 30, List.of(), dezEQuinze);

		assertThat(horas(livres, SAO_PAULO)).containsExactly("10:30");
	}

	@Test
	void diaSemJanelaNaoTemHorario() {
		assertThat(Horarios.livres(SAO_PAULO, DIA, List.of(), 30, List.of(), ONTEM)).isEmpty();
	}

	@Test
	void janelasQueSeSobrepoemNaoRepetemHorario() {
		List<Janela> janelas = List.of(new Janela(LocalTime.parse("09:00"), LocalTime.parse("10:00")),
				new Janela(LocalTime.parse("09:30"), LocalTime.parse("10:30")));

		assertThat(horas(Horarios.livres(SAO_PAULO, DIA, janelas, 30, List.of(), ONTEM), SAO_PAULO))
			.containsExactly("09:00", "09:30", "10:00");
	}

	@Test
	void naEntradaDoHorarioDeVeraoAHoraQueNaoExisteFicaDeFora() {
		// Em Nova York, 8 de março de 2026: o relógio pula de 02:00 direto para 03:00.
		LocalDate entrada = LocalDate.of(2026, 3, 8);
		Instant antes = Instant.parse("2026-03-07T00:00:00Z");

		List<Instant> livres = Horarios.livres(NOVA_YORK, entrada, das("01:00", "04:00"), 30, List.of(), antes);

		assertThat(horas(livres, NOVA_YORK)).containsExactly("01:00", "01:30", "03:00", "03:30");
		// 01:30 e 03:00 são vizinhos no relógio de verdade: só 30 minutos de diferença.
		assertThat(livres.get(2)).isEqualTo(livres.get(1).plusSeconds(1800));
	}

	@Test
	void janelaInteiraDentroDaHoraQueNaoExisteNaoOfereceNada() {
		// Das 02:00 às 02:30 de 8 de março de 2026 em Nova York: esse trecho do relógio simplesmente não acontece.
		LocalDate entrada = LocalDate.of(2026, 3, 8);
		Instant antes = Instant.parse("2026-03-07T00:00:00Z");

		assertThat(Horarios.livres(NOVA_YORK, entrada, das("02:00", "02:30"), 30, List.of(), antes)).isEmpty();
	}

	@Test
	void horarioQueComecaExatamenteAgoraJaNaoEOferecido() {
		Instant dezEmPonto = Instant.parse("2027-03-10T13:00:00Z");

		List<Instant> livres = Horarios.livres(SAO_PAULO, DIA, das("10:00", "11:00"), 30, List.of(), dezEmPonto);

		assertThat(horas(livres, SAO_PAULO)).containsExactly("10:30");
	}

	@Test
	void naSaidaDoHorarioDeVeraoAHoraRepetidaNaoGeraHorarioDuplicado() {
		// Em Nova York, 1º de novembro de 2026: o relógio volta de 02:00 para 01:00, e a 01:00 acontece duas vezes.
		LocalDate saida = LocalDate.of(2026, 11, 1);
		Instant antes = Instant.parse("2026-10-31T00:00:00Z");

		List<Instant> livres = Horarios.livres(NOVA_YORK, saida, das("00:00", "03:00"), 30, List.of(), antes);

		assertThat(horas(livres, NOVA_YORK)).containsExactly("00:00", "00:30", "01:00", "01:30", "02:00", "02:30");
		assertThat(livres).doesNotHaveDuplicates().isSorted();
	}

	@Test
	void janelaQueVaiAteOFimDoDiaTermina() {
		List<Instant> livres = Horarios.livres(SAO_PAULO, DIA, das("23:00", "23:59"), 30, List.of(), ONTEM);

		assertThat(horas(livres, SAO_PAULO)).containsExactly("23:00");
	}
}
