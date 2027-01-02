# Guia Rápido de Deploy no Render (Blueprint)

Este repositório já inclui `render.yaml`, `backend/src/main/resources/application-prod.yml`, `backend/docker-entrypoint.sh` e `frontend/public/_redirects` configurados para publicar:

1. **`aprovaflow-db`**: PostgreSQL gerenciado.
2. **`aprovaflow-backend`**: Web Service Docker com Java 21 + perfil `prod`.
3. **`aprovaflow-frontend`**: Static Site gratuito (CDN + rewrite SPA `/* -> /index.html`).

## Passo a passo após subir o repositório no GitHub

1. No painel do Render, clique em **New -> Blueprint** e selecione este repositório (`render.yaml`).
2. Crie primeiro e aguarde os domínios gerados (ou configure seu domínio próprio, ex.: `https://aprovaflow.com.br` e `https://api.aprovaflow.com.br`).
3. Preencha as variáveis pendentes (`sync: false`):

### No serviço `aprovaflow-frontend`
- `VITE_API_BASE_URL`: URL `https://` do backend (sem barra no final), ex.: `https://api.aprovaflow.com.br`
- `VITE_GOOGLE_CLIENT_ID`: Client ID Web do Google Cloud Console (se usar login com Google)
- `VITE_SUPPORT_EMAIL`: seu e-mail público exibido em `/termos`, `/privacidade` e `/ajuda`

### No serviço `aprovaflow-backend`
- `CORS_ALLOWED_ORIGINS`: URL exata do frontend (ex.: `https://aprovaflow.com.br`)
- `APP_FRONTEND_URL`: mesma URL do frontend (`https://aprovaflow.com.br`)
- `GOOGLE_CLIENT_ID`: mesmo Client ID do Google Cloud Console
- `STRIPE_SECRET_KEY`: chave `sk_live_...` (ou `sk_test_...` em homologação)
- `STRIPE_WEBHOOK_SECRET`: segredo `whsec_...` do webhook apontando para `https://<seu-backend>/api/v1/billing/webhooks/stripe`
- `STRIPE_PRO_MONTHLY_PRICE_ID`: `price_...` do plano Pro Mensal (R$ 29,90/mês)
- `STRIPE_PRO_ANNUAL_PRICE_ID`: `price_...` do plano Pro Anual (R$ 214,80/ano)
- `STRIPE_CHECKOUT_SUCCESS_URL`: `https://<seu-frontend>/planos?checkout=success`
- `STRIPE_CHECKOUT_CANCEL_URL`: `https://<seu-frontend>/planos?checkout=cancel`
- `STRIPE_PORTAL_RETURN_URL`: `https://<seu-frontend>/planos`
- **E-mail e Suporte (`/ajuda`):** defina `MAIL_ENABLED=true`, `MAIL_FROM`, `SUPPORT_TO_EMAIL` (seu Gmail/e-mail que receberá as mensagens), `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` (ex.: Brevo ou Resend SMTP gratuito).
- **Painel Admin (`/admin`):** `ADMIN_EMAILS` define os e-mails autorizados (separados por vírgula) a acessar `/admin`, responder chamados por e-mail e conceder Pro de cortesia.
- **IA Gemini:** defina `AI_ENABLED=true` e `AI_API_KEY` com sua chave `AQ....` / Google AI Studio.

> **Importante no Portal da Stripe:** no Dashboard da Stripe em **Billing -> Customer portal**, ative e salve a configuração do Customer Portal antes de colocar no ar, para que o botão **"Gerenciar ou cancelar assinatura"** funcione no modo Live.
