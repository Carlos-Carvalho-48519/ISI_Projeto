# Sistema de Apoio aos Exames Nacionais — Aplicação de gestão

## Configuração
A ligação à base de dados está definida no início de `fun main()` (Main.kt):

    val url = "jdbc:postgresql://localhost:5432/Sistema_Exames"
    val user = "postgres"
    val password = "isel"

Para correr com outra base de dados, alterar o URL, o utilizador e a password.

## Preparar a base de dados
1. Criar a base de dados `Sistema_Exames` no PostgreSQL.
2. Correr `script.sql` (criação das tabelas).
3. Correr `populate_adenda.sql` (dados da adenda).

## Utilização
- Opções a) a k): interrogações. Nas alíneas c), e), g), i) e k) é pedido o valor X.
  A disciplina tem de ser escrita com acentos (ex.: Português, Matemática).
- Opção l): associar um professor vigilante a um local de prova.
- Opção 0: sair.