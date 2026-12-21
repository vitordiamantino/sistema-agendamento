# Encaixe: agendamento de horários sem conflito

Aplicativo web de agendamento com dois papéis. O prestador cadastra serviços e a grade da semana; o cliente abre o
link dele, escolhe um horário livre e marca. Projeto de portfólio: o objetivo é mostrar controle de concorrência
feito no banco, autorização por papel e tratamento correto de fuso horário.

**Demo:** ainda não publicada. O endereço entra aqui quando a API e o front forem ao ar.

![Tela de agendamento do Encaixe: escolha de serviço, dia e horário livre](docs/agendar.png)

Na tela de entrada há dois botões, **Testar como cliente** e **Testar como prestador**. Cada um cria uma conta
descartável, apagada na primeira limpeza depois de 24 horas (todo dia às 03:15 e a cada subida da API). A do
prestador já nasce com serviços, grade e alguns horários marcados.

![Agenda do prestador, agrupada por dia, com o link de agendamento para divulgar](docs/agenda.png)

## O que faz

- **Conta:** cadastro e login com e-mail e senha, escolha do papel no cadastro, contas de demonstração e exclusão
  da conta com tudo o que está ligado a ela.
- **Prestador:** serviços com nome, duração e preço; grade semanal com até três trechos por dia; nome do negócio e
  fuso horário; agenda por dia; link de agendamento para divulgar.
- **Cliente:** escolhe serviço e dia, vê os horários livres de meia em meia hora, confirma e acompanha em "Meus
  horários". Os dois lados podem cancelar um horário que ainda não começou.
- **Fuso:** os horários aparecem no fuso do aparelho de quem olha. Quando ele é diferente do fuso do prestador, a
  tela avisa e mostra também a hora no local do atendimento.

## Stack

| Camada | Tecnologia |
|---|---|
| API | Java 21, Spring Boot 4, Spring Security, Spring Data JPA, JdbcClient, Flyway |
| Banco | PostgreSQL 18, com a extensão `btree_gist` |
| Front | React 19, TypeScript, Vite, Tailwind CSS 4, TanStack Query, React Router |
| Testes | JUnit 5, Testcontainers, MockMvc, Vitest, Playwright |
| Qualidade | Biome, Knip, commitlint, GitHub Actions, Dependabot |

## Decisões técnicas

**Quem garante que não há dois agendamentos no mesmo horário é o banco.** Conferir "o horário está livre?" e gravar
em seguida são dois passos, e entre eles outro pedido pode passar. Por isso a regra é uma constraint de exclusão
da tabela ([`V1__schema.sql`](api/src/main/resources/db/migration/V1__schema.sql)):

```sql
CONSTRAINT agendamento_prestador_livre
    EXCLUDE USING gist (prestador_id WITH =, tstzrange(inicio, fim) WITH &&)
    WHERE (status = 'CONFIRMADO')
```

Dois agendamentos confirmados do mesmo prestador não podem ter intervalos que se cruzam. Não é só "mesmo início":
um atendimento de uma hora às 10:00 também barra outro às 10:30. O intervalo é fechado no começo e aberto no fim,
então um atendimento pode começar na hora em que o anterior termina. Cancelar tira a linha da regra e o horário
volta a ficar livre. Uma segunda constraint igual, por cliente, impede a mesma pessoa de estar em dois lugares.
A API traduz a violação em `409 Conflict`, e a constraint é testada direto no repositório, sem passar pela
conferência da API.

**A constraint garante o dado; a fila garante a resposta.** Só com a constraint, oito pedidos simultâneos pelo mesmo
horário nunca gravavam dois, mas os INSERTs esperavam uns pelos outros até o Postgres detectar deadlock: parte dos
pedidos recebia erro 500 e, em algumas rodadas, ninguém ficava com o horário. O `POST` agora pega duas travas
consultivas (`pg_advisory_xact_lock`), uma do cliente e outra do prestador, e só então confere e grava. Pedidos para
prestadores diferentes continuam em paralelo. O teste repete a disputa dez vezes, com um 201 e sete 409 em todas. A
trava do cliente também faz valer o limite de 10 horários futuros quando os pedidos chegam juntos.

**O que vem do front nunca é aceito sem conferir.** O `POST /api/agendamentos` recebe só o serviço e o instante.
O servidor recalcula os horários livres daquele dia e recusa o que não estiver na lista: fora da grade, fora do
passo de 30 minutos, no passado ou além de 60 dias. A duração e o prestador vêm do serviço, lidos no banco.

**Instantes em UTC, grade em hora local.** Todo agendamento é guardado em `TIMESTAMPTZ`. Já a grade semanal é
"segunda, das 09:00 às 12:00" na hora de relógio do prestador, que tem um fuso IANA (`America/Manaus`). O cálculo
dos horários livres ([`Horarios.java`](api/src/main/java/com/vitordiamantino/agendamento/agenda/Horarios.java)) é
uma função pura que converte cada horário da grade para instante naquele dia e naquele fuso. Por isso continua
certo nos dias de mudança de horário de verão: a hora que o relógio pula não é oferecida, e a hora que acontece
duas vezes não gera horário duplicado. Os dois casos têm teste, com as datas de 2026 em Nova York.

