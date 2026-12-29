CREATE TABLE academico.alunos (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome VARCHAR(160) NOT NULL,
    email VARCHAR(254) NOT NULL
);

CREATE TABLE academico.cursos (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome VARCHAR(160) NOT NULL
);

CREATE TABLE academico.disciplinas (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nome VARCHAR(160) NOT NULL,
    curso_id BIGINT NOT NULL,
    CONSTRAINT fk_disciplinas_curso FOREIGN KEY (curso_id)
        REFERENCES academico.cursos (id) ON DELETE RESTRICT
);

CREATE TABLE academico.turmas (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo VARCHAR(40) NOT NULL,
    disciplina_id BIGINT NOT NULL,
    capacidade INTEGER NOT NULL,
    status VARCHAR(16) NOT NULL,
    CONSTRAINT fk_turmas_disciplina FOREIGN KEY (disciplina_id)
        REFERENCES academico.disciplinas (id) ON DELETE RESTRICT,
    CONSTRAINT ck_turmas_capacidade_positiva CHECK (capacidade > 0),
    CONSTRAINT ck_turmas_status CHECK (status IN ('ABERTA', 'FECHADA'))
);

CREATE TABLE academico.matriculas (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    aluno_id BIGINT NOT NULL,
    turma_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    CONSTRAINT fk_matriculas_aluno FOREIGN KEY (aluno_id)
        REFERENCES academico.alunos (id) ON DELETE RESTRICT,
    CONSTRAINT fk_matriculas_turma FOREIGN KEY (turma_id)
        REFERENCES academico.turmas (id) ON DELETE RESTRICT,
    CONSTRAINT uk_matriculas_aluno_turma UNIQUE (aluno_id, turma_id),
    CONSTRAINT ck_matriculas_status CHECK (status IN ('PENDENTE', 'CONFIRMADA', 'CANCELADA'))
);

CREATE INDEX idx_disciplinas_curso ON academico.disciplinas (curso_id);
CREATE INDEX idx_turmas_disciplina ON academico.turmas (disciplina_id);
CREATE INDEX idx_matriculas_turma_status ON academico.matriculas (turma_id, status);
