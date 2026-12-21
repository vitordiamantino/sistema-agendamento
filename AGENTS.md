# Sistema de Agendamento (Encaixe)

Monorepo: `api/` (Java 21, Spring Boot, PostgreSQL, Flyway) e `web/` (React, Vite, TypeScript, Tailwind). O
`README.md` explica o que é, como rodar e as decisões técnicas.

## Comandos

| O quê | Onde | Comando |
|---|---|---|
| Banco local (porta 5434) | raiz | `docker compose up -d db` |
| Testes da API (precisa do Docker) | `api/` | `./mvnw verify` |
| API local | `api/` | `./mvnw spring-boot:run` |
| Front local | `web/` | `npm run dev` |
| Lint e formato | `web/` | `npm run lint` (corrige com `npm run format`) |
| Testes de unidade do front | `web/` | `npm test` |
| Ponta a ponta | `web/` | `npm run e2e` |

## Regras do projeto

- Conflito de horário é regra do banco (constraints `agendamento_prestador_livre` e `agendamento_cliente_livre`).
  Não trocar por conferência na aplicação: entre conferir e gravar, outro pedido passa.
- Instante é `Instant` no Java e `TIMESTAMPTZ` no banco. Hora de relógio (`LocalTime`) só existe na grade semanal,
  sempre junto do fuso IANA do prestador. Nunca somar horas em hora local: converter para instante e somar lá.
- O horário pedido pelo front é recalculado no servidor antes de gravar. Preço é `BigDecimal` e `NUMERIC(10,2)`.
- O papel é conferido no `SecurityConfig`; o dono do recurso entra na consulta, lido da sessão. Recurso de outra
  conta responde 404.
- Mudança de esquema é uma migração nova em `api/src/main/resources/db/migration/`. Migração publicada não se edita.
- O front fala com a API só por `web/src/lib/api.ts`, em `/api/*` (mesma origem). Sem token em `localStorage`.
- Datas na interface passam por `web/src/lib/datas.ts`, com o fuso explícito.
- Texto da interface em português, sem travessão.

## Padrão de trabalho (qualquer agente, qualquer modelo)

- Toda correção, melhoria ou função nova: Issue no GitHub antes de codar, branch própria e PR com `Closes #N`.
- Merge na branch de produção é deploy e só acontece com aval humano. Urgência com aval: Issue e PR em até 24h.
- Interface: dado assíncrono com skeleton, lazy loading e progresso; mudança de estado com entrada, saída e carregamento
  suaves; `prefers-reduced-motion` respeitado; conteúdo estático sem skeleton falso. Referência:
  https://github.com/kylezantos/design-motion-principles
- Sistema: Sentry sem dado pessoal, Biome, commitlint, Knip, testes unitários e de integração, Playwright nos fluxos
  críticos e Codecov. arch-contract em TypeScript; Stryker em módulo de dinheiro, autenticação e dado sensível;
  OpenTelemetry com backend de várias etapas.
