import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet
import java.sql.SQLException

data class QueryEntry(
    val key: String,
    val description: String,
    val sql: String
)

fun loadQueries(resourcePath: String): Map<String, QueryEntry> {
    val content = object {}.javaClass.getResourceAsStream(resourcePath)
        ?.bufferedReader(Charsets.UTF_8)
        ?.readText()
        ?: error("Ficheiro nao encontrado: $resourcePath")

    val headerRegex = Regex("(?m)^--\\s*([a-z])\\)\\s*(.+)$")
    val matches = headerRegex.findAll(content).toList()

    return matches.mapIndexed { index, match ->
        val key = match.groupValues[1].lowercase()
        val description = match.groupValues[2].trim()
        val sqlStart = match.range.last + 1
        val sqlEnd = if (index + 1 < matches.size) matches[index + 1].range.first else content.length
        val sql = content.substring(sqlStart, sqlEnd).trim()

        key to QueryEntry(key, description, sql)
    }.toMap()
}

// OPERAÇÃO DE INSERT
fun handleInsertVigia(connection: Connection) {
    println("\n--- Atribuir Vigilante a um Local de Exame ---")

    // 1. Ler inputs X (CC) e Y (IdLocal)
    print("Introduza o CC do professor vigilante (X): ")
    val cc = readlnOrNull()?.trim().orEmpty()
    if (cc.isBlank()) {
        println("Erro de validacao: O CC nao pode estar vazio.\n")
        return
    }

    print("Introduza o ID do Local de Exame (Y): ")
    val idLocal = readlnOrNull()?.trim()?.toIntOrNull()
    if (idLocal == null || idLocal <= 0) {
        println("Erro de validacao: O IdLocal deve ser um numero inteiro positivo.\n")
        return
    }

    // Queries de verificação de regras de negócio

    // O professor não pode realizar exame como aluno no mesmo local
    val checkConflitoAlunoSql = "SELECT 1 FROM exame WHERE cc = ? AND IdLocal = ?"

    // Professor tem de pertencer a instituicao do local que invigila
    val checkInstituicaoSql = """
        SELECT 1
        FROM professor pr, local_exame l
        WHERE pr.cc = ? AND l.IdLocal = ?
          AND pr.IdInstituicao <> l.IdInstituicao
    """.trimIndent()

    // Professor não pode estar habilitado a lecionar (MINISTRA) a disciplina avaliada nesse local
    val checkConflitoMinistraSql = """
        SELECT d.Designacao
        FROM exame e
        JOIN prova p      ON p.IdEnun = e.IdEnun
        JOIN ministra m   ON m.Codigo = p.Codigo
        JOIN disciplina d ON d.Codigo = p.Codigo
        WHERE e.IdLocal = ? AND m.cc = ?
        LIMIT 1
    """.trimIndent()



    // Professor não pode vigiar outro local na mesma DataExame e Hora
    val checkConflitoHorarioSql = """
        SELECT l_existente.IdLocal, l_existente.sala, l_existente.DataExame, l_existente.Hora
        FROM vigia v
        JOIN local_exame l_existente ON l_existente.IdLocal = v.IdLocal
        JOIN local_exame l_novo      ON l_novo.IdLocal = ?
        WHERE v.cc = ?
          AND l_existente.IdLocal <> l_novo.IdLocal
          AND l_existente.DataExame = l_novo.DataExame
          AND l_existente.Hora = l_novo.Hora
        LIMIT 1
    """.trimIndent()

    val insertSql = "INSERT INTO VIGIA (CC, IdLocal) VALUES (?, ?)"

    // Trata as operacoes como uma transacao, so executa se todas passarem
    connection.autoCommit = false
    try {
        val hasExamConflict = connection.prepareStatement(checkConflitoAlunoSql).use { stmt ->
            stmt.setString(1, cc)
            stmt.setInt(2, idLocal)
            stmt.executeQuery().use { it.next() }
        }
        if (hasExamConflict) {
            println("\nOperacao recusada: O utilizador '$cc' esta inscrito como aluno no local $idLocal.\n")
            connection.rollback()
            return
        }

        val wrongInstitution = connection.prepareStatement(checkInstituicaoSql).use { stmt ->
            stmt.setString(1, cc)
            stmt.setInt(2, idLocal)
            stmt.executeQuery().use { it.next() }
        }
        if (wrongInstitution) {
            println("\nOperacao recusada: O professor vigilante '$cc' nao pertence a instituicao do local $idLocal.\n")
            connection.rollback()
            return
        }

        val conflictingSubject: String? = connection.prepareStatement(checkConflitoMinistraSql).use { stmt ->
            stmt.setInt(1, idLocal)
            stmt.setString(2, cc)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getString("Designacao") else null
            }
        }
        if (conflictingSubject != null) {
            println("\nOperacao recusada: O professor vigilante '$cc' esta habilitado a lecionar '$conflictingSubject', disciplina avaliada no local $idLocal.\n")
            connection.rollback()
            return
        }

        val scheduleConflict: String? = connection.prepareStatement(checkConflitoHorarioSql).use { stmt ->
            stmt.setInt(1, idLocal)
            stmt.setString(2, cc)
            stmt.executeQuery().use { rs ->
                if (rs.next()) {
                    val existingLocal = rs.getInt("IdLocal")
                    val sala = rs.getString("sala")
                    val data = rs.getDate("DataExame")
                    val hora = rs.getTime("Hora")
                    "Local $existingLocal (Sala $sala) no dia $data as $hora"
                } else null
            }
        }
        if (scheduleConflict != null) {
            println("\nOperacao recusada: O professor vigilante '$cc' ja esta a vigiar o $scheduleConflict.\n")
            connection.rollback()
            return
        }

        // Executa a inserção se todas as regras passarem
        connection.prepareStatement(insertSql).use { stmt ->
            stmt.setString(1, cc)
            stmt.setInt(2, idLocal)
            stmt.executeUpdate()
        }

        connection.commit()
        println("\nSucesso. Vigilante (CC: $cc) atribuido ao local $idLocal.\n")
    } catch (e: SQLException) {         // Se falhar, executa o rollback
        connection.rollback()
        printFriendlySqlError(e)
    } finally {
        connection.autoCommit = true
    }
}


