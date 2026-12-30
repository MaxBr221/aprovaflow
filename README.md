# AprovaFlow

Plataforma de planejamento e acompanhamento de estudos para concursos públicos, centrada em **Editais**, **Ciclos de Estudos**, **Sessões de Estudo** e **Revisões Inteligentes**.

## Estrutura do Monorepo

```text
/
├── backend/              # API REST Spring Boot 3.5.7 (Java 21 LTS, Maven Wrapper, Flyway, PostgreSQL)
├── frontend/             # SPA/PWA React 19 + TypeScript (Vite 8, Tailwind CSS v4, shadcn/ui, Vitest)
├── extension/            # Extensão Chrome/Edge Manifest V3 (importador opcional Tec Concursos / Qconcursos)
├── docs/
│   ├── BACKLOG.md        # Backlog vivo do produto
│   └── adr/              # Registros de decisão arquitetural (ADRs)
├── GLOSSARY.md           # Vocabulário canônico do domínio (single-context)
└── .env.example          # Modelo de variáveis de ambiente do backend
```

## Pré-requisitos

- **Java 21 LTS** (`java -version` / `javac -version`)
- **Node.js 24+** e **npm 11+** (`node -v` / `npm -v`)
- **Docker Desktop** (usado para o PostgreSQL local dedicado e pelos testes de integração com Testcontainers)

> **Windows + Docker Engine 29+:** o `backend/pom.xml` já fixa `testcontainers.version=1.21.4` para compatibilidade com a API moderna do Docker Desktop.

## 1. Configurar variáveis de ambiente

Copie os modelos de ambiente (arquivos `.env` reais estão no `.gitignore` e nunca devem ser versionados):

### Windows (PowerShell)

```powershell
Copy-Item .env.example .env
Copy-Item frontend\.env.example frontend\.env
```

### Linux / macOS (Bash)

```bash
cp .env.example .env
cp frontend/.env.example frontend/.env
```

Ajuste no `.env` da raiz pelo menos:

```properties
SPRING_PROFILES_ACTIVE=dev
SERVER_PORT=8080
DB_URL=jdbc:postgresql://localhost:5436/aprovaflow
DB_USERNAME=aprovaflow
DB_PASSWORD=<defina-uma-senha-local>
```

E em `frontend/.env`:

```properties
VITE_API_BASE_URL=http://localhost:8080
```

> **Fail-closed:** o `backend/src/main/resources/application.yml` não possui senha nem URL de banco padrão. Se `DB_URL`, `DB_USERNAME` ou `DB_PASSWORD` estiverem ausentes, a aplicação recusa subir.

## 2. Subir o PostgreSQL local

Para manter o AprovaFlow isolado de outras instâncias PostgreSQL locais, usamos um container dedicado `postgres:16-alpine` na porta `5436`:

### PowerShell

```powershell
docker run -d `
  --name aprovaflow-postgres `
  --restart unless-stopped `
  -p 5436:5432 `
  -e POSTGRES_DB=aprovaflow `
  -e POSTGRES_USER=aprovaflow `
  -e POSTGRES_PASSWORD=<mesma-senha-do-.env> `
  -v aprovaflow-postgres-data:/var/lib/postgresql/data `
  --health-cmd="pg_isready -U aprovaflow -d aprovaflow" `
  --health-interval=5s `
  --health-timeout=5s `
  --health-retries=5 `
  postgres:16-alpine
```

### Bash

```bash
docker run -d \
  --name aprovaflow-postgres \
  --restart unless-stopped \
  -p 5436:5432 \
  -e POSTGRES_DB=aprovaflow \
  -e POSTGRES_USER=aprovaflow \
  -e POSTGRES_PASSWORD=<mesma-senha-do-.env> \
  -v aprovaflow-postgres-data:/var/lib/postgresql/data \
  --health-cmd="pg_isready -U aprovaflow -d aprovaflow" \
  --health-interval=5s \
  --health-timeout=5s \
  --health-retries=5 \
  postgres:16-alpine
```

Se o container já existir e estiver parado:

```bash
docker start aprovaflow-postgres
```

Consulte também a seção **5. Execução Fullstack com Docker Compose** abaixo para subir PostgreSQL, backend e frontend juntos via `docker-compose.yml`.

## 3. Executar o Backend (execução híbrida)

Na pasta `backend/`:

### Windows (PowerShell)

```powershell
cd backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

### Linux / macOS (Bash)

```bash
cd backend
./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Ao subir:
- O `.env` da raiz é lido automaticamente via `spring.config.import` (desativável em CI/testes pela variável `APROVAFLOW_DOTENV_IMPORT`).
- O Flyway valida e aplica automaticamente as migrations em `backend/src/main/resources/db/migration/` (iniciando em `V1__init.sql` com `pgcrypto`).
- Conexões JDBC e Hibernate operam padronizados em **UTC** (`SET TIME ZONE 'UTC'` e `hibernate.jdbc.time_zone: UTC`).
- No perfil `dev`, OpenAPI/Swagger ficam habilitados por padrão (`${OPENAPI_ENABLED:true}`).

