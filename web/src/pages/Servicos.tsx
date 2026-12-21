import { PencilSimple, Plus, Trash } from '@phosphor-icons/react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { type FormEvent, useState } from 'react'
import { Aviso, Botao, BotaoIcone, Cabecalho, Campo, Dialogo, Esqueleto, entrada, Falha, Vazio } from '../components/ui'
import { api, ErroApi, type Servico } from '../lib/api'
import { dinheiro, duracao } from '../lib/datas'

const DURACOES = [15, 30, 45, 60, 90, 120, 180]

type Rascunho = { id?: number; nome: string; duracaoMin: number; preco: string; ativo: boolean }
const NOVO: Rascunho = { nome: '', duracaoMin: 30, preco: '', ativo: true }

export function Servicos() {
  const cliente = useQueryClient()
  const [rascunho, setRascunho] = useState<Rascunho>()
  const [apagando, setApagando] = useState<Servico>()

  const { data, isPending, error, refetch } = useQuery({
    queryKey: ['servicos'],
    queryFn: () => api<Servico[]>('/prestador/servicos'),
  })
  const aoMudar = () => cliente.invalidateQueries({ queryKey: ['servicos'] })

  const salvar = useMutation({
    mutationFn: ({ id, preco, ...resto }: Rascunho) =>
      api<Servico>(id ? `/prestador/servicos/${id}` : '/prestador/servicos', {
        metodo: id ? 'PUT' : 'POST',
        // "45,50" e "45.50" valem; vazio vai como nulo e a API responde com a mensagem do campo.
        corpo: { ...resto, preco: preco.trim() === '' ? null : Number(preco.replace(',', '.')) },
      }),
    onSuccess: () => {
      setRascunho(undefined)
      aoMudar()
    },
  })
  const apagar = useMutation({
    mutationFn: (id: number) => api(`/prestador/servicos/${id}`, { metodo: 'DELETE' }),
    onSuccess: () => {
      setApagando(undefined)
      aoMudar()
    },
  })

  const campos = salvar.error instanceof ErroApi ? salvar.error.campos : {}
  const erroGeral = salvar.error && Object.keys(campos).length === 0 ? salvar.error.message : null

  function abrir(servico?: Servico) {
    salvar.reset()
    setRascunho(servico ? { ...servico, preco: servico.preco.toFixed(2).replace('.', ',') } : NOVO)
  }

  function enviar(evento: FormEvent) {
    evento.preventDefault()
    if (rascunho) salvar.mutate(rascunho)
  }

  return (
    <>
      <Cabecalho titulo="Serviços">
        <Botao onClick={() => abrir()}>
          <Plus size={18} aria-hidden /> Novo serviço
        </Botao>
      </Cabecalho>

      {isPending && (
        <div className="grid gap-3" aria-busy="true">
          <Esqueleto className="h-14" />
          <Esqueleto className="h-14" />
        </div>
      )}
      {error && <Falha erro={error} aoTentar={() => refetch()} />}
      {data?.length === 0 && (
        <Vazio titulo="Nenhum serviço cadastrado">
          <p className="text-sm text-ink-2">Sem serviço, o cliente não tem o que agendar.</p>
        </Vazio>
      )}
      {data && data.length > 0 && (
        <ul className="divide-y divide-line border-y border-line">
          {data.map((servico) => (
            <li key={servico.id} className="flex items-center gap-3 py-3">
              <span className="grid min-w-0 flex-1">
                <span className={`truncate text-sm font-medium ${servico.ativo ? '' : 'text-ink-2'}`}>
                  {servico.nome}
                </span>
                <span className="text-[13px] text-ink-2">
                  {duracao(servico.duracaoMin)} · {dinheiro(servico.preco)}
                  {!servico.ativo && ' · Desativado'}
                </span>
              </span>
              <BotaoIcone rotulo={`Editar ${servico.nome}`} onClick={() => abrir(servico)}>
                <PencilSimple size={18} aria-hidden />
              </BotaoIcone>
              <BotaoIcone
                rotulo={`Apagar ${servico.nome}`}
                onClick={() => {
                  apagar.reset()
                  setApagando(servico)
                }}
              >
                <Trash size={18} aria-hidden />
              </BotaoIcone>
            </li>
          ))}
        </ul>
      )}

      <Dialogo
        aberto={!!rascunho}
        aoFechar={() => setRascunho(undefined)}
        titulo={rascunho?.id ? 'Editar serviço' : 'Novo serviço'}
      >
        {rascunho && (
          <form onSubmit={enviar} className="grid gap-4" noValidate>
            <Campo rotulo="Nome" erro={campos.nome}>
              <input
                className={entrada}
                value={rascunho.nome}
                onChange={(e) => setRascunho({ ...rascunho, nome: e.target.value })}
                maxLength={60}
              />
            </Campo>
            <div className="grid grid-cols-2 gap-3">
              <Campo rotulo="Duração" erro={campos.duracaoMin}>
                <select
                  className={entrada}
                  value={rascunho.duracaoMin}
                  onChange={(e) => setRascunho({ ...rascunho, duracaoMin: Number(e.target.value) })}
                >
                  {[...new Set([...DURACOES, rascunho.duracaoMin])]
                    .sort((a, b) => a - b)
                    .map((minutos) => (
                      <option key={minutos} value={minutos}>
                        {duracao(minutos)}
                      </option>
                    ))}
                </select>
              </Campo>
              <Campo rotulo="Preço (R$)" erro={campos.preco}>
                <input
                  className={entrada}
                  value={rascunho.preco}
                  onChange={(e) => setRascunho({ ...rascunho, preco: e.target.value })}
                  inputMode="decimal"
                  placeholder="0,00"
                />
              </Campo>
            </div>
            {rascunho.id && (
              <label className="flex items-center gap-2 text-sm">
                <input
                  type="checkbox"
                  className="size-4"
                  checked={rascunho.ativo}
                  onChange={(e) => setRascunho({ ...rascunho, ativo: e.target.checked })}
                />
                Disponível para agendamento
              </label>
            )}
            {erroGeral && <Aviso>{erroGeral}</Aviso>}
            <div className="flex justify-end gap-2">
              <Botao variante="secundario" onClick={() => setRascunho(undefined)}>
                Cancelar
              </Botao>
              <Botao type="submit" disabled={salvar.isPending}>
                Salvar
              </Botao>
            </div>
          </form>
        )}
      </Dialogo>

      <Dialogo aberto={!!apagando} aoFechar={() => setApagando(undefined)} titulo={`Apagar ${apagando?.nome ?? ''}?`}>
        <p className="text-sm text-ink-2">
          Serviço que já teve agendamento não pode ser apagado, para o histórico não se perder. Nesse caso, edite e
          desmarque "Disponível para agendamento".
        </p>
        {apagar.error && <Aviso>{apagar.error.message}</Aviso>}
        <div className="flex justify-end gap-2">
          <Botao variante="secundario" onClick={() => setApagando(undefined)}>
            Cancelar
          </Botao>
          <Botao variante="perigo" disabled={apagar.isPending} onClick={() => apagando && apagar.mutate(apagando.id)}>
            Apagar
          </Botao>
        </div>
      </Dialogo>
    </>
  )
}
