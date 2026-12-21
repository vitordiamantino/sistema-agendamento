import { describe, expect, it } from 'vitest'
import {
  diaNoFuso,
  diaPorExtenso,
  dinheiro,
  duracao,
  hora,
  mesmoRelogio,
  nomeDoFuso,
  proximosDias,
  semana,
} from './datas'

describe('hora', () => {
  it('mostra o mesmo instante na hora de relógio de cada fuso', () => {
    const meioDiaUtc = '2026-12-21T12:00:00Z'
    expect(hora(meioDiaUtc, 'America/Sao_Paulo')).toBe('09:00')
    expect(hora(meioDiaUtc, 'America/Manaus')).toBe('08:00')
    expect(hora(meioDiaUtc, 'Europe/Lisbon')).toBe('12:00')
  })
})

describe('diaNoFuso', () => {
  it('perto da meia-noite, o dia depende de onde a pessoa está', () => {
    const umaEMeiaUtc = '2026-12-22T01:30:00Z'
    expect(diaNoFuso(umaEMeiaUtc, 'UTC')).toBe('2026-12-22')
    expect(diaNoFuso(umaEMeiaUtc, 'America/Sao_Paulo')).toBe('2026-12-21')
  })
})

describe('mesmoRelogio', () => {
  it('compara a hora do relógio, não o nome do fuso', () => {
    const instante = '2026-12-21T12:00:00Z'
    // São Paulo e Buenos Aires têm nomes diferentes e o mesmo relógio; Manaus está uma hora atrás.
    expect(mesmoRelogio(instante, 'America/Sao_Paulo', 'America/Argentina/Buenos_Aires')).toBe(true)
    expect(mesmoRelogio(instante, 'America/Sao_Paulo', 'America/Manaus')).toBe(false)
  })

  it('a mesma hora em dias diferentes não é o mesmo relógio', () => {
    // Kiritimati (UTC+14) e Honolulu (UTC-10) marcam a mesma hora com um dia de diferença.
    expect(mesmoRelogio('2026-12-21T12:00:00Z', 'Pacific/Kiritimati', 'Pacific/Honolulu')).toBe(false)
  })
})

describe('proximosDias', () => {
  it('atravessa a virada de mês e de ano', () => {
    expect(proximosDias(4, 'America/Sao_Paulo', new Date('2026-12-30T15:00:00Z'))).toEqual([
      '2026-12-30',
      '2026-12-31',
      '2027-01-01',
      '2027-01-02',
    ])
  })

  it('não repete nem pula dia na mudança de horário de verão', () => {
    // Nova York: o dia 8 de março de 2026 tem 23 horas e o dia 1º de novembro tem 25.
    // São 23:30 do dia 7: somar 24 horas cairia à 00:30 do dia 9.
    expect(proximosDias(3, 'America/New_York', new Date('2026-03-08T04:30:00Z'))).toEqual([
      '2026-03-07',
      '2026-03-08',
      '2026-03-09',
    ])
    expect(proximosDias(3, 'America/New_York', new Date('2026-10-31T17:00:00Z'))).toEqual([
      '2026-10-31',
      '2026-11-01',
      '2026-11-02',
    ])
  })

  it('começa pelo hoje do fuso pedido, não pelo do navegador', () => {
    const instante = new Date('2026-12-22T01:30:00Z')
    expect(proximosDias(1, 'America/Sao_Paulo', instante)).toEqual(['2026-12-21'])
    expect(proximosDias(1, 'Asia/Tokyo', instante)).toEqual(['2026-12-22'])
  })
})

describe('nomes', () => {
  it('dá nome ao dia sem depender do fuso de quem roda', () => {
    expect(semana('2026-12-21')).toBe('seg')
    expect(diaPorExtenso('2026-12-21')).toBe('segunda-feira, 21 de dezembro')
  })

  it('traduz o fuso para um nome que se lê', () => {
    expect(nomeDoFuso('America/Sao_Paulo')).toBe('Horário de Brasília')
  })
})

describe('dinheiro e duração', () => {
  it('formata em reais e chama zero de grátis', () => {
    expect(dinheiro(45).replace(/\s/g, ' ')).toBe('R$ 45,00')
    expect(dinheiro(0)).toBe('Grátis')
  })

  it('escreve a duração como se fala', () => {
    expect(duracao(30)).toBe('30 min')
    expect(duracao(60)).toBe('1 h')
    expect(duracao(90)).toBe('1 h 30')
  })
})
