---
status: accepted
---

# Isolamento absoluto por Estudante e política 404 anti-enumeração

Todo dado de negócio do AprovaFlow (**Edital**, **Matéria**, **Tópico**, **Sessão de Estudo** e **Revisão Inteligente**) pertence a exatamente um **Estudante**. Decidimos extrair a identidade do **Estudante** exclusivamente da claim `sub` do Bearer JWT validado via `@CurrentUserId UUID userId` e filtrar todas as leituras e mutações por `(resourceId, userId)`, retornando `404 Not Found` (e nunca `403 Forbidden`) quando o recurso pertencer a outro **Estudante**.

## Consequences

- Nenhum endpoint autenticado aceita `userId` vindo de query string, cabeçalho HTTP ou corpo JSON como fonte de identidade.
- Consultas de repositórios devem sempre combinar o identificador do recurso com o `userId` autenticado (ex.: `findByIdAndUserId`), ou validar propriedade via `UserOwnedResources`.
- Tentativas de leitura, atualização ou exclusão de recursos de outro **Estudante** produzem exatamente o mesmo `ProblemDetail` `404` de um identificador inexistente, impedindo enumeração cruzada entre contas.
