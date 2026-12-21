package com.vitordiamantino.agendamento.agenda;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.TreeSet;

/**
 * Calcula os horários livres de um dia. Função pura: recebe a grade, o que já está ocupado e a hora de agora, e
 * devolve os instantes em que um atendimento pode começar.
 */
public final class Horarios {

	/** De quanto em quanto tempo um atendimento pode começar. */
	public static final int PASSO_MIN = 30;

	public record Janela(LocalTime inicio, LocalTime fim) {
	}

	public record Ocupado(Instant inicio, Instant fim) {
	}

	private Horarios() {
	}

	/**
	 * A grade é escrita na hora local do prestador, então cada horário é convertido para instante no fuso dele, naquele
	 * dia. É isso que faz o cálculo continuar certo em dia de mudança de horário de verão.
	 */
	public static List<Instant> livres(ZoneId fuso, LocalDate dia, List<Janela> janelas, int duracaoMin,
			List<Ocupado> ocupados, Instant agora) {
		Duration duracao = Duration.ofMinutes(duracaoMin);
		TreeSet<Instant> livres = new TreeSet<>();
		for (Janela janela : janelas) {
			Instant fimDaJanela = dia.atTime(janela.fim()).atZone(fuso).toInstant();
			int ultimoMinuto = janela.fim().toSecondOfDay() / 60;
			for (int minuto = janela.inicio().toSecondOfDay() / 60; minuto < ultimoMinuto; minuto += PASSO_MIN) {
				LocalDateTime local = dia.atTime(LocalTime.ofSecondOfDay(minuto * 60L));
				ZonedDateTime noFuso = local.atZone(fuso);
				if (!noFuso.toLocalDateTime().equals(local)) {
					// Hora que não existe: o relógio pulou por cima dela na entrada do horário de verão.
					continue;
				}
				Instant inicio = noFuso.toInstant();
				Instant fim = inicio.plus(duracao);
				if (fim.isAfter(fimDaJanela) || !inicio.isAfter(agora)) {
					continue;
				}
				boolean ocupado = ocupados.stream().anyMatch(o -> inicio.isBefore(o.fim()) && o.inicio().isBefore(fim));
				if (!ocupado) {
					livres.add(inicio);
				}
			}
		}
		return List.copyOf(livres);
	}
}
