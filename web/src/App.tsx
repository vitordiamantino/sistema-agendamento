import { CalendarCheck, CalendarPlus, Clock, ListChecks, SignOut } from '@phosphor-icons/react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, Navigate, NavLink, Outlet, Route, Routes, useLocation, useOutletContext } from 'react-router-dom'
import { Aviso, Botao, BotaoIcone, Dialogo, Esqueleto, Falha } from './components/ui'
import { api, type Usuario } from './lib/api'
import { useUsuario } from './lib/sessao'
import { Agendamentos } from './pages/Agendamentos'
import { Agendar } from './pages/Agendar'
import { Entrar } from './pages/Entrar'
import { Horarios } from './pages/Horarios'
import { Privacidade, Termos } from './pages/Legal'
import { Servicos } from './pages/Servicos'
import { Vitrine } from './pages/Vitrine'

// Cada papel tem as próprias seções. O menu é só conveniência: quem barra o acesso é a API.
const SECOES = {
  CLIENTE: [
    { para: '/', rotulo: 'Agendar', Icone: CalendarPlus },
    { para: '/agendamentos', rotulo: 'Meus horários', Icone: CalendarCheck },
  ],
  PRESTADOR: [
    { para: '/agendamentos', rotulo: 'Agenda', Icone: CalendarCheck },
    { para: '/servicos', rotulo: 'Serviços', Icone: ListChecks },
    { para: '/horarios', rotulo: 'Horários', Icone: Clock },
  ],
}

export function Marca() {
  return (
    <span className="flex items-center gap-2 text-base font-semibold tracking-tight">
      <img src="/favicon.svg" alt="" className="size-6" />
      Encaixe
    </span>
  )
}

/** As telas internas recebem o usuário da casca, que já garantiu que há sessão. */
export function useEu() {
  return useOutletContext<Usuario>()
}

