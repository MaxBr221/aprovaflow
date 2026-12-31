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
