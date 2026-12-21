import { ArrowRight } from '@phosphor-icons/react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { Cabecalho, Esqueleto, Falha, Vazio } from '../components/ui'
import { api, type PrestadorPublico } from '../lib/api'
import { dinheiro, nomeDoFuso } from '../lib/datas'

/** Onde o cliente começa: os negócios de exemplo. Um prestador de verdade é alcançado pelo link que ele divulga. */
export function Vitrine() {
  const { data, isPending, error, refetch } = useQuery({
    queryKey: ['prestadores'],
    queryFn: () => api<PrestadorPublico[]>('/prestadores'),
  })

  return (
    <>
      <Cabecalho titulo="Onde você quer agendar?" />
      {isPending && (
        <div className="grid gap-3" aria-busy="true">
          <Esqueleto className="h-20" />
          <Esqueleto className="h-20" />
        </div>
      )}
      {error && <Falha erro={error} aoTentar={() => refetch()} />}
      {data?.length === 0 && <Vazio titulo="Nenhum negócio de exemplo no momento" />}
      {data && data.length > 0 && (
        <ul className="divide-y divide-line border-y border-line">
          {data.map((prestador) => {
            const menor = Math.min(...prestador.servicos.map((servico) => servico.preco))
            return (
              <li key={prestador.id}>
                <Link
                  to={`/agendar/${prestador.id}`}
                  className="group flex items-center justify-between gap-4 py-4 hover:bg-plane md:-mx-3 md:rounded-lg md:px-3"
                >
                  <span className="grid min-w-0 gap-1">
                    <span className="font-medium">{prestador.negocio}</span>
                    <span className="truncate text-sm text-ink-2">
                      {prestador.servicos.map((servico) => servico.nome).join(', ')}
                    </span>
                    <span className="text-[13px] text-ink-2">
                      {prestador.servicos.length > 0 && `A partir de ${dinheiro(menor).toLowerCase()} · `}
                      {nomeDoFuso(prestador.fuso)}
                    </span>
                  </span>
                  <span className="flex shrink-0 items-center gap-1.5 text-sm font-medium">
                    Ver horários
                    <ArrowRight
                      size={16}
                      aria-hidden
                      className="transition-transform duration-150 group-hover:translate-x-0.5"
                    />
                  </span>
                </Link>
              </li>
            )
          })}
        </ul>
      )}
      <p className="mt-6 max-w-[60ch] text-sm text-ink-2">
        Estes são negócios fictícios, para você testar. Um deles fica em Manaus, uma hora atrás de Brasília: os horários
        aparecem convertidos para o fuso do seu aparelho.
      </p>
    </>
  )
}
