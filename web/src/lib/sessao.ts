import { useQuery } from '@tanstack/react-query'
import { api, type Usuario } from './api'

/** Quem está logado. `null` quer dizer "sem sessão", que é uma resposta válida, não um erro. */
export function useUsuario() {
  return useQuery({
    queryKey: ['me'],
    // Sem sessão a API responde 204 (sem corpo), e não 401, para o console do visitante ficar limpo.
    queryFn: async () => (await api<Usuario | undefined>('/auth/me')) ?? null,
    staleTime: Number.POSITIVE_INFINITY,
  })
}
