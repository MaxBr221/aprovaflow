package com.aprovaflow.plan;

import java.util.List;
import java.util.Map;

public final class StudyPlanTemplateCatalog {

    public record SubjectSeed(String name, String colorHex, int weight, List<String> topics) {}

    public record TemplateDefinition(
            String planName,
            String planDescription,
            List<SubjectSeed> subjects) {}

    private static final Map<StudyPlanTemplateType, TemplateDefinition> CATALOG = Map.ofEntries(
            Map.entry(
                    StudyPlanTemplateType.POLICIAL,
                    new TemplateDefinition(
                    "Carreira Policial — Base Nacional",
                    "Ciclo base para PF, PRF e Polícias Civis com disciplinas nucleares e pesos balanceados.",
                    List.of(
                            new SubjectSeed(
                                    "Língua Portuguesa",
                                    "#2563EB",
                                    3,
                                    List.of(
                                            "Compreensão e Interpretação de Textos",
                                            "Morfologia e Emprego das Classes de Palavras",
                                            "Sintaxe, Concordância e Regência",
                                            "Pontuação, Crase e Reescrita de Frases")),
                            new SubjectSeed(
                                    "Direito Constitucional",
                                    "#7C3AED",
                                    3,
                                    List.of(
                                            "Direitos e Garantias Fundamentais (Art. 5º ao 17)",
                                            "Organização do Estado e Administração Pública",
                                            "Defesa do Estado e Segurança Pública (Art. 144)",
                                            "Poder Judiciário e Funções Essenciais à Justiça")),
                            new SubjectSeed(
                                    "Direito Administrativo",
                                    "#0EA5E9",
                                    2,
                                    List.of(
                                            "Regime Jurídico-Administrativo e Poderes",
                                            "Atos Administrativos",
                                            "Agentes Públicos e Improbidade Administrativa",
                                            "Controle e Responsabilidade Civil do Estado")),
                            new SubjectSeed(
                                    "Direito Penal",
                                    "#DC2626",
                                    3,
                                    List.of(
                                            "Aplicação da Lei Penal e Teoria do Crime",
                                            "Excludentes de Ilicitude e Culpabilidade",
                                            "Crimes contra a Pessoa e contra o Patrimônio",
                                            "Crimes contra a Administração Pública")),
                            new SubjectSeed(
                                    "Direito Processual Penal",
                                    "#EA580C",
                                    3,
                                    List.of(
                                            "Inquérito Policial",
                                            "Ação Penal",
                                            "Prisão em Flagrante, Preventiva e Temporária",
                                            "Provas e Cadeia de Custódia")),
                            new SubjectSeed(
                                    "Informática e Raciocínio Lógico",
                                    "#10B981",
                                    2,
                                    List.of(
                                            "Proposições, Conectivos e Tabela-Verdade",
                                            "Redes de Computadores e Segurança da Informação",
                                            "Sistemas Operacionais, Navegadores e Nuvem",
                                            "Noções de Banco de Dados e Análise de Dados"))))),
            Map.entry(
                    StudyPlanTemplateType.TRIBUNAIS,
                    new TemplateDefinition(
                    "Tribunais — Técnico e Analista",
                    "Ciclo inicial para TRFs, TRTs, TREs e TJs com foco em base jurídica e língua portuguesa.",
                    List.of(
                            new SubjectSeed(
                                    "Língua Portuguesa",
                                    "#2563EB",
                                    3,
                                    List.of(
                                            "Compreensão e Tipologia Textual",
                                            "Morfologia e Semântica",
                                            "Sintaxe, Concordância e Regência",
                                            "Redação Oficial, Crase e Pontuação")),
                            new SubjectSeed(
                                    "Direito Constitucional",
                                    "#7C3AED",
                                    3,
                                    List.of(
                                            "Princípios Fundamentais e Direitos Individuais",
                                            "Organização Político-Administrativa",
                                            "Poder Judiciário e CNJ (Art. 92 ao 126)",
                                            "Funções Essenciais à Justiça")),
                            new SubjectSeed(
                                    "Direito Administrativo",
                                    "#0EA5E9",
                                    3,
                                    List.of(
                                            "Organização Administrativa e Poderes",
                                            "Atos Administrativos e Processo Administrativo",
                                            "Licitações e Contratos (Lei 14.133/2021)",
                                            "Agentes Públicos e Estatuto dos Servidores")),
                            new SubjectSeed(
                                    "Direito Processual Civil",
                                    "#0D9488",
                                    2,
                                    List.of(
                                            "Normas Fundamentais, Jurisdição e Competência",
                                            "Sujeitos do Processo e Atos Processuais",
                                            "Tutela Provisória e Procedimento Comum",
                                            "Recursos nos Tribunais")),
                            new SubjectSeed(
                                    "Direito Processual Penal",
                                    "#EA580C",
                                    2,
                                    List.of(
                                            "Inquérito Policial e Ação Penal",
                                            "Competência, Citações e Intimações",
                                            "Prisões, Medidas Cautelares e Recursos")),
                            new SubjectSeed(
                                    "Raciocínio Lógico e Ética no Serviço Público",
                                    "#F59E0B",
                                    1,
                                    List.of(
                                            "Lógica Proposicional e Argumentação",
                                            "Ética e Conduta no Serviço Público",
                                            "Acessibilidade e Sustentabilidade no Judiciário"))))),
            Map.entry(
                    StudyPlanTemplateType.ADMINISTRATIVO,
                    new TemplateDefinition(
                    "Carreiras Administrativas — Base Geral",
                    "Ciclo inicial para autarquias, ministérios, prefeituras e cargos administrativos.",
                    List.of(
                            new SubjectSeed(
                                    "Língua Portuguesa",
                                    "#2563EB",
                                    3,
                                    List.of(
                                            "Interpretação de Textos e Coesão",
                                            "Classes de Palavras e Flexão",
                                            "Concordância, Regência e Crase",
                                            "Correspondência e Redação Oficial")),
                            new SubjectSeed(
                                    "Direito Constitucional",
                                    "#7C3AED",
                                    2,
                                    List.of(
                                            "Direitos e Deveres Individuais e Coletivos",
                                            "Administração Pública Constitucional (Art. 37 ao 41)",
                                            "Organização dos Poderes")),
                            new SubjectSeed(
                                    "Direito Administrativo",
                                    "#0EA5E9",
                                    3,
                                    List.of(
                                            "Princípios, Organização e Poderes Administrativos",
                                            "Atos Administrativos",
                                            "Licitações e Contratos (Lei 14.133/2021)",
                                            "Agentes Públicos e Processo Administrativo")),
                            new SubjectSeed(
                                    "Administração Geral e Pública",
                                    "#10B981",
                                    3,
                                    List.of(
                                            "Planejamento, Organização, Direção e Controle",
                                            "Gestão de Pessoas, Liderança e Motivação",
                                            "Gestão por Processos e Qualidade no Setor Público",
                                            "Orçamento Público: PPA, LDO e LOA")),
                            new SubjectSeed(
                                    "Informática e Raciocínio Lógico",
                                    "#6366F1",
                                    2,
                                    List.of(
                                            "Planilhas, Editores de Texto e Colaboração",
                                            "Segurança da Informação e Navegadores",
                                            "Lógica Proposicional, Porcentagem e Proporção")),
                            new SubjectSeed(
                                    "Ética e Atendimento ao Cidadão",
                                    "#F59E0B",
                                    1,
                                    List.of(
                                            "Ética no Serviço Público e Lei de Acesso à Informação",
                                            "Qualidade no Atendimento ao Público",
                                            "Noções de Arquivologia e Gestão Documental"))))),
            Map.entry(
                    StudyPlanTemplateType.INSS,
                    new TemplateDefinition(
                            "INSS — Técnico do Seguro Social",
                            "Ciclo focado em Seguridade Social, benefícios previdenciários e matérias básicas.",
                            List.of(
                                    new SubjectSeed(
                                            "Direito Previdenciário",
                                            "#2563EB",
                                            3,
                                            List.of(
                                                    "Seguridade Social: Princípios e Financiamento",
                                                    "Segurados, Dependentes e Filiação (RGPS)",
                                                    "Benefícios Previdenciários: Aposentadorias e Pensões",
                                                    "Auxílios, BPC/LOAS e Decadência/Prescrição")),
                                    new SubjectSeed(
                                            "Língua Portuguesa",
                                            "#0EA5E9",
                                            3,
                                            List.of(
                                                    "Compreensão e Interpretação de Textos",
                                                    "Morfologia, Verbos e Pronomes",
                                                    "Sintaxe, Concordância e Crase")),
                                    new SubjectSeed(
                                            "Direito Constitucional",
                                            "#7C3AED",
                                            2,
                                            List.of(
                                                    "Direitos e Garantias Fundamentais",
                                                    "Ordem Social e Seguridade na Constituição",
                                                    "Administração Pública Constitucional")),
                                    new SubjectSeed(
                                            "Direito Administrativo",
                                            "#0D9488",
                                            2,
                                            List.of(
                                                    "Atos Administrativos e Poderes",
                                                    "Agentes Públicos e Lei 8.112/1990",
                                                    "Responsabilidade Civil e Controle")),
                                    new SubjectSeed(
                                            "Raciocínio Lógico e Informática",
                                            "#10B981",
                                            2,
                                            List.of(
                                                    "Proposições Lógicas e Conjuntos",
                                                    "Porcentagem e Regra de Três",
                                                    "Redes, Nuvem e Segurança da Informação")),
                                    new SubjectSeed(
                                            "Ética no Serviço Público",
                                            "#F59E0B",
                                            1,
                                            List.of(
                                                    "Decreto 1.171/1994 — Código de Ética",
                                                    "Decreto 6.029/2007 — Sistema de Gestão da Ética"))))),
            Map.entry(
                    StudyPlanTemplateType.BANCOS,
                    new TemplateDefinition(
                            "Carreiras Bancárias — BB e Caixa",
                            "Ciclo direcionado para Escriturário e Técnico Bancário com vendas e conhecimentos financeiros.",
                            List.of(
                                    new SubjectSeed(
                                            "Conhecimentos Bancários",
                                            "#2563EB",
                                            3,
                                            List.of(
                                                    "Sistema Financeiro Nacional: CMN, Bacen e CVM",
                                                    "Mercado Monetário, Bancário e de Capitais",
                                                    "Produtos Bancários, Garantias e Pix/Open Finance",
                                                    "Prevenção à Lavagem de Dinheiro e Compliance")),
                                    new SubjectSeed(
                                            "Vendas e Negociação",
                                            "#EA580C",
                                            3,
                                            List.of(
                                                    "Estratégia Empresarial e Segmentação de Mercado",
                                                    "Técnicas de Vendas, Abordagem e Pós-venda",
                                                    "Atendimento ao Público e Código de Defesa do Consumidor")),
                                    new SubjectSeed(
                                            "Matemática Financeira",
                                            "#10B981",
                                            3,
                                            List.of(
                                                    "Juros Simples e Compostos",
                                                    "Taxas Equivalentes, Nominais e Efetivas",
                                                    "Sistemas de Amortização (SAC e Price)")),
                                    new SubjectSeed(
                                            "Língua Portuguesa",
                                            "#7C3AED",
                                            2,
                                            List.of(
                                                    "Interpretação de Textos e Argumentação",
                                                    "Sintaxe, Regência e Crase",
                                                    "Coesão, Coerência e Redação")),
                                    new SubjectSeed(
                                            "Informática e Atualidades Financeiras",
                                            "#0EA5E9",
                                            2,
                                            List.of(
                                                    "Segurança da Informação, Phishing e Certificados",
                                                    "Sistemas Operacionais, Office e Banco de Dados",
                                                    "Fintechs, Criptoativos e Sustentabilidade Bancária"))))),
            Map.entry(
                    StudyPlanTemplateType.FISCAL,
                    new TemplateDefinition(
                            "Carreiras Fiscais — Auditor e Analista",
                            "Base estratégica para Receita Federal e SEFAZs estaduais com núcleo tributário e contábil.",
                            List.of(
                                    new SubjectSeed(
                                            "Direito Tributário",
                                            "#2563EB",
                                            3,
                                            List.of(
                                                    "Sistema Tributário Nacional e Competência",
                                                    "Limitações ao Poder de Tributar e Imunidades",
                                                    "Obrigação, Crédito Tributário e Lançamento",
                                                    "Impostos em Espécie e Reforma Tributária")),
                                    new SubjectSeed(
                                            "Contabilidade Geral",
                                            "#10B981",
                                            3,
                                            List.of(
                                                    "Patrimônio, Contas e Método das Partidas Dobradas",
                                                    "Balanço Patrimonial e DRE (CPCs)",
                                                    "Operações com Mercadorias, Estoques e Depreciação",
                                                    "DFC, DVA e Análise de Balanços")),
                                    new SubjectSeed(
                                            "Auditoria Fiscal",
                                            "#EA580C",
                                            2,
                                            List.of(
                                                    "Normas Brasileiras de Auditoria e Risco",
                                                    "Evidências, Amostragem e Papéis de Trabalho",
                                                    "Relatórios do Auditor e Controles Internos")),
                                    new SubjectSeed(
                                            "Direito Constitucional e Administrativo",
                                            "#7C3AED",
                                            2,
                                            List.of(
                                                    "Direitos Fundamentais e Organização do Estado",
                                                    "Atos, Poderes e Processo Administrativo",
                                                    "Licitações e Contratos (Lei 14.133/2021)")),
                                    new SubjectSeed(
                                            "Língua Portuguesa",
                                            "#0EA5E9",
                                            2,
                                            List.of(
                                                    "Interpretação Avançada de Textos",
                                                    "Sintaxe Complexa e Reescrita",
                                                    "Semântica, Pontuação e Crase")),
                                    new SubjectSeed(
                                            "Estatística e Matemática Financeira",
                                            "#F59E0B",
                                            2,
                                            List.of(
                                                    "Probabilidade, Variáveis e Distribuições",
                                                    "Inferência Estatística e Regressão",
                                                    "Juros Compostos, Desconto e Fluxo de Caixa"))))),
            Map.entry(
                    StudyPlanTemplateType.OAB,
                    new TemplateDefinition(
                            "Exame de Ordem — OAB 1ª Fase",
                            "Ciclo equilibrado pelas disciplinas de maior peso na prova objetiva da FGV.",
                            List.of(
                                    new SubjectSeed(
                                            "Ética Profissional e Estatuto da OAB",
                                            "#DC2626",
                                            3,
                                            List.of(
                                                    "Direitos e Prerrogativas dos Advogados",
                                                    "Inscrição, Incompatibilidades e Impedimentos",
                                                    "Honorários, Sociedades e Infrações Disciplinares")),
                                    new SubjectSeed(
                                            "Direito Constitucional",
                                            "#7C3AED",
                                            3,
                                            List.of(
                                                    "Controle de Constitucionalidade (ADI, ADC, ADPF)",
                                                    "Direitos Fundamentais e Remédios Constitucionais",
                                                    "Organização dos Poderes e Processo Legislativo")),
                                    new SubjectSeed(
                                            "Direito Civil e Processo Civil",
                                            "#2563EB",
                                            3,
                                            List.of(
                                                    "Parte Geral, Negócio Jurídico e Prescrição",
                                                    "Obrigações, Contratos e Responsabilidade Civil",
                                                    "Procedimento Comum, Tutelas e Recursos no CPC")),
                                    new SubjectSeed(
                                            "Direito Penal e Processo Penal",
                                            "#EA580C",
                                            2,
                                            List.of(
                                                    "Teoria do Crime, Penas e Prescrição Penal",
                                                    "Inquérito, Ação Penal e Provas",
                                                    "Prisões, Audiência de Custódia e Recursos")),
                                    new SubjectSeed(
                                            "Direito do Trabalho e Processo do Trabalho",
                                            "#10B981",
                                            2,
                                            List.of(
                                                    "Relação de Emprego, Jornada e Férias",
                                                    "Rescisão Contratual e Estabilidades",
                                                    "Reclamação Trabalhista, Audiência e Recursos")),
                                    new SubjectSeed(
                                            "Direito Administrativo e Tributário",
                                            "#0EA5E9",
                                            2,
                                            List.of(
                                                    "Atos, Intervenção na Propriedade e Improbidade",
                                                    "Princípios Tributários e Espécies de Tributos",
                                                    "Crédito Tributário, Prescrição e Decadência"))))),
            Map.entry(
                    StudyPlanTemplateType.ENEM,
                    new TemplateDefinition(
                            "ENEM — Preparação Completa",
                            "Ciclo pelas 4 áreas do conhecimento e redação dissertativo-argumentativa.",
                            List.of(
                                    new SubjectSeed(
                                            "Matemática e suas Tecnologias",
                                            "#2563EB",
                                            3,
                                            List.of(
                                                    "Razão, Proporção, Porcentagem e Regra de Três",
                                                    "Funções Afim, Quadrática e Exponencial",
                                                    "Geometria Plana e Espacial",
                                                    "Estatística Básica, Análise Combinatória e Probabilidade")),
                                    new SubjectSeed(
                                            "Linguagens, Códigos e Redação",
                                            "#7C3AED",
                                            3,
                                            List.of(
                                                    "Competências da Redação Nota 1000 e Repertório",
                                                    "Interpretação de Textos e Gêneros Textuais",
                                                    "Funções da Linguagem e Figuras de Estilo",
                                                    "Escolas Literárias e Variação Linguística")),
                                    new SubjectSeed(
                                            "Física e Química (Natureza)",
                                            "#0EA5E9",
                                            2,
                                            List.of(
                                                    "Cinemática, Leis de Newton e Energia",
                                                    "Ondulatória, Termodinâmica e Eletrodinâmica",
                                                    "Estequiometria, Termoquímica e Soluções",
                                                    "Química Orgânica e Eletroquímica")),
                                    new SubjectSeed(
                                            "Biologia (Natureza)",
                                            "#10B981",
                                            2,
                                            List.of(
                                                    "Citologia, Metabolismo e Divisão Celular",
                                                    "Genética Mendeliana e Biotecnologia",
                                                    "Ecologia, Ciclos Biogeoquímicos e Impactos Ambientais")),
                                    new SubjectSeed(
                                            "História e Geografia (Humanas)",
                                            "#EA580C",
                                            2,
                                            List.of(
                                                    "Brasil Colônia, Império e República",
                                                    "Idade Contemporânea, Guerras e Globalização",
                                                    "Geografia Física, Clima e Geopolítica Atual")),
                                    new SubjectSeed(
                                            "Filosofia e Sociologia",
                                            "#F59E0B",
                                            1,
                                            List.of(
                                                    "Filosofia Antiga, Moderna e Teoria do Conhecimento",
                                                    "Ética, Política e Cidadania",
                                                    "Cultura, Trabalho e Movimentos Sociais"))))));

    private StudyPlanTemplateCatalog() {}

    public static TemplateDefinition definitionFor(StudyPlanTemplateType type) {
        return CATALOG.get(type);
    }
}
