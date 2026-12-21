import { useMutation, useQueryClient } from '@tanstack/react-query'
import { type FormEvent, useEffect, useState } from 'react'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { Marca } from '../App'
import { Aviso, Botao, Campo, entrada } from '../components/ui'
import { api, ErroApi, type Papel, type Usuario } from '../lib/api'
import { fusoDoNavegador } from '../lib/datas'
import { useUsuario } from '../lib/sessao'

export function Entrar() {
  const cliente = useQueryClient()
  const { data: usuario } = useUsuario()
  const [modo, setModo] = useState<'login' | 'cadastro'>('login')
  const [nome, setNome] = useState('')
  const [email, setEmail] = useState('')
  const [senha, setSenha] = useState('')
  const [papel, setPapel] = useState<Papel>('CLIENTE')
  const [negocio, setNegocio] = useState('')
  const local = useLocation()

  const aoEntrar = (logado: Usuario) => cliente.setQueryData(['me'], logado)
  const formulario = useMutation({
    mutationFn: () =>
      modo === 'login'
        ? api<Usuario>('/auth/login', { metodo: 'POST', corpo: { email, senha } })
        : api<Usuario>('/auth/cadastro', {
            metodo: 'POST',
            // O fuso do prestador nasce igual ao do aparelho; dá para trocar depois, em Horários.
            corpo: { nome, email, senha, papel, negocio, fuso: fusoDoNavegador() },
          }),
    onSuccess: aoEntrar,
  })
  const demo = useMutation({
    mutationFn: (comoQuem: Papel) => api<Usuario>(`/auth/demo?papel=${comoQuem}`, { metodo: 'POST' }),
    onSuccess: aoEntrar,
  })

  // A API fica em hospedagem gratuita, que dorme sem uso. Se a resposta demora, a tela explica a espera.
  const esperando = formulario.isPending || demo.isPending
  const [demorando, setDemorando] = useState(false)
  useEffect(() => {
    if (!esperando) return setDemorando(false)
    const relogio = setTimeout(() => setDemorando(true), 4000)
    return () => clearTimeout(relogio)
  }, [esperando])

  // Quem chegou por um link de agendamento volta para ele.
  if (usuario) return <Navigate to={(local.state as { de?: string } | null)?.de ?? '/'} replace />

  const campos = formulario.error instanceof ErroApi ? formulario.error.campos : {}
  const erroGeral = formulario.error && Object.keys(campos).length === 0 ? formulario.error.message : null

  function enviar(evento: FormEvent) {
    evento.preventDefault()
    formulario.mutate()
  }

  function trocarModo(novo: 'login' | 'cadastro') {
    setModo(novo)
    formulario.reset()
  }

  return (
    <div className="mx-auto grid min-h-dvh max-w-5xl content-center gap-12 px-5 py-10 md:grid-cols-[minmax(0,1.1fr)_minmax(0,0.9fr)] md:items-center md:gap-16 md:px-8">
      <section className="grid justify-items-start gap-5">
        <Marca />
        <h1 className="text-4xl font-semibold tracking-tight text-balance md:text-5xl">
          Horário marcado, sem dois no mesmo lugar.
        </h1>
        <p className="max-w-[46ch] text-base text-ink-2">
          O prestador define serviços e horários, o cliente escolhe um horário livre, e o banco de dados impede o
          conflito.
        </p>
        <div className="flex flex-wrap gap-2">
          <Botao disabled={esperando} onClick={() => demo.mutate('CLIENTE')} className="h-11 px-5">
            Testar como cliente
          </Botao>
          <Botao
            variante="secundario"
            disabled={esperando}
            onClick={() => demo.mutate('PRESTADOR')}
            className="h-11 px-5"
          >
            Testar como prestador
          </Botao>
        </div>
        {demo.error && <Aviso>{demo.error.message}</Aviso>}
        {demorando && (
          <p role="status" className="text-sm text-ink-2">
            O servidor gratuito estava dormindo e está acordando. Pode levar até um minuto.
          </p>
        )}
      </section>

      <section className="rounded-xl border border-line p-5 md:p-6">
        <div role="tablist" aria-label="Acesso" className="mb-5 grid grid-cols-2 gap-1 rounded-lg bg-plane p-1 text-sm">
          {(['login', 'cadastro'] as const).map((opcao) => (
            <button
              key={opcao}
              type="button"
              role="tab"
              aria-selected={modo === opcao}
              onClick={() => trocarModo(opcao)}
              className={`h-8 rounded-md ${modo === opcao ? 'bg-surface font-medium shadow-xs' : 'text-ink-2'}`}
            >
              {opcao === 'login' ? 'Entrar' : 'Criar conta'}
            </button>
          ))}
        </div>

        <form onSubmit={enviar} className="grid gap-4" noValidate>
          {modo === 'cadastro' && (
            <fieldset className="grid gap-1.5 text-sm">
              <legend className="mb-1.5 font-medium">Tipo de conta</legend>
              <div className="grid grid-cols-2 gap-2">
                {(['CLIENTE', 'PRESTADOR'] as const).map((opcao) => (
                  <label
                    key={opcao}
                    className="relative flex h-10 cursor-pointer items-center justify-center rounded-lg border border-line has-checked:border-ink has-checked:bg-plane has-checked:font-medium has-focus-visible:outline-2 has-focus-visible:outline-series-1"
                  >
                    <input
                      type="radio"
                      name="papel"
                      className="sr-only"
                      checked={papel === opcao}
                      onChange={() => setPapel(opcao)}
                    />
                    {opcao === 'CLIENTE' ? 'Quero agendar' : 'Quero atender'}
                  </label>
                ))}
              </div>
            </fieldset>
          )}
          {modo === 'cadastro' && papel === 'PRESTADOR' && (
            <Campo rotulo="Nome do negócio" erro={campos.negocio}>
              <input
                className={entrada}
                value={negocio}
                onChange={(e) => setNegocio(e.target.value)}
                autoComplete="organization"
                maxLength={80}
              />
            </Campo>
          )}
          {modo === 'cadastro' && (
            <Campo rotulo="Nome" erro={campos.nome}>
              <input
                className={entrada}
                value={nome}
                onChange={(e) => setNome(e.target.value)}
                autoComplete="name"
                maxLength={80}
              />
            </Campo>
          )}
          <Campo rotulo="E-mail" erro={campos.email}>
            <input
              className={entrada}
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              autoComplete="email"
              inputMode="email"
            />
          </Campo>
          <Campo rotulo={modo === 'cadastro' ? 'Senha (mínimo de 8 caracteres)' : 'Senha'} erro={campos.senha}>
            <input
              className={entrada}
              type="password"
              value={senha}
              onChange={(e) => setSenha(e.target.value)}
              autoComplete={modo === 'login' ? 'current-password' : 'new-password'}
            />
          </Campo>
          {erroGeral && <Aviso>{erroGeral}</Aviso>}
          <Botao type="submit" variante="secundario" disabled={esperando}>
            {modo === 'login' ? 'Entrar' : 'Criar conta'}
          </Botao>
          {modo === 'cadastro' && (
            <p className="text-[13px] text-ink-2">
              Ao criar a conta você concorda com os{' '}
              <Link to="/termos" className="underline underline-offset-2">
                Termos de uso
              </Link>{' '}
              e a{' '}
              <Link to="/privacidade" className="underline underline-offset-2">
                Política de Privacidade
              </Link>
              . Este é um projeto de portfólio: use dados fictícios.
            </p>
          )}
        </form>
      </section>
    </div>
  )
}
