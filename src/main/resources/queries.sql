-- a) (AG) Alunos, escolas e cursos
SELECT u.cc, u.nome AS aluno, es.nome AS escola,
       c.IdCurso || ' - ' || c.Nome AS curso
FROM aluno a
         JOIN utilizador u ON u.cc = a.cc
         JOIN curso c      ON c.IdCurso = a.IdCurso
         JOIN instituicao es ON es.IdInstituicao = a.IdInstituicao
ORDER BY u.cc;

-- b) Exames realizados na 1ª fase
SELECT e.IdExame, u.cc, u.nome AS aluno, d.Designacao AS disciplina, p.fase,
       es.nome AS escola, l.sala, l.DataExame + l.Hora AS data_hora
FROM exame e
         JOIN utilizador u   ON u.cc = e.cc
         JOIN prova p        ON p.IdEnun = e.IdEnun
         JOIN disciplina d   ON d.Codigo = p.Codigo
         JOIN local_exame l  ON l.IdLocal = e.IdLocal
         JOIN instituicao es ON es.IdInstituicao = l.IdInstituicao
WHERE p.Fase = 1 AND e.estado = 'Realizado'
ORDER BY u.cc, e.IdExame DESC;

-- c) (AG) Alunos que realizaram o exame no local de prova X e vigilantes
SELECT ua.cc AS cc_aluno, ua.nome AS aluno,
       uv.cc AS cc_vigilante, uv.nome AS vigilante
FROM exame e
         JOIN vigia v       ON v.IdLocal = e.IdLocal
         JOIN utilizador ua ON ua.cc = e.cc
         JOIN utilizador uv ON uv.cc = v.cc
WHERE e.IdLocal = ? AND e.estado = 'Realizado'
ORDER BY ua.cc, uv.cc;

-- d) Número de faltas por aluno
SELECT u.cc, u.nome AS aluno, COUNT(*) AS num_faltas
FROM exame e
         JOIN utilizador u ON u.cc = e.cc
WHERE e.estado = 'Faltou'
GROUP BY u.cc, u.nome
ORDER BY num_faltas DESC, u.cc DESC;  -- o resultado esperado desempata por CC decrescente

-- e) (AG) Faltas à prova X da 1ª fase
SELECT u.cc, u.nome AS aluno
FROM exame e
         JOIN utilizador u ON u.cc = e.cc
         JOIN prova p      ON p.IdEnun = e.IdEnun
         JOIN disciplina d ON d.Codigo = p.Codigo
WHERE e.estado = 'Faltou' AND p.Fase = 1 AND d.Designacao = ?
ORDER BY u.cc;

-- f) (AG) Provas criadas, vigiadas e classificadas por professor
SELECT u.cc, u.nome AS professor,
       COUNT(DISTINCT pc.IdEnun) AS provas_criador,
       COUNT(DISTINCT de.IdEnun)  AS provas_vigilante,
       COUNT(DISTINCT r.IdEnun)  AS provas_classificador
FROM professor pr
         JOIN utilizador u          ON u.cc = pr.cc
         LEFT JOIN cria pc          ON pc.cc = pr.cc
         LEFT JOIN vigia v          ON v.cc = pr.cc
         LEFT JOIN decorre_em de    ON de.IdLocal = v.IdLocal
         LEFT JOIN resposta r       ON r.ClassificadorCC = pr.cc
GROUP BY u.cc, u.nome
ORDER BY u.cc;

-- g) (AG) Responderam a todas as perguntas de X, 1ª fase (divisão)
SELECT u.cc, u.nome AS aluno
FROM exame e
         JOIN utilizador u ON u.cc = e.cc
         JOIN prova p      ON p.IdEnun = e.IdEnun
         JOIN disciplina d ON d.Codigo = p.Codigo
WHERE p.Fase = 1 AND d.Designacao = ? AND e.estado = 'Realizado'
  AND NOT EXISTS (
    SELECT 1 FROM pergunta q
    WHERE q.IdEnun = e.IdEnun
      AND NOT EXISTS (SELECT 1 FROM resposta r
                      WHERE r.IdExame = e.IdExame
                        AND r.Numero = q.Numero))
ORDER BY u.cc;

-- h) Respostas por corrigir e classificador atribuído
SELECT e.IdExame, ua.nome AS aluno, d.Designacao AS disciplina, r.Numero,
       r.Url AS url_imagem, up.cc AS cc_classificador, up.nome AS professor_classificador
FROM resposta r
         JOIN exame e       ON e.IdExame = r.IdExame
         JOIN utilizador ua ON ua.cc = e.cc
         JOIN utilizador up ON up.cc = r.ClassificadorCC
         JOIN prova p       ON p.IdEnun = e.IdEnun
         JOIN disciplina d  ON d.Codigo = p.Codigo
WHERE r.Nota IS NULL AND e.estado = 'Realizado'
ORDER BY e.IdExame, r.Numero DESC;

-- i) Exames realizados pelo aluno X
SELECT n.IdExame, d.Designacao AS disciplina, p.Fase, nf.NotaFinal AS nota_final
FROM exame n
         JOIN NotaFinal nf  ON nf.IdExame = n.IdExame
         JOIN utilizador u ON u.cc = n.cc
         JOIN prova p      ON p.IdEnun = n.IdEnun
         JOIN disciplina d ON d.Codigo = p.Codigo
WHERE u.nome = ? AND n.Estado = 'Realizado'
ORDER BY n.IdExame;

-- j) Notas acima da média da disciplina na 1ª fase
WITH notas AS (
    SELECT n.cc, p.Codigo, p.Fase, nf.NotaFinal AS nota_final
    FROM exame n
             JOIN NotaFinal nf  ON nf.IdExame = n.IdExame
             JOIN prova p ON p.IdEnun = n.IdEnun
    WHERE p.Fase = 1 AND nf.NotaFinal IS NOT NULL
), medias AS (
    SELECT Codigo, AVG(nota_final) AS media
    FROM notas
    GROUP BY Codigo
)
SELECT u.cc, u.nome AS aluno, d.Designacao AS disciplina, n.fase, n.nota_final AS nota_aluno
FROM notas n
         JOIN medias m     ON m.Codigo = n.Codigo
         JOIN utilizador u ON u.cc = n.cc
         JOIN disciplina d ON d.Codigo = n.Codigo
WHERE n.nota_final > m.media
ORDER BY u.cc, d.Designacao;

-- k) Ranking das escolas em X, 1ª fase
SELECT es.nome AS escola, ROUND(AVG(nf.NotaFinal), 2) AS media_matematica_1a_fase
FROM exame n
         JOIN NotaFinal nf  ON nf.IdExame = n.IdExame
         JOIN prova p       ON p.IdEnun = n.IdEnun
         JOIN disciplina d  ON d.Codigo = p.Codigo
         JOIN local_exame l ON l.IdLocal = n.IdLocal
         JOIN instituicao es ON es.IdInstituicao = l.IdInstituicao
WHERE p.Fase = 1 AND d.Designacao = ? AND nf.NotaFinal IS NOT NULL
GROUP BY es.IdInstituicao, es.nome
ORDER BY media_matematica_1a_fase DESC;

