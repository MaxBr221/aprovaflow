# AprovaFlow

Plataforma de planejamento e acompanhamento de estudos para concursos públicos, centrada em **Editais**, **Ciclos de Estudos**, **Sessões de Estudo** e **Revisões Inteligentes**.

## Language

**Estudante**:
Pessoa autenticada na plataforma que mantém seus próprios **Editais**, registra **Sessões de Estudo** e acompanha suas **Revisões Inteligentes**.
_Avoid_: Aluno, cliente, conta

**Edital**:
Estrutura de preparação de um **Estudante** para um concurso ou área específica, composta por **Matérias** e seus **Tópicos**.
_Avoid_: Curso, trilha, projeto

**Matéria**:
Disciplina pertencente a um **Edital**, identificada por cor, peso relativo e posição no **Ciclo de Estudos**.
_Avoid_: Disciplina avulsa, módulo, categoria

**Tópico**:
Unidade de conteúdo estudável dentro de uma **Matéria**, podendo ser marcada como concluída e vinculada a um caderno externo de questões.
_Avoid_: Assunto solto, capítulo, aula

**Ciclo de Estudos**:
Sequência ordenada das **Matérias** de um **Edital** que guia o próximo **Tópico** a ser estudado pelo **Estudante**.
_Avoid_: Cronograma fixo, grade horária

**Sessão de Estudo**:
Registro de um período efetivamente estudado por um **Estudante** em um **Tópico**, contendo tipo de estudo, duração líquida e desempenho opcional em questões.
_Avoid_: Bloco, tarefa, timer

**Revisão Inteligente**:
Agendamento adaptativo da próxima revisão de um **Tópico**, calculado deterministicamente a partir da taxa de acerto nas **Sessões de Estudo** e classificado em estado crítico, atenção ou dominado.
_Avoid_: Lembrete manual, revisão aleatória

**Ofensiva**:
Contagem de dias consecutivos em que o **Estudante** registrou ao menos uma **Sessão de Estudo**.
_Avoid_: Combo, pontuação

**Simulado**:
Avaliação completa realizada por um **Estudante** e vinculada a um **Edital**, com data de aplicação, critério de pontuação e contagem de acertos, erros e em branco para apuração determinística de nota bruta e líquida.
_Avoid_: Prova avulsa, miniteste, bateria de questões

**Flashcard (Caderno de Erros)**:
Ficha de memorização ativa vinculada a um **Tópico** do **Estudante**, nos formatos Pergunta/Resposta (`BASIC`) ou Lacuna (`CLOZE`, exclusivo Pro), com ações simples **`Errei`** (rever no treino) e **`Acertei`** (concluir e sair da fila).
_Avoid_: Anotação solta, baralho avulso sem tópico

### Dias de Folga da Ofensiva (`restWeekdays`)

Até 2 dias fixos da semana (quantidade `0`, `1` ou `2` configurada em etapas pelo estudante, livre nos planos Free e Pro) nos quais a ausência de sessões não quebra nem reinicia `currentStreakDays`; estudar normalmente nesses dias ainda incrementa a ofensiva.

_Avoid_: Mais de 2 folgas por semana ou pausa retroativa sem regra fixa

### Mini-Simulado Inédito com IA

Bateria curta (3 a 5 questões inéditas no estilo Cebraspe ou múltipla escolha) exclusiva do plano Pro, gerada sob demanda a partir das anotações pendentes do Caderno de Erros e tópicos frágeis, com gabarito comentado imediato e salvamento de erro em 1 clique.

_Avoid_: Banco estático de questões prontas sem relação com os erros do aluno

### Chamado de Suporte (`/ajuda`)

Solicitação estruturada de ajuda, relato de erro, dúvida de assinatura ou sugestão enviada por um **Estudante** autenticado ou visitante pré-cadastro, persistida em banco (`support_tickets`) com notificação opcional por e-mail (`Reply-To` para retorno direto) e resposta oficial da equipe registrada pelo **Painel Admin** (`/admin`).

_Avoid_: Mensagem perdida sem registro quando SMTP estiver desativado

### Painel Admin (`/admin`) e Pro de Cortesia

Área administrativa restrita aos e-mails listados em `ADMIN_EMAILS` (fail-closed quando vazia) para acompanhar métricas do SaaS, responder **Chamados de Suporte** com disparo automático via SMTP/Brevo e conceder **Pro de Cortesia** temporário (`+7 dias`, `+30 dias`, com expiração automática via `effectivePlanType`) ou vitalício sem afetar assinaturas pagas ativas na Stripe.

_Avoid_: Conceder ou revogar cortesia sobrescrevendo assinante pago ativo na Stripe


