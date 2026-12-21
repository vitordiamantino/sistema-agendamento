import { Check, Copy } from '@phosphor-icons/react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { useEu } from '../App'
import { Aviso, Botao, Cabecalho, Dialogo, Esqueleto, Falha, Vazio } from '../components/ui'
import { type Agendamento, api } from '../lib/api'
import { diaNoFuso, diaPorExtenso, dinheiro, fusoDoNavegador, hora, mesmoRelogio } from '../lib/datas'

/** O prestador divulga este endereço; quem abre cai direto na página de agendamento dele. */
function LinkDeAgendamento({ id }: { id: number }) {
  const endereco = `${window.location.origin}/agendar/${id}`
  const [copiado, setCopiado] = useState(false)

  async function copiar() {
    await navigator.clipboard.writeText(endereco)
    setCopiado(true)
    setTimeout(() => setCopiado(false), 2000)
  }

  return (
    <div className="mb-8 grid gap-2 rounded-xl border border-line p-4">
      <p className="text-sm font-medium">Seu link de agendamento</p>
      <div className="flex flex-wrap items-center gap-2">
        <Link to={`/agendar/${id}`} className="min-w-0 truncate text-sm text-ink-2 underline underline-offset-4">
          {endereco}
        </Link>
        <Botao variante="secundario" className="h-8 px-3" onClick={copiar}>
          {copiado ? <Check size={16} aria-hidden /> : <Copy size={16} aria-hidden />}
          <span aria-live="polite">{copiado ? 'Copiado' : 'Copiar'}</span>
        </Botao>
      </div>
    </div>
  )
}

export function Agendamentos() {
  const eu = useEu()
  const local = useLocation()
  const cliente = useQueryClient()
  const meuFuso = fusoDoNavegador()
  const souPrestador = eu.papel === 'PRESTADOR'
  const [passados, setPassados] = useState(false)
  const [cancelando, setCancelando] = useState<Agendamento>()

  const { data, isPending, error, refetch } = useQuery({
    queryKey: ['agendamentos', passados],
    queryFn: () => api<Agendamento[]>(`/agendamentos?passados=${passados}`),
  })
  const cancelar = useMutation({
    mutationFn: (id: number) => api(`/agendamentos/${id}/cancelar`, { metodo: 'POST' }),
    onSuccess: () => {
      setCancelando(undefined)
      cliente.invalidateQueries({ queryKey: ['agendamentos'] })
      cliente.invalidateQueries({ queryKey: ['horarios'] })
    },
  })

  // Agrupados pelo dia em que caem no relógio de quem está olhando.
  const porDia = new Map<string, Agendamento[]>()
  for (const agendamento of data ?? []) {
    const dia = diaNoFuso(agendamento.inicio, meuFuso)
    porDia.set(dia, [...(porDia.get(dia) ?? []), agendamento])
  }
  const aviso = (local.state as { aviso?: string } | null)?.aviso

  return (
    <>
      <Cabecalho titulo={souPrestador ? 'Agenda' : 'Meus horários'}>
        <div role="tablist" aria-label="Período" className="grid grid-cols-2 gap-1 rounded-lg bg-plane p-1 text-sm">
          {[false, true].map((opcao) => (
            <button
              key={String(opcao)}
              type="button"
              role="tab"
              aria-selected={passados === opcao}
              onClick={() => setPassados(opcao)}
              className={`h-8 rounded-md px-3 ${passados === opcao ? 'bg-surface font-medium shadow-xs' : 'text-ink-2'}`}
            >
              {opcao ? 'Anteriores' : 'Próximos'}
            </button>
          ))}
        </div>
      </Cabecalho>

      {souPrestador && <LinkDeAgendamento id={eu.id} />}
      {aviso && !passados && (
        <p role="status" className="mb-4 flex items-center gap-2 text-sm text-good-text">
          <Check size={18} weight="bold" aria-hidden /> {aviso}
        </p>
      )}

      {isPending && (
        <div className="grid gap-3" aria-busy="true">
          <Esqueleto className="h-5 w-48" />
          <Esqueleto className="h-16" />
          <Esqueleto className="h-16" />
        </div>
      )}
      {error && <Falha erro={error} aoTentar={() => refetch()} />}
      {data?.length === 0 && (
        <Vazio titulo={passados ? 'Nada por aqui ainda' : souPrestador ? 'Agenda livre' : 'Nenhum horário marcado'}>
          {!passados &&
            (souPrestador ? (
              <p className="text-sm text-ink-2">Divulgue seu link para receber os primeiros agendamentos.</p>
            ) : (
              <Link to="/" className="text-sm underline underline-offset-4">
                Agendar um horário
              </Link>
            ))}
        </Vazio>
      )}

      <div className="grid gap-6">
        {[...porDia].map(([dia, doDia]) => (
          <section key={dia} aria-label={diaPorExtenso(dia)}>
            <h2 className="mb-1 text-sm font-medium text-ink-2 first-letter:uppercase">{diaPorExtenso(dia)}</h2>
            <ul className="divide-y divide-line border-y border-line">
              {doDia.map((agendamento) => {
                const cancelado = agendamento.status === 'CANCELADO'
                const outroFuso = !mesmoRelogio(agendamento.inicio, agendamento.fuso, meuFuso)
                return (
                  <li key={agendamento.id} className="flex items-center gap-4 py-3">
                    <span
                      className={`w-28 shrink-0 whitespace-nowrap text-sm tabular-nums ${cancelado ? 'text-ink-2 line-through' : ''}`}
                    >
                      {hora(agendamento.inicio, meuFuso)} às {hora(agendamento.fim, meuFuso)}
                    </span>
                    <span className="grid min-w-0 flex-1">
                      <span className={`truncate text-sm font-medium ${cancelado ? 'text-ink-2' : ''}`}>
                        {agendamento.servico}
                      </span>
                      <span className="truncate text-[13px] text-ink-2">
                        {souPrestador ? agendamento.cliente : agendamento.negocio} · {dinheiro(agendamento.preco)}
                        {outroFuso && ` · no local, ${hora(agendamento.inicio, agendamento.fuso)}`}
                      </span>
                    </span>
                    {cancelado ? (
                      <span className="shrink-0 text-[13px] text-ink-2">Cancelado</span>
                    ) : (
                      !passados && (
                        <Botao
                          variante="fantasma"
                          className="h-8 px-2"
                          onClick={() => {
                            cancelar.reset()
                            setCancelando(agendamento)
                          }}
                        >
                          Cancelar
                        </Botao>
                      )
                    )}
                  </li>
                )
              })}
            </ul>
          </section>
        ))}
      </div>

      <Dialogo aberto={!!cancelando} aoFechar={() => setCancelando(undefined)} titulo="Cancelar este horário?">
        {cancelando && (
          <p className="text-sm text-ink-2">
            {cancelando.servico}, {diaPorExtenso(diaNoFuso(cancelando.inicio, meuFuso))}, às{' '}
            {hora(cancelando.inicio, meuFuso)}. O horário volta a ficar livre para outra pessoa.
          </p>
        )}
        {cancelar.error && <Aviso>{cancelar.error.message}</Aviso>}
        <div className="flex justify-end gap-2">
          <Botao variante="secundario" onClick={() => setCancelando(undefined)}>
            Manter
          </Botao>
          <Botao
            variante="perigo"
            disabled={cancelar.isPending}
            onClick={() => cancelando && cancelar.mutate(cancelando.id)}
          >
            Cancelar horário
          </Botao>
        </div>
      </Dialogo>
    </>
  )
}
