export type Papel = 'PRESTADOR' | 'CLIENTE'

export interface Usuario {
  id: number
  nome: string
  email: string
  papel: Papel
  demo: boolean
}

interface ServicoPublico {
  id: number
  nome: string
  duracaoMin: number
  preco: number
}

export interface Servico extends ServicoPublico {
  ativo: boolean
}

export interface PrestadorPublico {
  id: number
  negocio: string
  /** Fuso IANA do local do atendimento, como America/Sao_Paulo. */
  fuso: string
  servicos: ServicoPublico[]
}

export interface Perfil {
  negocio: string
  fuso: string
}

/** Um trecho da grade semanal, na hora local do prestador. diaSemana: 1 é segunda, 7 é domingo. */
export interface Janela {
  diaSemana: number
  inicio: string
  fim: string
}

export interface Agendamento {
  id: number
  /** Instantes em UTC (ISO 8601). Quem exibe converte para o fuso de quem lê. */
  inicio: string
  fim: string
  status: 'CONFIRMADO' | 'CANCELADO'
  servico: string
  preco: number
  prestadorId: number
  negocio: string
  fuso: string
  cliente: string
}

export class ErroApi extends Error {
  status: number
  /** Mensagem por campo, quando a API recusa o formulário (400). */
  campos: Record<string, string>

  constructor(mensagem: string, status: number, campos: Record<string, string> = {}) {
    super(mensagem)
    this.status = status
    this.campos = campos
  }
}

function tokenCsrf(): string | undefined {
  const achado = document.cookie.match(/(?:^|; )XSRF-TOKEN=([^;]+)/)
  return achado ? decodeURIComponent(achado[1]) : undefined
}

/**
 * Única porta de saída para a API. A sessão vai em cookie HttpOnly (o JavaScript não a enxerga); em toda escrita
 * o token de CSRF, que vem em outro cookie, volta no cabeçalho X-XSRF-TOKEN.
 */
export async function api<T>(caminho: string, opcoes: { metodo?: string; corpo?: unknown } = {}): Promise<T> {
  const metodo = opcoes.metodo ?? 'GET'
  const headers: Record<string, string> = {}
  if (metodo !== 'GET') {
    if (!tokenCsrf()) await fetch('/api/auth/csrf')
    headers['X-XSRF-TOKEN'] = tokenCsrf() ?? ''
  }
  if (opcoes.corpo !== undefined) headers['Content-Type'] = 'application/json'

  let resposta: Response
  try {
    resposta = await fetch(`/api${caminho}`, {
      method: metodo,
      headers,
      body: opcoes.corpo === undefined ? undefined : JSON.stringify(opcoes.corpo),
    })
  } catch {
    throw new ErroApi('Sem conexão com o servidor. Confira sua internet e tente de novo.', 0)
  }
  if (resposta.status === 204) return undefined as T
  const json = await resposta.json().catch(() => null)
  if (!resposta.ok) {
    // O 429 pode vir do firewall da Vercel, que não manda `detail`.
    const reserva =
      resposta.status === 429 ? 'Muitas tentativas. Aguarde um minuto.' : 'Algo deu errado. Tente de novo.'
    throw new ErroApi(json?.detail ?? reserva, resposta.status, json?.campos)
  }
  return json as T
}
