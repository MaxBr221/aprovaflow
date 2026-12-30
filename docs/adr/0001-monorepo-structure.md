---
status: accepted
---

# Estrutura em monorepo single-context

Decidimos organizar o AprovaFlow em um único repositório contendo `backend/` (API Spring Boot), `frontend/` (aplicação React + TypeScript) e `docs/` (documentação e backlog), com `GLOSSARY.md` e `docs/adr/` na raiz em modelo single-context.

## Considered Options

- **Repositórios separados (polyrepo)** para backend e frontend, o que adicionaria atrito na sincronização de contratos REST, backlog e especificações durante o desenvolvimento do MVP.
- **Monorepo** (`backend/`, `frontend/`, `docs/`), mantendo um único histórico Git, documentação viva centralizada e entregas verticais por ticket.

## Consequences

- Facilita entregas full-stack coesas e revisões únicas por item do backlog.
- O `.gitignore` na raiz unifica regras para Java/Maven, Node/Vite, IDEs e arquivos de ambiente (`.env`), preservando `.env.example` versionados.
- `GLOSSARY.md` e `docs/adr/` permanecem únicos na raiz enquanto o domínio se mantiver coeso em um único contexto.