**Papel conferido no servidor.** As rotas `/api/prestador/**` exigem o papel de prestador e só o cliente pode
marcar horário, pelas regras do Spring Security. Dentro do papel, o dono entra na própria consulta: pedir o
serviço ou o agendamento de outra conta responde 404 (e não 403), para não revelar que o registro existe.

**Sessão em cookie `HttpOnly`, com proteção contra CSRF.** O JavaScript não enxerga a sessão, então nada de token
em `localStorage`. O front chama `/api/*` na mesma origem (proxy do Vite em desenvolvimento, rewrite da Vercel em
produção), o que dispensa CORS. Escritas levam o token de CSRF no cabeçalho `X-XSRF-TOKEN`.

**A lista pública não mostra conteúdo de usuário.** Só os negócios de exemplo, criados na subida da API, aparecem
na lista inicial. Um prestador que se cadastra é alcançado pelo link que ele mesmo divulga. Assim ninguém usa a
vitrine de um projeto de portfólio para publicar texto próprio.

**O esquema é do Flyway.** O Hibernate roda com `ddl-auto=validate`: se a entidade e a migração divergirem, a
aplicação não sobe.

**O que foi combinado não muda.** O agendamento guarda uma cópia do nome e do preço do serviço na hora de marcar.
Se o prestador reajustar o preço depois, quem já marcou continua vendo o valor antigo.

**Erros previsíveis têm resposta própria.** Validação e regra de negócio saem como `ProblemDetail` (RFC 9457), com a
mensagem de cada campo nos formulários. Falta de sessão (401) e de permissão (403) vêm direto do Spring Security.

## Como rodar

Precisa de Docker, Java 21 e Node 22.

```bash
docker compose up -d db          # Postgres na porta 5434

cd api
./mvnw spring-boot:run           # API em http://localhost:8080

cd ../web
npm install
npm run dev                      # interface em http://localhost:5173
```

As migrações rodam sozinhas na subida da API. Para subir a API em contêiner em vez de pelo Maven:
`docker compose --profile api up -d`. As variáveis de ambiente estão descritas em [`.env.example`](.env.example).

## Testes

```bash
cd api && ./mvnw verify          # 58 testes; o Testcontainers sobe um Postgres real
cd web && npm test               # datas, fusos e formatadores
cd web && npm run e2e            # Playwright: cliente marca um horário e ele some da lista
```

- **Horários livres:** janelas, atendimento que não cabe no buraco entre dois outros, horário que já passou e os
  dois dias de mudança de horário de verão.
- **Conflito:** sobreposição recusada pelo banco, horários encostados aceitos, cancelamento que libera o horário,
  oito pedidos simultâneos em que só um passa e dezoito da mesma conta em que só dez passam.
- **Segurança:** sem sessão a API responde 401, escrita sem token de CSRF responde 403, cada papel só alcança as
  próprias rotas e uma conta não lê nem altera o dado de outra.
- **Ponta a ponta:** o Playwright entra como cliente, marca um horário, confere em "Meus horários" e volta para ver
  que aquele horário não é mais oferecido, com o console do navegador limpo.

A integração contínua roda tudo isso a cada pull request, mais lint, tipos, build e auditoria de dependências.

## Estrutura

```
api/    Spring Boot. Pacotes por assunto: auth, prestador (perfil, serviços, grade), agenda, config
web/    React. pages/ (telas), components/ (interface), lib/ (API, datas e fusos, sessão), e2e/
docs/   capturas de tela usadas neste README
```

## Limites conhecidos

- **Passo fixo de 30 minutos.** Um serviço de 45 minutos é oferecido às 09:00, 09:30 e assim por diante. Passo por
  prestador é uma melhoria possível.
- **Sem aviso por e-mail.** Marcar e cancelar aparecem só na agenda de cada lado.
- **Horários de exemplo podem ser ocupados.** Contas de demonstração marcam horários nos negócios de exemplo; cada
  conta tem limite de 10 horários futuros e, ao ser apagada, leva os agendamentos junto. Contas comuns também podem
  marcar neles e não são apagadas pela limpeza.
- **Sessão e limite de requisições ficam na memória da API.** Com uma instância só, basta. Com mais de uma, os
  dois iriam para um armazenamento compartilhado.
- **Hospedagem gratuita dorme.** Depois de um tempo parada, a API demora para acordar e a sessão aberta se perde.
  A tela de entrada avisa quando o servidor está acordando.

## Autor

Vitor Diamantino. [github.com/vitordiamantino](https://github.com/vitordiamantino)