## 4. Executar o Frontend

Em outro terminal, na pasta `frontend/`:

```bash
cd frontend
npm ci
npm run dev
```

*(Use `npm install` apenas se estiver adicionando ou atualizando dependências.)*

## 5. Execução Fullstack com Docker Compose (`INF-11`)

Com o arquivo `.env` configurado na raiz (`DB_PASSWORD` e `JWT_SECRET` com pelo menos 32 bytes são obrigatórios; o `docker-compose.yml` é *fail-closed* caso faltem), você pode construir e subir `postgres:16-alpine`, `backend` (Spring Boot) e `frontend` (Nginx unprivileged com fallback SPA) em um único comando:

```bash
docker compose up -d --build
```

- **Frontend (Nginx + PWA):** http://localhost:5173 (ajustável via `FRONTEND_PORT`)
- **Backend API / Health:** http://localhost:8080/actuator/health (ajustável via `SERVER_PORT`)
- **PostgreSQL do Compose:** porta `5437` no host por padrão (ajustável via `POSTGRES_PORT`) para não colidir com o container híbrido `aprovaflow-postgres` na porta `5436`.

Para encerrar os containers do Compose:

```bash
docker compose down
```

## URLs Locais

| Serviço | URL | Observação |
| --- | --- | --- |
| Frontend (Vite) | http://localhost:5173 | Interface React + PWA |
| Health check (Backend) | http://localhost:8080/actuator/health | Público (`{"status":"UP"}`) |
| Swagger UI (`dev`) | http://localhost:8080/swagger-ui/index.html | Habilitado apenas no perfil `dev` ou com `OPENAPI_ENABLED=true` |
| OpenAPI JSON (`dev`) | http://localhost:8080/v3/api-docs | Contém o esquema `bearerAuth` (HTTP Bearer JWT) |

## Testes e Validação

### Backend (`backend/`)

Os testes usam tags JUnit 5 para separar execução rápida (`@Tag("unit")`, sem Docker) e testes de integração (`@Tag("integration")`, com Testcontainers `postgres:16-alpine`).

```powershell
# PowerShell — suíte completa
cd backend
.\mvnw.cmd -B test

# Apenas unitários/slice (sem Docker)
.\mvnw.cmd -B test -Punit

# Apenas integração (requer Docker Desktop)
.\mvnw.cmd -B test -Pintegration
```

```bash
# Bash — suíte completa
cd backend
./mvnw -B test

# Apenas unitários/slice (sem Docker)
./mvnw -B test -Punit

# Apenas integração (requer Docker Desktop)
./mvnw -B test -Pintegration
```

### Frontend (`frontend/`)

```bash
cd frontend
npm run typecheck
npm test
npm run build
```

O build gera `dist/` com os artefatos de PWA (`manifest.webmanifest`, `registerSW.js`, `sw.js` e `workbox-*.js`).

### Extensão de Navegador (`extension/` — Chrome / Edge MV3)

```bash
cd extension
npm ci
npm test
npm run build
```

Para testar no navegador (Chrome ou Edge):

1. Acesse `chrome://extensions` (ou `edge://extensions`) e ative o **Modo do desenvolvedor**.
2. Clique em **Carregar sem compactação** e selecione a pasta `extension/dist/`.
3. Em uma sessão/caderno do **Tec Concursos** ou **Qconcursos**, clique no ícone da extensão para ler ou ajustar o placar e enviar diretamente para `/foco`.

## Troubleshooting

- **`'url' must start with "jdbc"` ao subir o backend:** verifique se `.env` existe na raiz com `DB_URL`, `DB_USERNAME` e `DB_PASSWORD` preenchidos (o `application.yml` é *fail-closed*).
- **Erro de porta `5436` já em uso:** confira `docker ps` ou altere a porta mapeada no `docker run` e em `DB_URL` no `.env`.
- **Swagger retorna `401` / `403` / `404`:** fora do perfil `dev` (ou quando `OPENAPI_ENABLED=false`), as rotas `/v3/api-docs/**` e `/swagger-ui*` ficam desabilitadas e bloqueadas por segurança. Inicie com o perfil `dev` (`-Dspring-boot.run.profiles=dev`).
- **`Could not find a valid Docker environment` nos testes Maven:** confirme que o Docker Desktop está ativo antes de rodar `mvnw test`.
- **Erro `VITE_API_BASE_URL` no frontend:** a URL deve usar `http://` ou `https://` válido, sem credenciais embutidas, query string ou fragmento.

## Documentação Relacionada

- [docs/BACKLOG.md](docs/BACKLOG.md) — backlog completo e status de cada item
- [GLOSSARY.md](GLOSSARY.md) — linguagem ubíqua do domínio
- [docs/adr/0001-monorepo-structure.md](docs/adr/0001-monorepo-structure.md) — decisão de estrutura em monorepo
- [docs/adr/0003-extensao-navegador-ponte-foco.md](docs/adr/0003-extensao-navegador-ponte-foco.md) — integração da extensão via ponte `/foco`