function Casca() {
  const { data: usuario, isPending, error, refetch } = useUsuario()
  const local = useLocation()
  const cliente = useQueryClient()
  const [apagando, setApagando] = useState(false)

  const encerrar = () => {
    cliente.clear()
    cliente.setQueryData(['me'], null)
  }
  const sair = useMutation({ mutationFn: () => api('/auth/logout', { metodo: 'POST' }), onSuccess: encerrar })
  const apagarConta = useMutation({ mutationFn: () => api('/auth/conta', { metodo: 'DELETE' }), onSuccess: encerrar })

  if (isPending) {
    return (
      <div className="mx-auto grid max-w-5xl gap-4 p-8" aria-busy="true">
        <Esqueleto className="h-8 w-40" />
        <Esqueleto className="h-40" />
      </div>
    )
  }
  if (error) {
    return (
      <div className="mx-auto max-w-md p-8">
        <Falha erro={error} aoTentar={() => refetch()} />
      </div>
    )
  }
  // Quem chegou por um link de agendamento volta para ele depois de entrar.
  if (!usuario) return <Navigate to="/entrar" replace state={{ de: local.pathname }} />

  const secoes = SECOES[usuario.papel]
  // A página de agendamento de um prestador (/agendar/7) faz parte da seção "Agendar".
  const ativa = (para: string, isActive: boolean) =>
    isActive || (para === '/' && local.pathname.startsWith('/agendar/'))

  return (
    <div className="min-h-dvh md:grid md:grid-cols-[232px_minmax(0,1fr)]">
      <aside className="sticky top-0 hidden h-dvh flex-col gap-6 border-r border-line bg-plane p-4 md:flex">
        <div className="px-2 pt-1">
          <Marca />
        </div>
        <nav aria-label="Seções" className="grid gap-0.5">
          {secoes.map(({ para, rotulo, Icone }) => (
            <NavLink
              key={para}
              to={para}
              end
              className={({ isActive }) =>
                `flex h-9 items-center gap-2.5 rounded-lg px-2 text-sm ${ativa(para, isActive) ? 'bg-surface font-medium text-ink shadow-xs' : 'text-ink-2 hover:text-ink'}`
              }
            >
              <Icone size={18} aria-hidden />
              {rotulo}
            </NavLink>
          ))}
        </nav>
        <div className="mt-auto grid gap-2 border-t border-line pt-3">
          <p className="truncate px-2 text-sm font-medium">{usuario.nome}</p>
          <Botao variante="fantasma" className="justify-start px-2" onClick={() => sair.mutate()}>
            <SignOut size={18} aria-hidden /> Sair
          </Botao>
        </div>
      </aside>

      <div className="min-w-0">
        <header className="flex items-center justify-between border-b border-line px-4 py-2 md:hidden">
          <Marca />
          <BotaoIcone rotulo="Sair" onClick={() => sair.mutate()}>
            <SignOut size={18} aria-hidden />
          </BotaoIcone>
        </header>

        <main className="mx-auto max-w-3xl px-4 pt-6 pb-28 md:px-8 md:pb-10">
          {usuario.demo && (
            <p className="mb-6 rounded-lg bg-plane px-3 py-2 text-[13px] text-ink-2">
              Conta de demonstração. Mexa à vontade: ela é apagada depois de 24 horas.
            </p>
          )}
          <Outlet context={usuario} />
          <footer className="mt-12 flex flex-wrap gap-x-5 gap-y-2 border-t border-line pt-4 text-[13px] text-ink-2">
            <Link to="/privacidade" className="hover:text-ink">
              Privacidade
            </Link>
            <Link to="/termos" className="hover:text-ink">
              Termos de uso
            </Link>
            <a href="https://github.com/vitordiamantino/sistema-agendamento" className="hover:text-ink">
              Código no GitHub
            </a>
            <button type="button" className="hover:text-ink" onClick={() => setApagando(true)}>
              Apagar minha conta
            </button>
          </footer>
        </main>

        <nav
          aria-label="Seções"
          className="fixed inset-x-0 bottom-0 flex border-t border-line bg-surface pb-[env(safe-area-inset-bottom)] md:hidden"
        >
          {secoes.map(({ para, rotulo, Icone }) => (
            <NavLink
              key={para}
              to={para}
              end
              className={({ isActive }) =>
                `grid flex-1 justify-items-center gap-0.5 py-2 text-[11px] ${ativa(para, isActive) ? 'font-medium text-ink' : 'text-ink-2'}`
              }
            >
              {({ isActive }) => (
                <>
                  <Icone size={22} weight={ativa(para, isActive) ? 'fill' : 'regular'} aria-hidden />
                  {rotulo}
                </>
              )}
            </NavLink>
          ))}
        </nav>
      </div>

      <Dialogo aberto={apagando} aoFechar={() => setApagando(false)} titulo="Apagar minha conta?">
        <p className="text-sm text-ink-2">
          Sua conta e tudo o que está ligado a ela (serviços, horários e agendamentos) são apagados na hora. Não dá para
          desfazer.
        </p>
        {apagarConta.error && <Aviso>{apagarConta.error.message}</Aviso>}
        <div className="flex justify-end gap-2">
          <Botao variante="secundario" onClick={() => setApagando(false)}>
            Cancelar
          </Botao>
          <Botao variante="perigo" disabled={apagarConta.isPending} onClick={() => apagarConta.mutate()}>
            Apagar tudo
          </Botao>
        </div>
      </Dialogo>
    </div>
  )
}

/** A primeira tela depende do papel: o cliente escolhe onde agendar, o prestador abre a agenda. */
function Inicio() {
  return useEu().papel === 'PRESTADOR' ? <Navigate to="/agendamentos" replace /> : <Vitrine />
}

/** Estas duas telas só existem para o prestador; o cliente que digitar o endereço volta para o começo. */
function SoPrestador({ children }: { children: React.ReactNode }) {
  return useEu().papel === 'PRESTADOR' ? children : <Navigate to="/" replace />
}

function NaoEncontrada() {
  return (
    <div className="mx-auto grid max-w-md justify-items-start gap-4 p-8">
      <h1 className="text-xl font-semibold">Página não encontrada</h1>
      <Link to="/" className="text-sm underline underline-offset-4">
        Voltar ao começo
      </Link>
    </div>
  )
}

export function App() {
  return (
    <Routes>
      <Route path="/entrar" element={<Entrar />} />
      <Route path="/privacidade" element={<Privacidade />} />
      <Route path="/termos" element={<Termos />} />
      <Route element={<Casca />}>
        <Route index element={<Inicio />} />
        <Route path="agendar/:id" element={<Agendar />} />
        <Route path="agendamentos" element={<Agendamentos />} />
        <Route
          path="servicos"
          element={
            <SoPrestador>
              <Servicos />
            </SoPrestador>
          }
        />
        <Route
          path="horarios"
          element={
            <SoPrestador>
              <Horarios />
            </SoPrestador>
          }
        />
      </Route>
      <Route path="*" element={<NaoEncontrada />} />
    </Routes>
  )
}
