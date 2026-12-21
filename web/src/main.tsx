import { MutationCache, QueryCache, QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import { App } from './App'
import { ErroApi } from './lib/api'
import './index.css'

// Sessão expirada (ou a API gratuita reiniciou): qualquer 401 marca o usuário como deslogado e a casca leva ao login.
function aoErrar(erro: unknown) {
  if (erro instanceof ErroApi && erro.status === 401) cliente.setQueryData(['me'], null)
}

const cliente = new QueryClient({
  queryCache: new QueryCache({ onError: aoErrar }),
  mutationCache: new MutationCache({ onError: aoErrar }),
  defaultOptions: {
    queries: {
      refetchOnWindowFocus: false,
      // Erro de cliente (4xx) não melhora tentando de novo; falha de rede ou 5xx tenta mais duas vezes.
      retry: (tentativas, erro) =>
        tentativas < 2 && !(erro instanceof ErroApi && erro.status >= 400 && erro.status < 500),
    },
  },
})

// biome-ignore lint/style/noNonNullAssertion: o #root está no index.html
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={cliente}>
      <BrowserRouter>
        <App />
      </BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
)
