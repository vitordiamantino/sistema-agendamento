import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router-dom'
import { useEu } from '../App'
import { Aviso, Botao, Cabecalho, Dialogo, Esqueleto, Falha, Vazio } from '../components/ui'
import { type Agendamento, api, ErroApi, type PrestadorPublico } from '../lib/api'
import {
  diaNoFuso,
  diaPorExtenso,
  dinheiro,
  duracao,
  fusoDoNavegador,
  hora,
  mesmoRelogio,
  nomeDoFuso,
  proximosDias,
  semana,
} from '../lib/datas'

const DIAS_NA_TELA = 14

export function Agendar() {
  const { id } = useParams()
  const eu = useEu()
  const cliente = useQueryClient()
  const navegar = useNavigate()
  const meuFuso = fusoDoNavegador()

  const prestador = useQuery({
    queryKey: ['prestador', id],
    queryFn: () => api<PrestadorPublico>(`/prestadores/${id}`),
  })
  const [servicoEscolhido, setServicoEscolhido] = useState<number>()
  const [diaEscolhido, setDiaEscolhido] = useState<string>()
  /** O horário (instante) esperando confirmação no diálogo. */
  const [horario, setHorario] = useState<string>()

  const servico = prestador.data?.servicos.find((s) => s.id === servicoEscolhido) ?? prestador.data?.servicos[0]
  // Os dias são os do calendário do prestador: é lá que a grade semanal vale.
  const dias = prestador.data ? proximosDias(DIAS_NA_TELA, prestador.data.fuso) : []
  const dia = diaEscolhido ?? dias[0]

  const horarios = useQuery({
    queryKey: ['horarios', id, servico?.id, dia],
    queryFn: () => api<string[]>(`/prestadores/${id}/horarios?servicoId=${servico?.id}&data=${dia}`),
    enabled: !!servico && !!dia,
    // Ao trocar de dia, os horários antigos ficam esmaecidos até os novos chegarem: a tela não pula.
    placeholderData: keepPreviousData,
  })

  const agendar = useMutation({
    mutationFn: () =>
      api<Agendamento>('/agendamentos', { metodo: 'POST', corpo: { servicoId: servico?.id, inicio: horario } }),
    onSuccess: () => {
      cliente.invalidateQueries({ queryKey: ['horarios'] })
      cliente.invalidateQueries({ queryKey: ['agendamentos'] })
      navegar('/agendamentos', { state: { aviso: 'Horário marcado.' } })
    },
    onError: (erro) => {
      // 409: alguém ficou com o horário entre a lista aparecer e o clique. A lista é buscada de novo.
      if (erro instanceof ErroApi && erro.status === 409) {
        setHorario(undefined)
        horarios.refetch()
      }
    },
  })

  if (prestador.isPending) {
    return (
      <div className="grid gap-4" aria-busy="true">
        <Esqueleto className="h-8 w-56" />
        <Esqueleto className="h-24" />
        <Esqueleto className="h-40" />
      </div>
    )
  }
  if (prestador.error) {
    return prestador.error instanceof ErroApi && prestador.error.status === 404 ? (
      <Vazio titulo="Este link de agendamento não existe mais">
        <Link to="/" className="text-sm underline underline-offset-4">
          Voltar ao começo
        </Link>
      </Vazio>
    ) : (
      <Falha erro={prestador.error} aoTentar={() => prestador.refetch()} />
    )
  }

  const { negocio, fuso, servicos } = prestador.data
  // Comparado na data escolhida, porque o horário de verão de um dos lados muda a resposta ao longo do ano.
  const outroFuso = !mesmoRelogio(horario ?? horarios.data?.[0] ?? `${dia}T12:00:00Z`, fuso, meuFuso)
  const souPrestador = eu.papel === 'PRESTADOR'

  if (servicos.length === 0 || !servico) {
    return (
      <>
        <Cabecalho titulo={negocio} />
        <Vazio titulo="Este negócio ainda não cadastrou serviços" />
      </>
    )
  }

  return (
    <>
      <Cabecalho titulo={negocio} />
      {souPrestador && (
        <p className="mb-6 rounded-lg bg-plane px-3 py-2 text-[13px] text-ink-2">
          Esta é a página que o cliente vê. Para marcar um horário, entre com uma conta de cliente.
        </p>
      )}

      <fieldset className="mb-8">
        <legend className="mb-2 text-sm font-medium">Serviço</legend>
        <div className="grid gap-2 sm:grid-cols-2">
          {servicos.map((opcao) => (
            <label
              key={opcao.id}
              className="relative flex cursor-pointer items-center justify-between gap-3 rounded-lg border border-line px-3 py-2.5 text-sm has-checked:border-ink has-checked:bg-plane has-focus-visible:outline-2 has-focus-visible:outline-series-1"
            >
              <input
                type="radio"
                name="servico"
                className="sr-only"
                checked={opcao.id === servico.id}
                onChange={() => setServicoEscolhido(opcao.id)}
              />
              <span className="grid min-w-0">
                <span className="truncate font-medium">{opcao.nome}</span>
                <span className="text-[13px] text-ink-2">{duracao(opcao.duracaoMin)}</span>
              </span>
              <span className="shrink-0 tabular-nums">{dinheiro(opcao.preco)}</span>
            </label>
          ))}
        </div>
      </fieldset>

      <fieldset className="mb-6 min-w-0">
        <legend className="mb-2 text-sm font-medium">Dia</legend>
        {/* No celular a faixa rola de lado; na tela larga vira duas semanas, uma embaixo da outra. */}
        <div className="-mx-4 flex snap-x gap-2 overflow-x-auto px-4 pb-2 md:mx-0 md:grid md:grid-cols-7 md:overflow-visible md:px-0 md:pb-0">
          {dias.map((opcao) => (
            <label
              key={opcao}
              className="relative grid w-14 shrink-0 cursor-pointer snap-start md:w-auto justify-items-center rounded-lg border border-line py-2 text-sm has-checked:border-btn has-checked:bg-btn has-checked:text-btn-ink has-focus-visible:outline-2 has-focus-visible:outline-series-1"
            >
              <input
                type="radio"
                name="dia"
                className="sr-only"
                checked={opcao === dia}
                onChange={() => setDiaEscolhido(opcao)}
                aria-label={diaPorExtenso(opcao)}
              />
              <span aria-hidden className="text-[12px] opacity-70">
                {semana(opcao)}
              </span>
              <span aria-hidden className="text-base font-semibold tabular-nums">
                {Number(opcao.slice(8))}
              </span>
            </label>
          ))}
        </div>
      </fieldset>

      <section aria-labelledby="titulo-horarios">
        <h2 id="titulo-horarios" className="mb-2 text-sm font-medium first-letter:uppercase">
          {diaPorExtenso(dia)}
        </h2>
        {outroFuso && (
          <p className="mb-3 text-[13px] text-ink-2">
            Horários no fuso do seu aparelho ({nomeDoFuso(meuFuso)}). O atendimento acontece no {nomeDoFuso(fuso)}.
          </p>
        )}
        {agendar.error && !horario && <Aviso>{agendar.error.message}</Aviso>}
        {horarios.isPending && (
          <div className="grid grid-cols-3 gap-2 sm:grid-cols-5" aria-busy="true">
            {['a', 'b', 'c', 'd', 'e', 'f'].map((chave) => (
              <Esqueleto key={chave} className="h-10" />
            ))}
          </div>
        )}
        {horarios.error && <Falha erro={horarios.error} aoTentar={() => horarios.refetch()} />}
        {horarios.data?.length === 0 && (
          <Vazio titulo="Sem horários livres neste dia">
            <p className="text-sm text-ink-2">Escolha outro dia acima.</p>
          </Vazio>
        )}
        {horarios.data && horarios.data.length > 0 && (
          <ul
            className={`grid grid-cols-3 gap-2 transition-opacity duration-150 sm:grid-cols-5 ${horarios.isPlaceholderData ? 'opacity-50' : ''}`}
          >
            {horarios.data.map((instante) => (
              <li key={instante}>
                <Botao
                  variante="secundario"
                  className="w-full tabular-nums"
                  disabled={souPrestador || horarios.isPlaceholderData}
                  onClick={() => {
                    agendar.reset()
                    setHorario(instante)
                  }}
                >
                  {hora(instante, meuFuso)}
                </Botao>
              </li>
            ))}
          </ul>
        )}
      </section>

      <Dialogo aberto={!!horario} aoFechar={() => setHorario(undefined)} titulo="Confirmar agendamento">
        {horario && (
          <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-2 text-sm">
            <dt className="text-ink-2">Onde</dt>
            <dd>{negocio}</dd>
            <dt className="text-ink-2">Serviço</dt>
            <dd>
              {servico.nome} ({duracao(servico.duracaoMin)})
            </dd>
            <dt className="text-ink-2">Quando</dt>
            <dd className="first-letter:uppercase">
              {diaPorExtenso(diaNoFuso(horario, meuFuso))}, às {hora(horario, meuFuso)}
              {outroFuso && (
                <span className="block text-[13px] text-ink-2">
                  No local: {hora(horario, fuso)} ({nomeDoFuso(fuso)})
                </span>
              )}
            </dd>
            <dt className="text-ink-2">Valor</dt>
            <dd className="tabular-nums">{dinheiro(servico.preco)}</dd>
          </dl>
        )}
        {agendar.error && <Aviso>{agendar.error.message}</Aviso>}
        <div className="flex justify-end gap-2">
          <Botao variante="secundario" onClick={() => setHorario(undefined)}>
            Voltar
          </Botao>
          <Botao disabled={agendar.isPending} onClick={() => agendar.mutate()}>
            {agendar.isPending ? 'Marcando...' : 'Confirmar'}
          </Botao>
        </div>
      </Dialogo>
    </>
  )
}