fun printFriendlySqlError(e: SQLException) {
    val message = when (e.sqlState) {
        "23505" -> "Este professor ja esta atribuido como vigilante neste local (registo duplicado)."
        "23503" -> "O professor vigilante indicado ou o IdLocal nao existem na base de dados."
        "23514" -> "Os dados violam uma restricao da base de dados."
        else -> "Erro na base de dados [${e.sqlState}]: ${e.message}"
    }
    println("\nOperacao cancelada: $message\n")
}


// Execução dos SELECTs lidos de queries.sql (Alíneas a - k)
fun executeAndPrintTable(connection: Connection, query: QueryEntry) {
    println("\n>>> A executar [${query.key}) ${query.description}]...")
    val cleanSql = query.sql.removeSuffix(";")

    // Recolhe o input X para as alíneas parametrizadas (c, e, g, i, k)
    val parameter: Any? = when (query.key) {
        "c" -> {
            print("Introduza o ID do Local de Prova (X): ")
            val idLocal = readlnOrNull()?.trim()?.toIntOrNull()
            if (idLocal == null) {
                println("Erro de validacao: O ID do local deve ser um número inteiro positivo.\n")
                return
            }
            idLocal
        }
        "e", "g", "k" -> {
            print("Introduza a Designação da Disciplina (ex: Portugues, Matematica): ")
            val disciplina = readlnOrNull()?.trim().orEmpty()
            if (disciplina.isBlank()) {
                println("Erro de validacao: A disciplina nao pode estar vazia.\n")
                return
            }
            disciplina
        }
        "i" -> {
            print("Introduza o Nome do Aluno (ex: A1): ")
            val nomeAluno = readlnOrNull()?.trim().orEmpty()
            if (nomeAluno.isBlank()) {
                println("Erro de validacao: O nome do aluno nao pode estar vazio.\n")
                return
            }
            nomeAluno
        }
        else -> null
    }

    println()
    connection.prepareStatement(cleanSql).use { stmt ->
        if (parameter != null) {
            stmt.setObject(1, parameter)
        }
        stmt.executeQuery().use { rs ->
            printResultSetAsTable(rs)
        }
    }
}


fun printResultSetAsTable(rs: ResultSet) {
    val meta = rs.metaData
    val columnCount = meta.columnCount
    val headers = (1..columnCount).map { meta.getColumnLabel(it) }

    val rows = mutableListOf<List<String>>()
    while (rs.next()) {
        rows.add((1..columnCount).map { col -> rs.getString(col) ?: "NULL" })
    }

    if (rows.isEmpty()) {
        println("(Sem resultados encontrados)\n")
        return
    }

    val colWidths = headers.indices.map { colIdx ->
        maxOf(headers[colIdx].length, rows.maxOf { it[colIdx].length })
    }

    val separator = colWidths.joinToString("-+-", prefix = "+-", postfix = "-+") { "-".repeat(it) }
    val formatRow: (List<String>) -> String = { row ->
        row.mapIndexed { i, cell -> cell.padEnd(colWidths[i]) }
            .joinToString(" | ", prefix = "| ", postfix = " |")
    }

    println(separator)
    println(formatRow(headers))
    println(separator)
    rows.forEach { println(formatRow(it)) }
    println(separator)
    println("Total de registos: ${rows.size}\n")
}

fun main() {
    val url = "jdbc:postgresql://localhost:5432/Sistema_Exames"
    val user = "postgres"
    val password = "isel"

    val queries = loadQueries("/queries.sql")

    try {
        DriverManager.getConnection(url, user, password).use { connection ->
            println("Ligacao a base de dados estabelecida com sucesso!")

            while (true) {
                println("====================================================")
                println("Selecione a operacao a executar:")
                queries.values.forEach { q ->
                    println("  [${q.key}] [SELECT] ${q.description}")
                }
                println("  [l] [INSERT] Atribuir vigilante a um local (VIGIA)")
                println("  [0] Sair")
                println("====================================================")
                print("Opcao: ")

                val input = readlnOrNull()?.trim()?.lowercase() ?: break
                if (input == "0" || input == "sair") {
                    println("A encerrar aplicacao...")
                    break
                }

                when {
                    input == "l" -> handleInsertVigia(connection)
                    queries.containsKey(input) -> {
                        try {
                            executeAndPrintTable(connection, queries.getValue(input))
                        } catch (e: Exception) {
                            println("\nErro ao executar a query '$input': ${e.message}\n")
                        }
                    }
                    else -> println("\nOpcao invalida '$input'. Tente novamente.\n")
                }
            }
        }
    } catch (e: Exception) {
        println("Erro de ligacao ao PostgreSQL: ${e.message}")
    }
}