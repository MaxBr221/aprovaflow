package com.aprovaflow.plan;

import java.util.List;
import java.util.Map;

public final class StudyPlanTemplateCatalog {

    public record SubjectSeed(String name, String colorHex, int weight, List<String> topics) {}

    public record TemplateDefinition(
            String planName,
            String planDescription,
            List<SubjectSeed> subjects) {}

    private static final Map<StudyPlanTemplateType, TemplateDefinition> CATALOG = Map.of(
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
                                            "Noções de Banco de Dados e Análise de Dados")))),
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
                                            "Acessibilidade e Sustentabilidade no Judiciário")))),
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
                                            "Noções de Arquivologia e Gestão Documental")))));

    private StudyPlanTemplateCatalog() {}

    public static TemplateDefinition definitionFor(StudyPlanTemplateType type) {
        return CATALOG.get(type);
    }
}
