import { Check, Plus, X } from '@phosphor-icons/react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { type FormEvent, useEffect, useState } from 'react'
import { Aviso, Botao, BotaoIcone, Cabecalho, Campo, Esqueleto, entrada, Falha } from '../components/ui'
import { api, ErroApi, type Janela, type Perfil } from '../lib/api'
import { fusoDoNavegador } from '../lib/datas'

const DIAS = ['Segunda', 'Terça', 'Quarta', 'Quinta', 'Sexta', 'Sábado', 'Domingo']
// Os nomes de fuso que o navegador conhece; a API confere de novo antes de gravar.
const FUSOS = Intl.supportedValuesOf('timeZone')

function Salvo({ quando }: { quando: boolean }) {
  return (
    <span role="status" className="flex items-center gap-1.5 text-sm text-good-text">
      {quando && (
        <>
          <Check size={16} weight="bold" aria-hidden /> Salvo
        </>
      )}
    </span>
  )
}

function Grade() {
  const cliente = useQueryClient()
  const { data, isPending, error, refetch } = useQuery({
    queryKey: ['disponibilidade'],
    queryFn: () => api<Janela[]>('/prestador/disponibilidade'),
  })
  /** Cada trecho ganha uma chave própria, para o React não trocar um campo pelo outro ao remover. */
  const [janelas, setJanelas] = useState<(Janela & { chave: string })[]>()
  useEffect(() => {
    // A API devolve "09:00:00"; o campo de hora trabalha com "09:00".
    if (data) {
      setJanelas(
        data.map((j) => ({ ...j, inicio: j.inicio.slice(0, 5), fim: j.fim.slice(0, 5), chave: crypto.randomUUID() })),
      )
    }
  }, [data])

  const salvar = useMutation({
    mutationFn: () =>
      api<Janela[]>('/prestador/disponibilidade', {
        metodo: 'PUT',
        corpo: janelas?.map(({ diaSemana, inicio, fim }) => ({ diaSemana, inicio, fim })),
      }),
    onSuccess: (gravadas) => {
      cliente.setQueryData(['disponibilidade'], gravadas)
      cliente.invalidateQueries({ queryKey: ['horarios'] })
    },
  })

  if (error) return <Falha erro={error} aoTentar={() => refetch()} />
  if (isPending || !janelas) {
    return (
      <div className="grid gap-3" aria-busy="true">
        <Esqueleto className="h-12" />
        <Esqueleto className="h-12" />
        <Esqueleto className="h-12" />
      </div>
    )
  }

  const mudar = (novas: typeof janelas) => {
    salvar.reset()
    setJanelas(novas)
  }
  const incompleta = janelas.some((j) => !j.inicio || !j.fim)

  return (
    <form
      className="grid gap-4"
      onSubmit={(evento) => {
        evento.preventDefault()
        salvar.mutate()
      }}
    >
      <ul className="divide-y divide-line border-y border-line">
        {DIAS.map((nome, indice) => {
          const diaSemana = indice + 1
          const doDia = janelas.filter((j) => j.diaSemana === diaSemana)
          return (
            <li key={nome} className="grid gap-2 py-3 sm:grid-cols-[96px_1fr] sm:items-start">
              <span className="text-sm font-medium sm:pt-2">{nome}</span>
              <div className="grid justify-items-start gap-2">
                {doDia.length === 0 && <span className="text-sm text-ink-2 sm:pt-2">Fechado</span>}
                {doDia.map((janela) => (
                  <div key={janela.chave} className="flex items-center gap-2">
                    <input
                      type="time"
                      step={1800}
                      aria-label={`${nome}, início`}
                      className={`${entrada} w-28`}
                      value={janela.inicio}
                      onChange={(e) =>
                        mudar(janelas.map((j) => (j.chave === janela.chave ? { ...j, inicio: e.target.value } : j)))
                      }
                    />
                    <span className="text-sm text-ink-2">às</span>
                    <input
                      type="time"
                      step={1800}
                      aria-label={`${nome}, fim`}
                      className={`${entrada} w-28`}
                      value={janela.fim}
                      onChange={(e) =>
                        mudar(janelas.map((j) => (j.chave === janela.chave ? { ...j, fim: e.target.value } : j)))
                      }
                    />
                    <BotaoIcone
                      rotulo={`Remover trecho de ${nome}`}
                      onClick={() => mudar(janelas.filter((j) => j.chave !== janela.chave))}
                    >
                      <X size={16} aria-hidden />
                    </BotaoIcone>
                  </div>
                ))}
                {doDia.length < 3 && (
                  <Botao
                    variante="fantasma"
                    className="h-8 px-2"
                    onClick={() =>
                      mudar([...janelas, { diaSemana, inicio: '09:00', fim: '12:00', chave: crypto.randomUUID() }])
                    }
                  >
                    <Plus size={16} aria-hidden /> Adicionar trecho
                  </Botao>
                )}
              </div>
            </li>
          )
        })}
      </ul>
      {salvar.error && <Aviso>{salvar.error.message}</Aviso>}
      <div className="flex items-center gap-3">
        <Botao type="submit" disabled={salvar.isPending || incompleta}>
          Salvar horários
        </Botao>
        <Salvo quando={salvar.isSuccess} />
      </div>
    </form>
  )
}

