import { Link } from "react-router-dom";
import { PublicPageShell } from "@/components/layout/PublicPageShell";
import { BRAND_NAME, SUPPORT_CONTACT_EMAIL } from "@/lib/brand";

export function TermsOfUsePage() {
  return (
    <PublicPageShell>
      <article className="mx-auto max-w-3xl space-y-6">
        <header className="space-y-2 border-b border-border pb-4">
          <h1 className="text-3xl font-bold tracking-tight">Termos de Uso</h1>
          <p className="text-sm text-muted-foreground">
            Última atualização: janeiro de 2027 • {BRAND_NAME}
          </p>
        </header>

        <section className="space-y-2 text-sm leading-relaxed text-muted-foreground">
          <h2 className="text-lg font-semibold text-foreground">1. Objeto e finalidade educacional</h2>
          <p>
            O {BRAND_NAME} é uma plataforma web de organização de estudos para concursos públicos, oferecendo controle de ciclos de matérias, cronômetro de sessões, caderno de erros com flashcards, gráficos de desempenho e ferramentas opcionais de apoio baseadas em inteligência artificial. O uso da plataforma não garante aprovação em certames públicos nem cria vínculo com bancas examinadoras.
          </p>
        </section>

        <section className="space-y-2 text-sm leading-relaxed text-muted-foreground">
          <h2 className="text-lg font-semibold text-foreground">2. Cadastro e responsabilidade da conta</h2>
          <p>
            Você pode criar uma conta gratuitamente com e-mail e senha ou via autenticação Google. Você é responsável pela confidencialidade das suas credenciais e pela veracidade dos dados cadastrados. Contas utilizadas para automação abusiva, tentativas de fraude ou compartilhamento comercial indevido podem ser suspensas.
          </p>
        </section>

        <section className="space-y-2 text-sm leading-relaxed text-muted-foreground">
          <h2 className="text-lg font-semibold text-foreground">3. Planos Free, Pro e cancelamento</h2>
          <p>
            O plano Free permite utilizar os recursos essenciais com limites claros de editais, anotações e cotas mensais de IA. O plano Pro libera recursos ampliados mediante assinatura mensal ou anual processada pela Stripe. Você pode cancelar a renovação ou gerenciar seu método de pagamento a qualquer momento diretamente na tela Planos pelo Portal do Cliente Stripe, mantendo o acesso até o fim do período já pago.
          </p>
        </section>

        <section className="space-y-2 text-sm leading-relaxed text-muted-foreground">
          <h2 className="text-lg font-semibold text-foreground">4. Recursos com Inteligência Artificial</h2>
          <p>
            Os conteúdos gerados por IA (extrações de edital, checklists de revisão, flashcards a partir de prints e mini-simulados inéditos) servem apenas como material de apoio ao estudo. Sempre confira editais oficiais, legislação vigente e gabaritos publicados pelas respectivas bancas.
          </p>
        </section>

        <section className="space-y-2 text-sm leading-relaxed text-muted-foreground">
          <h2 className="text-lg font-semibold text-foreground">5. Privacidade e suporte</h2>
          <p>
            O tratamento dos seus dados segue nossa{" "}
            <Link to="/privacidade" className="font-medium text-primary underline underline-offset-4">
              Política de Privacidade
            </Link>
            . Em caso de dúvidas, utilize nossa{" "}
            <Link to="/ajuda" className="font-medium text-primary underline underline-offset-4">
              Central de Ajuda e Suporte
            </Link>{" "}
            ou escreva para{" "}
            <a href={`mailto:${SUPPORT_CONTACT_EMAIL}`} className="font-medium text-primary underline">
              {SUPPORT_CONTACT_EMAIL}
            </a>
            .
          </p>
        </section>
      </article>
    </PublicPageShell>
  );
}

export function PrivacyPolicyPage() {
  return (
    <PublicPageShell>
      <article className="mx-auto max-w-3xl space-y-6">
        <header className="space-y-2 border-b border-border pb-4">
          <h1 className="text-3xl font-bold tracking-tight">Política de Privacidade</h1>
          <p className="text-sm text-muted-foreground">
            Em conformidade com a Lei Geral de Proteção de Dados (LGPD — Lei nº 13.709/2018) • {BRAND_NAME}
          </p>
        </header>

        <section className="space-y-2 text-sm leading-relaxed text-muted-foreground">
          <h2 className="text-lg font-semibold text-foreground">1. Dados pessoais coletados</h2>
          <p>
            Coletamos apenas os dados necessários para operar sua rotina de estudos: nome, endereço de e-mail, identificador de login Google (quando escolhido), registros de editais, metas, sessões de estudo, revisões, flashcards, simulados e eventuais mensagens enviadas na página de Ajuda e Suporte.
          </p>
        </section>

        <section className="space-y-2 text-sm leading-relaxed text-muted-foreground">
          <h2 className="text-lg font-semibold text-foreground">2. Pagamentos, Google e Inteligência Artificial</h2>
          <ul className="list-disc space-y-1.5 pl-5">
            <li>
              <strong>Stripe:</strong> as assinaturas Pro são processadas exclusivamente pela Stripe. O {BRAND_NAME} não armazena números completos de cartão de crédito ou códigos de segurança.
            </li>
            <li>
              <strong>Google OAuth:</strong> utilizado opcionalmente para autenticação segura com seu e-mail verificado do Google.
            </li>
            <li>
              <strong>Google Gemini API:</strong> quando você aciona uma função de IA, apenas o texto, PDF ou imagem selecionado para aquela ação é enviado à API para gerar sua resposta.
            </li>
          </ul>
        </section>

        <section className="space-y-2 text-sm leading-relaxed text-muted-foreground">
          <h2 className="text-lg font-semibold text-foreground">3. Extensão para Google Chrome</h2>
          <p>
            A extensão oficial do {BRAND_NAME} para Chrome lê placares e questões apenas na aba ativa dos portais compatíveis quando você abre o popup e solicita a captura. A extensão armazena localmente no navegador (`chrome.storage.local`) apenas a URL do seu aplicativo {BRAND_NAME} configurada por você e nunca coleta ou comercializa histórico de navegação.
          </p>
        </section>

        <section className="space-y-2 text-sm leading-relaxed text-muted-foreground">
          <h2 className="text-lg font-semibold text-foreground">4. Seus direitos sob a LGPD</h2>
          <p>
            Você pode solicitar confirmação, correção, portabilidade ou exclusão definitiva da sua conta e registros a qualquer momento através da página{" "}
            <Link to="/ajuda" className="font-medium text-primary underline underline-offset-4">
              Ajuda e Suporte
            </Link>{" "}
            ou pelo e-mail{" "}
            <a href={`mailto:${SUPPORT_CONTACT_EMAIL}`} className="font-medium text-primary underline">
              {SUPPORT_CONTACT_EMAIL}
            </a>
            . Consulte também os{" "}
            <Link to="/termos" className="font-medium text-primary underline underline-offset-4">
              Termos de Uso
            </Link>
            .
          </p>
        </section>
      </article>
    </PublicPageShell>
  );
}
