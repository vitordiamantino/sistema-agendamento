-- btree_gist deixa uma constraint de exclusão comparar uma coluna comum (o prestador) por igualdade junto com o
-- intervalo de tempo.
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE usuario (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome       VARCHAR(80)  NOT NULL,
    email      VARCHAR(160) NOT NULL UNIQUE,
    senha_hash VARCHAR(100) NOT NULL,
    papel      VARCHAR(9)   NOT NULL CHECK (papel IN ('PRESTADOR', 'CLIENTE')),
    demo       BOOLEAN      NOT NULL DEFAULT FALSE,
    criado_em  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Perfil de quem atende. O fuso é o nome IANA (America/Sao_Paulo): a grade de horários é escrita na hora local dele.
CREATE TABLE prestador (
    usuario_id BIGINT PRIMARY KEY REFERENCES usuario (id) ON DELETE CASCADE,
    negocio    VARCHAR(80) NOT NULL,
    fuso       VARCHAR(40) NOT NULL,
    vitrine    BOOLEAN     NOT NULL DEFAULT FALSE
);

CREATE TABLE servico (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    prestador_id BIGINT         NOT NULL REFERENCES prestador (usuario_id) ON DELETE CASCADE,
    nome         VARCHAR(60)    NOT NULL,
    duracao_min  INT            NOT NULL CHECK (duracao_min BETWEEN 10 AND 480),
    preco        NUMERIC(10, 2) NOT NULL CHECK (preco >= 0),
    ativo        BOOLEAN        NOT NULL DEFAULT TRUE,
    UNIQUE (prestador_id, nome)
);

-- Grade semanal: em que horas de cada dia da semana (1 = segunda, 7 = domingo) o prestador atende.
CREATE TABLE disponibilidade (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    prestador_id BIGINT NOT NULL REFERENCES prestador (usuario_id) ON DELETE CASCADE,
    dia_semana   INT    NOT NULL CHECK (dia_semana BETWEEN 1 AND 7),
    inicio       TIME   NOT NULL,
    fim          TIME   NOT NULL,
    CHECK (fim > inicio),
    UNIQUE (prestador_id, dia_semana, inicio)
);

-- O instante do atendimento é guardado em UTC (TIMESTAMPTZ); o fuso só entra na hora de mostrar.
CREATE TABLE agendamento (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    prestador_id BIGINT      NOT NULL REFERENCES prestador (usuario_id) ON DELETE CASCADE,
    cliente_id   BIGINT      NOT NULL REFERENCES usuario (id) ON DELETE CASCADE,
    servico_id   BIGINT      NOT NULL REFERENCES servico (id),
    -- Nome e preço são copiados do serviço na hora de marcar: editar o serviço depois não reescreve o que foi combinado.
    servico_nome VARCHAR(60)    NOT NULL,
    preco        NUMERIC(10, 2) NOT NULL,
    inicio       TIMESTAMPTZ NOT NULL,
    fim          TIMESTAMPTZ NOT NULL,
    status       VARCHAR(10) NOT NULL DEFAULT 'CONFIRMADO' CHECK (status IN ('CONFIRMADO', 'CANCELADO')),
    criado_em    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (fim > inicio),
    -- A regra central do sistema mora no banco: dois agendamentos confirmados do mesmo prestador não se sobrepõem.
    -- Duas requisições simultâneas para o mesmo horário disputam esta constraint, e só uma grava. O intervalo é
    -- fechado no início e aberto no fim, então um atendimento pode começar na hora exata em que o anterior termina.
    CONSTRAINT agendamento_prestador_livre
        EXCLUDE USING gist (prestador_id WITH =, tstzrange(inicio, fim) WITH &&) WHERE (status = 'CONFIRMADO'),
    -- A mesma regra para o cliente: ninguém fica com dois compromissos confirmados na mesma hora.
    CONSTRAINT agendamento_cliente_livre
        EXCLUDE USING gist (cliente_id WITH =, tstzrange(inicio, fim) WITH &&) WHERE (status = 'CONFIRMADO')
);
