import { WarningCircle, X } from '@phosphor-icons/react'
import { type ButtonHTMLAttributes, type ReactNode, useEffect, useRef } from 'react'

const VARIANTES = {
  primario: 'bg-btn text-btn-ink',
  secundario: 'border border-axis bg-surface text-ink hover:bg-plane',
  perigo: 'bg-danger text-white',
  fantasma: 'text-ink-2 hover:bg-plane hover:text-ink',
}

export function Botao({
  variante = 'primario',
  className = '',
  type = 'button',
  ...resto
}: ButtonHTMLAttributes<HTMLButtonElement> & { variante?: keyof typeof VARIANTES }) {
  return (
    <button
      type={type}
      className={`inline-flex h-10 shrink-0 items-center justify-center gap-2 whitespace-nowrap rounded-lg px-4 text-sm font-medium transition-transform duration-100 active:scale-[0.97] disabled:pointer-events-none disabled:opacity-50 ${VARIANTES[variante]} ${className}`}
      {...resto}
    />
  )
}

export function BotaoIcone({
  rotulo,
  className = '',
  ...resto
}: ButtonHTMLAttributes<HTMLButtonElement> & { rotulo: string }) {
  return (
    <button
      type="button"
      aria-label={rotulo}
      title={rotulo}
      className={`inline-flex size-9 shrink-0 items-center justify-center rounded-lg text-ink-2 hover:bg-plane hover:text-ink disabled:opacity-40 ${className}`}
      {...resto}
    />
  )
}

/** Classe dos campos de formulário. 16px no celular evita o zoom automático do iOS ao focar. */
export const entrada =
  'h-10 w-full rounded-lg border border-axis bg-surface px-3 text-base text-ink placeholder:text-ink-2 md:text-sm'

export function Campo({ rotulo, erro, children }: { rotulo: string; erro?: string; children: ReactNode }) {
  return (
    // biome-ignore lint/a11y/noLabelWithoutControl: o campo chega em children, dentro do label
    <label className="grid min-w-0 gap-1.5 text-sm">
      <span className="font-medium">{rotulo}</span>
      {children}
      {erro && (
        <span role="alert" className="text-[13px] text-critical-text">
          {erro}
        </span>
      )}
    </label>
  )
}

export function Aviso({ children }: { children: ReactNode }) {
  return (
    <p role="alert" className="flex items-start gap-2 text-sm text-critical-text">
      <WarningCircle size={18} weight="fill" className="mt-px shrink-0" aria-hidden />
      <span>{children}</span>
    </p>
  )
}

/** Diálogo nativo: foco preso, Esc fecha e fundo inerte vêm do navegador. A animação está em index.css. */
export function Dialogo({
  aberto,
  aoFechar,
  titulo,
  children,
}: {
  aberto: boolean
  aoFechar: () => void
  titulo: string
  children: ReactNode
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const dialogo = ref.current
    if (!dialogo) return
    if (aberto && !dialogo.open) {
      dialogo.showModal()
      // O navegador foca o botão de fechar; em formulário, o foco útil é o primeiro campo de digitar.
      dialogo.querySelector<HTMLElement>('input:not([type=radio]), select, textarea')?.focus()
    }
    if (!aberto && dialogo.open) dialogo.close()
  }, [aberto])

  return (
    // biome-ignore lint/a11y/useKeyWithClickEvents: o clique só fecha pelo fundo; no teclado, o Esc do dialog nativo faz o mesmo
    <dialog
      ref={ref}
      className="dialogo m-auto w-[min(92vw,440px)] rounded-xl border border-line bg-surface p-0 text-ink shadow-xl"
      onClose={aoFechar}
      onClick={(evento) => {
        if (evento.target === evento.currentTarget) aoFechar()
      }}
    >
      <div className="grid gap-5 p-5">
        <div className="flex items-center justify-between gap-4">
          <h2 className="text-base font-semibold">{titulo}</h2>
          <BotaoIcone rotulo="Fechar" onClick={aoFechar} className="-mr-2">
            <X size={18} aria-hidden />
          </BotaoIcone>
        </div>
        {children}
      </div>
    </dialog>
  )
}

/** Bloco no formato do conteúdo que vai chegar. Parado de propósito: nada de pulso em loop. */
export function Esqueleto({ className = '' }: { className?: string }) {
  return <div aria-hidden className={`rounded-md bg-line ${className}`} />
}

export function Vazio({ titulo, children }: { titulo: string; children?: ReactNode }) {
  return (
    <div className="grid justify-items-start gap-3 rounded-xl border border-dashed border-axis px-5 py-8">
      <p className="font-medium">{titulo}</p>
      {children}
    </div>
  )
}

export function Falha({ erro, aoTentar }: { erro: unknown; aoTentar: () => void }) {
  return (
    <div className="grid justify-items-start gap-3 rounded-xl border border-line px-5 py-6">
      <Aviso>{erro instanceof Error ? erro.message : 'Não foi possível carregar.'}</Aviso>
      <Botao variante="secundario" onClick={aoTentar}>
        Tentar de novo
      </Botao>
    </div>
  )
}

export function Cabecalho({ titulo, children }: { titulo: string; children?: ReactNode }) {
  return (
    <div className="mb-6 flex flex-wrap items-center justify-between gap-x-6 gap-y-3">
      <h1 className="text-xl font-semibold tracking-tight">{titulo}</h1>
      <div className="flex flex-wrap items-center gap-3">{children}</div>
    </div>
  )
}
