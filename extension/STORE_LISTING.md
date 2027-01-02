# Guia de Publicação na Chrome Web Store — AprovaFlow

## 1. Como gerar o arquivo `.zip` de envio

```bash
cd extension
npm ci
npm run package
```

O comando gera `extension/dist-zip/aprovaflow-extension-v1.0.0.zip` pronto para upload no **Chrome Developer Dashboard**.

## 2. Propósito único (Single Purpose)

> Importar o placar de questões resolvidas (ou capturar enunciado/resposta de questões) do Tec Concursos e Qconcursos diretamente para o ciclo de estudos e flashcards do usuário no aplicativo web AprovaFlow.

## 3. Justificativa de permissões (copie no formulário da Chrome Web Store)

- **`activeTab`**: Ler os elementos da questão/placar apenas na aba ativa dos portais compatíveis quando o usuário clica no ícone da extensão.
- **`scripting`**: Injetar o coletor (`contentScript.js`) sob demanda ou entregar a mensagem `window.postMessage` na aba aberta do AprovaFlow sem exigir recarregamento durante uma sessão de estudo cronometrada.
- **`storage`**: Salvar localmente (`chrome.storage.local`) apenas a URL da instância do AprovaFlow configurada pelo usuário.
- **`tabs`**: Localizar se o usuário já possui uma aba aberta em `/foco` ou `/revisoes` do AprovaFlow para atualizar/focar sem perder o cronômetro em andamento, ou abrir a rota se ainda não estiver aberta.
- **`host_permissions` (`tecconcursos.com.br`, `qconcursos.com`, `*.onrender.com`, `localhost`)**: Suportar leitura do placar/questão nos portais de concurso e comunicação direta com o ambiente padrão do AprovaFlow.
- **`optional_host_permissions` (`https://*/*`)**: Solicitada apenas sob clique do usuário se ele informar um domínio próprio personalizado para sua conta do AprovaFlow.

## 4. Divulgação de privacidade

- **Coleta de dados do usuário**: Não vende nem transfere dados para terceiros ou anúncios. Os dados extraídos são enviados exclusivamente para a URL do AprovaFlow definida pelo próprio usuário.
- **Política de Privacidade**: Informar a URL pública `/privacidade` do seu domínio em produção.
