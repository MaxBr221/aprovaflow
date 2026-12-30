---
status: accepted
---

# Integração da extensão de navegador via ponte segura com `/foco`

Decidimos que a extensão Chrome/Edge Manifest V3 (`extension/`) envia o placar lido (questões resolvidas, acertos, duração opcional e URL do caderno) diretamente para a tela `/foco` do aplicativo web via parâmetros de rota e `window.postMessage` restrito à origem do AprovaFlow, em vez de armazenar JWT de sessão na extensão ou abrir endpoints/CORS específicos para `chrome-extension://`.

## Considered Options

- **Chamada direta da extensão à API REST do backend**, exigindo autenticação separada dentro da extensão, armazenamento de credenciais/JWT no `chrome.storage` e liberação de origens de extensão no CORS.
- **Ponte via rota autenticada `/foco` do frontend**, reutilizando a sessão web já autenticada pelo **Estudante** e permitindo revisão do placar junto ao cronômetro antes de gravar a **Sessão de Estudo**.

## Consequences

- Zero segredos ou tokens JWT persistidos fora da origem do app web e nenhuma alteração necessária em `SecurityConfig` ou `CorsProperties` do backend.
- Quando já existe uma aba do `/foco` aberta (por exemplo, com o cronômetro ativo), a ponte envia o placar via `window.postMessage` na origem da aba sem recarregá-la nem perder o tempo contado.
- Mudanças futuras no protocolo de importação ficam encapsuladas entre `extension/src/bridge.ts` e `frontend/src/study/scoreboardImport.ts`.
