// Datas e horas da interface. A API só fala em instantes UTC; aqui eles viram hora de relógio no fuso de quem lê.

export function fusoDoNavegador(): string {
  return Intl.DateTimeFormat().resolvedOptions().timeZone
}

/** "09:30" no fuso pedido. */
export function hora(instante: string, fuso: string): string {
  return new Intl.DateTimeFormat('pt-BR', { hour: '2-digit', minute: '2-digit', timeZone: fuso }).format(
    new Date(instante),
  )
}

/** Dia do calendário (AAAA-MM-DD) em que o instante cai naquele fuso. */
export function diaNoFuso(instante: string | Date, fuso: string): string {
  // O formato canadense já sai em AAAA-MM-DD.
  return new Intl.DateTimeFormat('en-CA', { timeZone: fuso, year: 'numeric', month: '2-digit', day: '2-digit' }).format(
    new Date(instante),
  )
}

/** Se dois lugares marcam o mesmo dia e a mesma hora naquele instante. Nomes de fuso diferentes podem coincidir. */
export function mesmoRelogio(instante: string, umFuso: string, outroFuso: string): boolean {
  return (
    hora(instante, umFuso) === hora(instante, outroFuso) &&
    diaNoFuso(instante, umFuso) === diaNoFuso(instante, outroFuso)
  )
}

/** Os próximos dias do calendário daquele fuso, começando por hoje. A conta é feita em UTC, onde todo dia tem 24h. */
export function proximosDias(quantos: number, fuso: string, agora = new Date()): string[] {
  const [ano, mes, dia] = diaNoFuso(agora, fuso).split('-').map(Number)
  return Array.from({ length: quantos }, (_, i) => new Date(Date.UTC(ano, mes - 1, dia + i)).toISOString().slice(0, 10))
}

// Um dia de calendário não tem fuso: para dar nome a ele, o meio-dia em UTC cai no mesmo dia em qualquer lugar.
function partesDoDia(dia: string, opcoes: Intl.DateTimeFormatOptions): string {
  return new Intl.DateTimeFormat('pt-BR', { ...opcoes, timeZone: 'UTC' }).format(new Date(`${dia}T12:00:00Z`))
}

/** "seg", "ter"... */
export function semana(dia: string): string {
  return partesDoDia(dia, { weekday: 'short' }).replace('.', '')
}

/** "segunda-feira, 21 de dezembro" */
export function diaPorExtenso(dia: string): string {
  return partesDoDia(dia, { weekday: 'long', day: 'numeric', month: 'long' })
}

/** "Horário de Brasília" para America/Sao_Paulo. */
export function nomeDoFuso(fuso: string): string {
  const partes = new Intl.DateTimeFormat('pt-BR', { timeZone: fuso, timeZoneName: 'longGeneric' }).formatToParts(
    new Date(),
  )
  // O nome genérico vem como "Horário Padrão de Brasília"; sem o "Padrão" ele se lê melhor.
  return partes.find((parte) => parte.type === 'timeZoneName')?.value.replace(' Padrão', '') ?? fuso
}

const REAIS = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })

export function dinheiro(valor: number): string {
  return valor === 0 ? 'Grátis' : REAIS.format(valor)
}

/** 30 vira "30 min"; 90 vira "1 h 30". */
export function duracao(minutos: number): string {
  if (minutos < 60) return `${minutos} min`
  const resto = minutos % 60
  return resto === 0 ? `${minutos / 60} h` : `${Math.floor(minutos / 60)} h ${resto}`
}