function Negocio() {
  const cliente = useQueryClient()
  const { data, error, refetch } = useQuery({ queryKey: ['perfil'], queryFn: () => api<Perfil>('/prestador') })
  const [perfil, setPerfil] = useState<Perfil>()
  useEffect(() => {
    if (data) setPerfil(data)
  }, [data])

  const salvar = useMutation({
    mutationFn: () => api<Perfil>('/prestador', { metodo: 'PUT', corpo: perfil }),
    onSuccess: (gravado) => {
      cliente.setQueryData(['perfil'], gravado)
      cliente.invalidateQueries({ queryKey: ['prestador'] })
    },
  })
  const campos = salvar.error instanceof ErroApi ? salvar.error.campos : {}

  if (error) return <Falha erro={error} aoTentar={() => refetch()} />
  if (!perfil) return <Esqueleto className="h-32" />

  function enviar(evento: FormEvent) {
    evento.preventDefault()
    salvar.mutate()
  }
  const mudar = (novo: Perfil) => {
    salvar.reset()
    setPerfil(novo)
  }

  return (
    <form onSubmit={enviar} className="grid gap-4" noValidate>
      <div className="grid gap-3 sm:grid-cols-2">
        <Campo rotulo="Nome do negócio" erro={campos.negocio}>
          <input
            className={entrada}
            value={perfil.negocio}
            onChange={(e) => mudar({ ...perfil, negocio: e.target.value })}
            maxLength={80}
          />
        </Campo>
        <Campo rotulo="Fuso horário do atendimento" erro={campos.fuso}>
          <select className={entrada} value={perfil.fuso} onChange={(e) => mudar({ ...perfil, fuso: e.target.value })}>
            {[...new Set([perfil.fuso, fusoDoNavegador(), ...FUSOS])].map((fuso) => (
              <option key={fuso} value={fuso}>
                {fuso.replaceAll('_', ' ')}
              </option>
            ))}
          </select>
        </Campo>
      </div>
      {salvar.error && Object.keys(campos).length === 0 && <Aviso>{salvar.error.message}</Aviso>}
      <div className="flex items-center gap-3">
        <Botao type="submit" variante="secundario" disabled={salvar.isPending}>
          Salvar negócio
        </Botao>
        <Salvo quando={salvar.isSuccess} />
      </div>
    </form>
  )
}

export function Horarios() {
  return (
    <>
      <Cabecalho titulo="Horários de atendimento" />
      <p className="mb-4 max-w-[60ch] text-sm text-ink-2">
        A grade vale toda semana, na hora local do seu negócio. Os horários livres saem dela, de meia em meia hora,
        descontando o que já está marcado.
      </p>
      <Grade />
      <h2 className="mt-12 mb-4 text-base font-semibold">Negócio</h2>
      <Negocio />
    </>
  )
}
