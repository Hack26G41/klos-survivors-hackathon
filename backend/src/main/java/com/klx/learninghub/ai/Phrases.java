package com.klx.learninghub.ai;

import java.util.HashMap;
import java.util.Map;

/** French and Portuguese wording keyed by the English sentence written at the call site (see {@link Msg#f}). PhrasesTest keeps it complete. */
final class Phrases {
    private Phrases() {}
    static final Map<String, String[]> P = new HashMap<>();
    private static void p(String en, String fr, String pt) { P.put(en, new String[]{fr, pt}); }

    static {
        p("see the list below", "voir la liste ci-dessous", "ver a lista abaixo");
        p("The certification expired and no renewal is validated.", "La certification a expiré et aucun renouvellement n'est validé.", "A certificação expirou e não há renovação validada.");
        p("The certification expires within {0} days.", "La certification expire dans moins de {0} jours.", "A certificação expira dentro de {0} dias.");
        p("Mandatory: the due date passed with no completion on record.", "Obligatoire : l'échéance est passée sans achèvement enregistré.", "Obrigatória: o prazo passou sem conclusão registada.");
        p("Mandatory: due soon and not completed.", "Obligatoire : échéance proche et non terminée.", "Obrigatória: prazo próximo e não concluída.");
        p("PIFOR rule {0}", "Règle PIFOR {0}", "Regra PIFOR {0}");
        p("Mandatory assignment", "Affectation obligatoire", "Atribuição obrigatória");
        p("Certification record {0}", "Certification {0}", "Certificação {0}");
        p("No completion record", "Aucun achèvement enregistré", "Sem registo de conclusão");
        p("The eligibility rules for this business unit are not resolved, so the status cannot be confirmed.", "Les règles d'éligibilité de cette unité ne sont pas résolues, le statut ne peut pas être confirmé.", "As regras de elegibilidade desta unidade não estão resolvidas, por isso o estado não pode ser confirmado.");
        p("Nothing is overdue or at risk: every obligation is completed or not yet due.", "Rien n'est en retard ni à risque : chaque obligation est terminée ou pas encore due.", "Nada está em atraso nem em risco: todas as obrigações estão concluídas ou ainda dentro do prazo.");
        p("{0} obligation(s) are behind this status, as of {1}. Each one shows its rule, due date and record.", "{0} obligation(s) expliquent ce statut, au {1}. Chacune montre sa règle, son échéance et sa preuve.", "{0} obrigação(ões) explicam este estado, em {1}. Cada uma mostra a regra, o prazo e o registo.");
        p("Why this status", "Pourquoi ce statut", "Porquê este estado");
        p("Rule", "Règle", "Regra");
        p("Required by", "Exigée par", "Exigida por");
        p("Record", "Preuve", "Registo");
        p("Approve or reject {0} request(s)", "Approuver ou refuser {0} demande(s)", "Aprovar ou rejeitar {0} pedido(s)");
        // ---- status words and joiners
        p("compliant", "conforme", "conforme"); p("at risk", "à risque", "em risco"); p("non-compliant", "non conforme", "não conforme"); p("unresolved", "non déterminé", "por determinar");
        p("not applicable", "non applicable", "não aplicável"); p("not completed", "non terminé", "não concluído"); p("not started", "non commencé", "não iniciado"); p("in progress", "en cours", "em curso");
        p("pending", "en attente", "pendente"); p("approved", "approuvé", "aprovado"); p("rejected", "refusé", "rejeitado"); p("withdrawn", "annulé", "cancelado");
        p("unknown", "inconnu", "desconhecido"); p("none", "aucun", "nenhum"); p("and", "et", "e"); p("Free", "Gratuit", "Gratuito"); p("free", "gratuit", "gratuito");
        p("mandatory", "obligatoire", "obrigatória"); p("recommended", "recommandée", "recomendada");
        p("No budget", "Aucun budget", "Sem orçamento"); p("Available", "Disponible", "Disponível"); p("Has deadlines", "A des échéances", "Tem prazos");
        p("and {0} more", "et {0} de plus", "e mais {0}"); p("and {0} more overdue groups", "et {0} autres groupes en retard", "e mais {0} grupos em atraso");
        // ---- employee
        p("Your overall status is {0}: {1} obligations.", "Votre statut global est {0} : {1} obligations.", "O seu estado global é {0}: {1} obrigações.");
        p("You have no upcoming dated deadline.", "Vous n'avez aucune échéance datée à venir.", "Não tem nenhum prazo datado futuro.");
        p("Your next deadline is “{0}” on {1}.", "Votre prochaine échéance est « {0} », le {1}.", "O seu próximo prazo é «{0}», em {1}.");
        p("You have {0} open recommendation(s).", "Vous avez {0} recommandation(s) ouverte(s).", "Tem {0} recomendação(ões) em aberto.");
        p("Your official compliance status is {0}.", "Votre statut officiel de conformité est {0}.", "O seu estado oficial de conformidade é {0}.");
        p("Your official compliance status is {0}. Obligations: {1} compliant, {2} at risk, {3} non-compliant.", "Votre statut officiel de conformité est {0}. Obligations : {1} conforme(s), {2} à risque, {3} non conforme(s).", "O seu estado oficial de conformidade é {0}. Obrigações: {1} conforme(s), {2} em risco, {3} não conforme(s).");
        p("You have {0} certification record(s).", "Vous avez {0} certification(s) enregistrée(s).", "Tem {0} certificação(ões) registada(s).");
        p("You have no certification records.", "Vous n'avez aucune certification enregistrée.", "Não tem certificações registadas.");
        p("You have no learning path assigned, so there is no progress to show.", "Aucun parcours de formation ne vous est attribué, il n'y a donc pas de progression à afficher.", "Não tem nenhum percurso de aprendizagem atribuído, por isso não há progresso para mostrar.");
        p("Learning path {0} progress is {1}% ({2}/{3} mandatory modules).", "Parcours {0} : progression {1} % ({2}/{3} modules obligatoires).", "Percurso {0}: progresso {1}% ({2}/{3} módulos obrigatórios).");
        p("A mandatory training is non-compliant when its deadline has passed and it is not completed. It is at risk when the deadline is within {0} days (courses up to {1} hours) or {2} days (longer courses); certifications warn {3} days before expiry. Compliance is calculated as of {4}.",
          "Une formation obligatoire est non conforme quand son échéance est passée sans qu'elle soit terminée. Elle est à risque quand l'échéance est à moins de {0} jours (cours jusqu'à {1} heures) ou {2} jours (cours plus longs) ; les certifications alertent {3} jours avant expiration. La conformité est calculée au {4}.",
          "Uma formação obrigatória está não conforme quando o prazo passou sem ter sido concluída. Está em risco quando o prazo está a menos de {0} dias (cursos até {1} horas) ou {2} dias (cursos mais longos); as certificações avisam {3} dias antes de expirar. A conformidade é calculada a {4}.");
        p("You are compliant: nothing is overdue or at risk.", "Vous êtes conforme : rien n'est en retard ni à risque.", "Está conforme: nada está em atraso nem em risco.");
        p("You are non-compliant: {0} mandatory item(s) overdue: {1}.", "Vous êtes non conforme : {0} élément(s) obligatoire(s) en retard : {1}.", "Está não conforme: {0} item(ns) obrigatório(s) em atraso: {1}.");
        p("You are at risk: {0} item(s) due soon: {1}.", "Vous êtes à risque : {0} élément(s) arrivent à échéance : {1}.", "Está em risco: {0} item(ns) a vencer em breve: {1}.");
        p("due {0}", "échéance {0}", "prazo {0}");
        p("There is also a learning path called “{0}”.", "Il existe aussi un parcours appelé « {0} ».", "Existe também um percurso chamado «{0}».");
        // ---- manager
        p("Your team has {0} active direct report(s): {1}.", "Votre équipe compte {0} collaborateur(s) direct(s) actif(s) : {1}.", "A sua equipa tem {0} subordinado(s) direto(s) ativo(s): {1}.");
        p("Your team has no upcoming deadlines.", "Votre équipe n'a aucune échéance à venir.", "A sua equipa não tem prazos futuros.");
        p("Your team has {0} upcoming deadline(s): {1}.", "Votre équipe a {0} échéance(s) à venir : {1}.", "A sua equipa tem {0} prazo(s) futuro(s): {1}.");
        p("{0}: “{1}” due {2}", "{0} : « {1} », échéance {2}", "{0}: «{1}», prazo {2}");
        p("“{0}” due {1}", "« {0} », échéance {1}", "«{0}», prazo {1}");
        p("{0} is {1} with {2} open obligation(s).", "{0} est {1} avec {2} obligation(s) ouverte(s).", "{0} está {1} com {2} obrigação(ões) em aberto.");
        p("None of your {0} active direct reports is {1}.", "Aucun de vos {0} collaborateurs directs actifs n'est {1}.", "Nenhum dos seus {0} subordinados diretos ativos está {1}.");
        p("{0} of your {1} active direct reports are non-compliant (overdue mandatory items): {2}.", "{0} de vos {1} collaborateurs directs actifs sont non conformes (éléments obligatoires en retard) : {2}.", "{0} dos seus {1} subordinados diretos ativos estão não conformes (itens obrigatórios em atraso): {2}.");
        p("{0} of your {1} active direct reports are at risk (items due soon): {2}.", "{0} de vos {1} collaborateurs directs actifs sont à risque (éléments bientôt à échéance) : {2}.", "{0} dos seus {1} subordinados diretos ativos estão em risco (itens a vencer em breve): {2}.");
        p("{0} ({1} item(s), earliest “{2}” due {3})", "{0} ({1} élément(s), le plus ancien « {2} », échéance {3})", "{0} ({1} item(ns), o mais antigo «{2}», prazo {3})");
        p("{0} ({1} item(s))", "{0} ({1} élément(s))", "{0} ({1} item(ns))");
        p("KPIs for {0} in-scope people: requests {1}, implementation rate {2}%, total observed hours {3}, employee compliance rate {4}%.", "Indicateurs pour {0} personnes du périmètre : demandes {1}, taux de réalisation {2} %, heures observées {3}, taux de conformité des employés {4} %.", "Indicadores para {0} pessoas do âmbito: pedidos {1}, taxa de execução {2}%, horas observadas {3}, taxa de conformidade dos colaboradores {4}%.");
        p("Since {0}: {1}.", "Depuis le {0} : {1}.", "Desde {0}: {1}.");
        p("Your team has no open mandatory training.", "Votre équipe n'a aucune formation obligatoire en cours.", "A sua equipa não tem formação obrigatória em aberto.");
        p("Most needed by your team: {0}.", "Les plus demandés par votre équipe : {0}.", "Mais necessários na sua equipa: {0}.");
        p("“{0}” ({1} people)", "« {0} » ({1} personnes)", "«{0}» ({1} pessoas)");
        p("{0} of {1} people have no mandatory deadline in {2} {3}. Leave and calendars are not in the data, so this only reflects mandatory deadlines.", "{0} personne(s) sur {1} n'ont aucune échéance obligatoire en {2} {3}. Les congés et agendas ne sont pas dans les données : seules les échéances obligatoires sont prises en compte.", "{0} de {1} pessoas não têm nenhum prazo obrigatório em {2} de {3}. Férias e calendários não estão nos dados: só se consideram os prazos obrigatórios.");
        p("{0} managers can receive a delegation.", "{0} managers peuvent recevoir une délégation.", "{0} gestores podem receber uma delegação.");
        p("Enrol in “{0}”", "S'inscrire à « {0} »", "Inscrever-me em «{0}»");
        p("It is free, so you can enrol below without approval.", "Il est gratuit : vous pouvez vous inscrire ci-dessous sans approbation.", "É gratuito: pode inscrever-se abaixo sem aprovação.");
        p("Choose a course to enrol in", "Choisissez un cours auquel vous inscrire", "Escolha um curso para se inscrever");
        p("They are free: pick one below and you are enrolled straight away, with no approval.", "Ils sont gratuits : choisissez-en un ci-dessous et vous êtes inscrit immédiatement, sans approbation.", "São gratuitos: escolha um abaixo e fica inscrito de imediato, sem aprovação.");
        p("duration not recorded", "durée non renseignée", "duração não registada");
        // ---- training
        p("Company employee compliance rate (compliant including at risk) is {0}% and the obligation rate {1}%.", "Le taux de conformité des employés de l'entreprise (conformes, à risque inclus) est de {0} % et le taux par obligation de {1} %.", "A taxa de conformidade dos colaboradores da empresa (conformes, incluindo em risco) é de {0}% e a taxa por obrigação de {1}%.");
        p("Compliance by business unit is listed with numerators and denominators; unknown business units appear in an explicit Unknown bucket.", "La conformité par unité est listée avec numérateurs et dénominateurs ; les unités inconnues sont regroupées sous « Unknown ».", "A conformidade por unidade é listada com numeradores e denominadores; as unidades desconhecidas aparecem em «Unknown».");
        p("There are {0} overdue (Non-Compliant) obligations company-wide; the {1} earliest are listed.", "L'entreprise compte {0} obligations en retard (non conformes) ; les {1} plus anciennes sont listées.", "Há {0} obrigações em atraso (não conformes) na empresa; são listadas as {1} mais antigas.");
        p("Found {0} active course(s).", "{0} cours actif(s) trouvé(s).", "{0} curso(s) ativo(s) encontrado(s).");
        p("Found {0} active course(s) matching “{1}”: {2}.", "{0} cours actif(s) pour « {1} » : {2}.", "{0} curso(s) ativo(s) para «{1}»: {2}.");
        p("No active course matches “{0}”. The closest ones: {1}.", "Aucun cours actif ne correspond à « {0} ». Les plus proches : {1}.", "Nenhum curso ativo corresponde a «{0}». Os mais próximos: {1}.");
        p("Course {0}: {1}.", "Cours {0} : {1}.", "Curso {0}: {1}.");
        p("No IFCAM synchronization has run yet.", "Aucune synchronisation IFCAM n'a encore été exécutée.", "Ainda não foi executada nenhuma sincronização IFCAM.");
        p("Latest IFCAM run produced {0} rows: {1} added, {2} modified, {3} removed.", "La dernière synchronisation IFCAM a produit {0} lignes : {1} ajoutées, {2} modifiées, {3} supprimées.", "A última sincronização IFCAM produziu {0} linhas: {1} adicionadas, {2} alteradas, {3} removidas.");
        p("The change report has {0} change row(s).", "Le rapport contient {0} ligne(s) de changement.", "O relatório tem {0} linha(s) de alteração.");
        p("Import diagnostics grouped by code are listed.", "Les diagnostics d'import sont listés par code.", "Os diagnósticos de importação são listados por código.");
        p("Latest {0} audit events (minimized).", "Les {0} derniers événements d'audit (minimisés).", "Os {0} eventos de auditoria mais recentes (minimizados).");
        p("Active configuration revision {0} with reference date {1}.", "Configuration active : révision {0}, date de référence {1}.", "Configuração ativa: revisão {0}, data de referência {1}.");
        p("Employee compliance rate = employees compliant (including at risk) / employees with obligations, as in Analytics.", "Taux de conformité des employés = employés conformes (à risque inclus) / employés ayant des obligations, comme dans Analytics.", "Taxa de conformidade dos colaboradores = colaboradores conformes (incluindo em risco) / colaboradores com obrigações, como em Analytics.");
        p("Lowest compliance first, showing {0} of {1} business units: {2}.", "Conformité la plus faible d'abord, {0} unités sur {1} : {2}.", "Conformidade mais baixa primeiro, {0} de {1} unidades: {2}.");
        p("Highest compliance first, showing {0} of {1} business units: {2}.", "Conformité la plus élevée d'abord, {0} unités sur {1} : {2}.", "Conformidade mais alta primeiro, {0} de {1} unidades: {2}.");
        p("{0} unit(s) with no rate (no obligations) left out.", "{0} unité(s) sans taux (aucune obligation) exclue(s).", "{0} unidade(s) sem taxa (sem obrigações) excluída(s).");
        p("Obligation compliance rate = obligations compliant (including at risk) / all obligations, as in Analytics.", "Taux de conformité par obligation = obligations conformes (à risque incluses) / toutes les obligations, comme dans Analytics.", "Taxa de conformidade por obrigação = obrigações conformes (incluindo em risco) / todas as obrigações, como em Analytics.");
        p("No obligations found for {0}.", "Aucune obligation trouvée pour {0}.", "Nenhuma obrigação encontrada para {0}.");
        p("the company", "l'entreprise", "a empresa");
        p("For {0}: {1} of {2} obligations are compliant. Lowest: {3}.", "Pour {0} : {1} des {2} obligations sont conformes. Les plus faibles : {3}.", "Para {0}: {1} de {2} obrigações estão conformes. Mais baixas: {3}.");
        p("{0} overall: employee compliance rate {1}% ({2} of {3} people), rank {4} of {5} from the lowest.", "{0} au global : taux de conformité des employés {1} % ({2} personnes sur {3}), {4}e sur {5} en partant du plus faible.", "{0} no global: taxa de conformidade dos colaboradores {1}% ({2} de {3} pessoas), {4}.º de {5} a contar do mais baixo.");
        p("{0} has no employee compliance rate (no obligations).", "{0} n'a pas de taux de conformité (aucune obligation).", "{0} não tem taxa de conformidade (sem obrigações).");
        p("No active course is suspended.", "Aucun cours actif n'est suspendu.", "Nenhum curso ativo está suspenso.");
        p("No course is without enrolments.", "Aucun cours n'est sans inscription.", "Nenhum curso está sem inscrições.");
        p("{0} active courses are suspended: {1}.", "{0} cours actifs sont suspendus : {1}.", "{0} cursos ativos estão suspensos: {1}.");
        p("{0} orderable courses have no enrolments, assignments or requests: {1}.", "{0} cours proposés n'ont ni inscription, ni affectation, ni demande : {1}.", "{0} cursos disponíveis não têm inscrições, atribuições nem pedidos: {1}.");
        p("Tell me the date to test, for example “What changes if the reference date moves to 2027-01-15?”.", "Indiquez la date à tester, par exemple « What changes if the reference date moves to 2027-01-15? ».", "Indique a data a testar, por exemplo «What changes if the reference date moves to 2027-01-15?».");
        p("If the reference date moved from {0} to {1}: {2} people change status, {3} obligations change, and unresolved people go from {4} to {5}. This is a preview; nothing is saved.", "Si la date de référence passait du {0} au {1} : {2} personne(s) changent de statut, {3} obligations changent et les personnes non déterminées passent de {4} à {5}. Ceci est un aperçu ; rien n'est enregistré.", "Se a data de referência passasse de {0} para {1}: {2} pessoa(s) mudam de estado, {3} obrigações mudam e as pessoas por determinar passam de {4} para {5}. É uma pré-visualização; nada é guardado.");
        p("No import has run yet.", "Aucun import n'a encore été exécuté.", "Ainda não foi executada nenhuma importação.");
        p("Latest import per source: {0} sources, {1} rejected rows in total. This is a summary only; a real dry run needs a file (Imports > Preview).", "Dernier import par source : {0} sources, {1} lignes rejetées au total. Ce n'est qu'un résumé ; une simulation réelle demande un fichier (Imports > Preview).", "Última importação por fonte: {0} fontes, {1} linhas rejeitadas no total. É apenas um resumo; uma simulação real precisa de um ficheiro (Imports > Preview).");
        p("I cannot find request {0}.", "Je ne trouve pas la demande {0}.", "Não encontro o pedido {0}.");
        p("{0} ({1}) is {2} with no decision yet.", "{0} ({1}) est {2}, sans décision pour l'instant.", "{0} ({1}) está {2}, ainda sem decisão.");
        p("{0} ({1}) is {2}: {3}.", "{0} ({1}) est {2} : {3}.", "{0} ({1}) está {2}: {3}.");
        p("{0} {1} by {2} on {3}", "{0} {1} par {2} le {3}", "{0} {1} por {2} em {3}");
        p("approver not recorded", "approbateur non enregistré", "aprovador não registado");
        p("The assistant has not changed anything in the last {0} days.", "L'assistant n'a rien modifié au cours des {0} derniers jours.", "O assistente não alterou nada nos últimos {0} dias.");
        p("In the last {0} days the assistant made {1} confirmed change(s): {2}. Each was confirmed by a person and is in the audit log.", "Au cours des {0} derniers jours, l'assistant a effectué {1} modification(s) confirmée(s) : {2}. Chacune a été confirmée par une personne et figure dans le journal d'audit.", "Nos últimos {0} dias o assistente fez {1} alteração(ões) confirmada(s): {2}. Cada uma foi confirmada por uma pessoa e está no registo de auditoria.");
        p("{0}: {1} for {2}, {3} €, {4}.", "{0} : {1} pour {2}, {3} €, {4}.", "{0}: {1} para {2}, {3} €, {4}.");
        p("{0}: {1} for {2}, {3} €, {4} at the {5} stage, waiting {6} days.", "{0} : {1} pour {2}, {3} €, {4} à l'étape {5}, depuis {6} jours.", "{0}: {1} para {2}, {3} €, {4} na etapa {5}, há {6} dias.");
        // ---- finance
        p("Budget {0}: {1} €, spent {2} €, forecast (pending approval) {3} €, remaining {4} €.", "Budget {0} : {1} €, dépensé {2} €, prévision (en attente) {3} €, reste {4} €.", "Orçamento {0}: {1} €, gasto {2} €, previsão (pendente) {3} €, resta {4} €.");
        p("No business unit is over budget for {0}.", "Aucune unité ne dépasse son budget en {0}.", "Nenhuma unidade ultrapassa o orçamento em {0}.");
        p("{0} business unit(s) are over budget: {1}.", "{0} unité(s) dépassent leur budget : {1}.", "{0} unidade(s) ultrapassam o orçamento: {1}.");
        p("I cannot find business unit {0} in the {1} budget.", "Je ne trouve pas l'unité {0} dans le budget {1}.", "Não encontro a unidade {0} no orçamento {1}.");
        p("Spent = approved requests of the year; Forecast = requests still pending approval; Remaining = Budget - Spent - Forecast.", "Dépensé = demandes approuvées de l'année ; Prévision = demandes en attente ; Reste = Budget - Dépensé - Prévision.", "Gasto = pedidos aprovados do ano; Previsão = pedidos pendentes; Restante = Orçamento - Gasto - Previsão.");
        p("The forecast is only available for the whole year, not per quarter.", "La prévision n'existe que pour l'année entière, pas par trimestre.", "A previsão só existe para o ano inteiro, não por trimestre.");
        p("No approved spend recorded for {0}.", "Aucune dépense approuvée enregistrée pour {0}.", "Nenhuma despesa aprovada registada em {0}.");
        p("Approved spend in {0} is {1} €. There is no approved spend recorded for {2}, so there is nothing to compare with.", "La dépense approuvée en {0} est de {1} €. Aucune dépense approuvée n'est enregistrée pour {2} : pas de comparaison possible.", "A despesa aprovada em {0} é de {1} €. Não há despesa aprovada registada em {2}, por isso não há comparação.");
        p("Approved spend: {0} € in {1} against {2} € in {3}.", "Dépense approuvée : {0} € en {1} contre {2} € en {3}.", "Despesa aprovada: {0} € em {1} contra {2} € em {3}.");
        p("Approved spend {0} by business unit: {1}.", "Dépense approuvée {0} par unité : {1}.", "Despesa aprovada {0} por unidade: {1}.");
        p("Approved spend {0} by provider: {1}.", "Dépense approuvée {0} par fournisseur : {1}.", "Despesa aprovada {0} por fornecedor: {1}.");
        p("No paid request is pending.", "Aucune demande payante n'est en attente.", "Nenhum pedido pago está pendente.");
        p("Largest pending: {0}.", "Plus grosses demandes en attente : {0}.", "Maiores pedidos pendentes: {0}.");
        p("Finance made no decision in {0}.", "La Finance n'a pris aucune décision en {0}.", "As Finanças não tomaram decisões em {0}.");
        p("In {0} Finance made {1} decision(s); approved spend {2} €.", "En {0}, la Finance a pris {1} décision(s) ; dépense approuvée {2} €.", "Em {0} as Finanças tomaram {1} decisão(ões); despesa aprovada {2} €.");
        p("{0} pending request(s) have an unusual cost: {1}.", "{0} demande(s) en attente ont un coût inhabituel : {1}.", "{0} pedido(s) pendentes têm um custo invulgar: {1}.");
        p("no list price to compare", "aucun prix catalogue pour comparer", "sem preço de catálogo para comparar");
        p("cost {0} € vs usual {1} €", "coût {0} € contre {1} € habituellement", "custo {0} € contra {1} € habitual");
        p("I can't show a colleague's training. In the Finance role I only answer about approvals, budgets and training spend.", "Je ne peux pas montrer la formation d'un collègue. Avec le rôle Finance, je réponds seulement sur les validations, les budgets et les dépenses de formation.", "Não posso mostrar a formação de um colega. No perfil Finanças respondo apenas sobre aprovações, orçamentos e despesas de formação.");
        // ---- comparison
        p("Comparing {0}.", "Comparaison de {0}.", "Comparação de {0}.");
        p("“{0}”: {1}, {2} h, {3}", "« {0} » : {1}, {2} h, {3}", "«{0}»: {1}, {2} h, {3}");
        // ---- actions
        p("{0} days before “{1}” (due {2}) was {3}, which has passed. Choose another date below.", "{0} jours avant « {1} » (échéance {2}), c'était le {3} : cette date est passée. Choisissez une autre date ci-dessous.", "{0} dias antes de «{1}» (prazo {2}) era {3}, data que já passou. Escolha outra data abaixo.");
        p("{0} days before “{1}” (due {2}) was {3}, which has passed, and there is no later date left to offer.", "{0} jours avant « {1} » (échéance {2}), c'était le {3} : cette date est passée et il ne reste aucune autre date possible.", "{0} dias antes de «{1}» (prazo {2}) era {3}, data que já passou e não resta outra data possível.");
        p("You already have a reminder for “{0}” on {1}. I can move it to {2}. Confirm below.", "Vous avez déjà un rappel pour « {0} » le {1}. Je peux le déplacer au {2}. Confirmez ci-dessous.", "Já tem um lembrete para «{0}» em {1}. Posso movê-lo para {2}. Confirme abaixo.");
        p("You already have a reminder on {0}.", "Vous avez déjà un rappel le {0}.", "Já tem um lembrete em {0}.");
        p("Move my reminder to {0}", "Déplacer mon rappel au {0}", "Mover o meu lembrete para {0}");
        p("{0} person(s) were just reminded, inside the reminder interval, so I am not offering to remind them again.", "{0} personne(s) viennent d'être relancées, dans l'intervalle de rappel : je ne propose pas de les relancer.", "{0} pessoa(s) acabaram de ser lembradas, dentro do intervalo de lembrete, por isso não proponho lembrá-las de novo.");
        p("{0} person(s) were just reminded and are left out.", "{0} personne(s) viennent d'être relancées et sont exclues.", "{0} pessoa(s) acabaram de ser lembradas e ficam de fora.");
        p("Remind {0} people with overdue training", "Relancer {0} personnes en retard de formation", "Lembrar {0} pessoas com formação em atraso");
        p("Remind {0} person(s) in {1}", "Relancer {0} personne(s) de {1}", "Lembrar {0} pessoa(s) de {1}");
        p("Open the non-compliant view", "Ouvrir la vue des non conformes", "Abrir a vista dos não conformes");
        p("Open my requests", "Ouvrir mes demandes", "Abrir os meus pedidos");
        p("Request “{0}”", "Demander « {0} »", "Pedir «{0}»");
        p("Choose a course to request", "Choisir un cours à demander", "Escolher um curso a pedir");
        p("Choose the course to assign to {0} person(s)", "Choisir le cours à attribuer à {0} personne(s)", "Escolher o curso a atribuir a {0} pessoa(s)");
        p("{0} courses match “{1}”. Choose the one to assign below; nothing is assigned until you confirm.", "{0} cours correspondent à « {1} ». Choisissez celui à attribuer ci-dessous ; rien n'est attribué avant confirmation.", "{0} cursos correspondem a «{1}». Escolha abaixo o que atribuir; nada é atribuído antes de confirmar.");
        p("You can request it below.", "Vous pouvez le demander ci-dessous.", "Pode pedi-lo abaixo.");
        p("Pick the one you want below and I will submit the request.", "Choisissez celui que vous voulez ci-dessous et j'enverrai la demande.", "Escolha abaixo o que quer e eu envio o pedido.");
        p("You already have a request for each of them ({0}).", "Vous avez déjà une demande pour chacun ({0}).", "Já tem um pedido para cada um ({0}).");
        p("Request renewal of “{0}”", "Demander le renouvellement de « {0} »", "Pedir a renovação de «{0}»");
        p("I can submit a renewal request for you; confirm below.", "Je peux envoyer une demande de renouvellement ; confirmez ci-dessous.", "Posso enviar um pedido de renovação; confirme abaixo.");
        // ---- block titles, columns, tiles, links
        p("Your obligations", "Vos obligations", "As suas obrigações"); p("Obligation", "Obligation", "Obrigação"); p("Due", "Échéance", "Prazo"); p("Status", "Statut", "Estado");
        p("Compliant", "Conformes", "Conformes"); p("At risk", "À risque", "Em risco"); p("Non-compliant", "Non conformes", "Não conformes"); p("Unresolved", "Non déterminés", "Por determinar"); p("Not applicable", "Non applicable", "Não aplicável");
        p("Open dashboard", "Ouvrir le tableau de bord", "Abrir o painel"); p("Dashboard", "Tableau de bord", "Painel");
        p("Pending mandatory training", "Formations obligatoires en attente", "Formação obrigatória pendente"); p("Training", "Formation", "Formação"); p("Open My training", "Ouvrir Mes formations", "Abrir A minha formação"); p("My training", "Mes formations", "A minha formação");
        p("Calendar", "Calendrier", "Calendário"); p("Recommended for you", "Recommandé pour vous", "Recomendado para si"); p("Recommendations", "Recommandations", "Recomendações");
        p("Certifications", "Certifications", "Certificações"); p("Certification", "Certification", "Certificação"); p("Expires", "Expire", "Expira"); p("Validity", "Validité", "Validade"); p("Open certifications", "Ouvrir les certifications", "Abrir certificações");
        p("Learning paths", "Parcours de formation", "Percursos de aprendizagem"); p("Path", "Parcours", "Percurso"); p("Mandatory modules", "Modules obligatoires", "Módulos obrigatórios"); p("Progress", "Progression", "Progresso"); p("Open paths", "Ouvrir les parcours", "Abrir percursos");
        p("Compliance", "Conformité", "Conformidade"); p("Team heatmap", "Carte de l'équipe", "Mapa da equipa"); p("Open team heatmap", "Ouvrir la carte de l'équipe", "Abrir o mapa da equipa");
        p("Non-compliant people", "Personnes non conformes", "Pessoas não conformes"); p("At-risk people", "Personnes à risque", "Pessoas em risco"); p("Person", "Personne", "Pessoa"); p("Open items", "Éléments ouverts", "Itens em aberto"); p("Earliest item", "Élément le plus ancien", "Item mais antigo");
        p("Upcoming team deadlines", "Prochaines échéances de l'équipe", "Próximos prazos da equipa"); p("Open the filtered view", "Ouvrir la vue filtrée", "Abrir a vista filtrada"); p("Open compliance", "Ouvrir la conformité", "Abrir conformidade");
        p("Open obligations of {0}", "Obligations ouvertes de {0}", "Obrigações em aberto de {0}"); p("Person profile", "Profil de la personne", "Perfil da pessoa"); p("Open profile", "Ouvrir le profil", "Abrir perfil");
        p("Employee rate", "Taux employés", "Taxa de colaboradores"); p("Obligation rate", "Taux obligations", "Taxa de obrigações"); p("Executive dashboard", "Tableau de bord exécutif", "Painel executivo"); p("Open executive dashboard", "Ouvrir le tableau exécutif", "Abrir o painel executivo");
        p("Compliance by business unit", "Conformité par unité", "Conformidade por unidade"); p("Business unit", "Unité", "Unidade"); p("Active people", "Personnes actives", "Pessoas ativas");
        p("Overdue obligations", "Obligations en retard", "Obrigações em atraso"); p("Earliest overdue obligations", "Obligations en retard les plus anciennes", "Obrigações em atraso mais antigas");
        p("Training requests", "Demandes de formation", "Pedidos de formação"); p("Approved requests", "Demandes approuvées", "Pedidos aprovados"); p("Implemented trainings", "Formations réalisées", "Formações realizadas"); p("Implementation rate", "Taux de réalisation", "Taxa de execução"); p("Total hours", "Heures totales", "Horas totais"); p("Average hours", "Heures moyennes", "Horas médias"); p("Analytics", "Analytics", "Analytics"); p("Open Analytics", "Ouvrir Analytics", "Abrir Analytics");
        p("Matching courses", "Cours correspondants", "Cursos correspondentes"); p("Course", "Cours", "Curso"); p("Category", "Catégorie", "Categoria"); p("Hours", "Heures", "Horas"); p("Cost (€)", "Coût (€)", "Custo (€)"); p("Cost", "Coût", "Custo"); p("Open catalogue", "Ouvrir le catalogue", "Abrir o catálogo"); p("Catalogue", "Catalogue", "Catálogo");
        p("Your requests", "Vos demandes", "Os seus pedidos"); p("Request", "Demande", "Pedido"); p("Waiting for", "En attente de", "A aguardar"); p("Waiting / SLA (days)", "Attente / SLA (jours)", "Espera / SLA (dias)"); p("Open My requests", "Ouvrir Mes demandes", "Abrir Os meus pedidos"); p("My requests", "Mes demandes", "Os meus pedidos");
        p("Due soonest", "Échéances les plus proches", "Prazos mais próximos"); p("Popular in your business unit", "Populaires dans votre unité", "Populares na sua unidade"); p("Open recommendations", "Ouvrir les recommandations", "Abrir recomendações");
        p("Closest matches", "Résultats les plus proches", "Resultados mais próximos"); p("Learning plan", "Plan de formation", "Plano de formação"); p("Approval path", "Circuit d'approbation", "Circuito de aprovação"); p("Duration", "Durée", "Duração"); p("Approval", "Validation", "Aprovação");
        p("Manager, Training, Finance", "Manager, Formation, Finance", "Gestor, Formação, Finanças"); p("Manager, Training", "Manager, Formation", "Gestor, Formação"); p("Your status", "Votre statut", "O seu estado"); p("Provider", "Fournisseur", "Fornecedor"); p("Course comparison", "Comparaison de cours", "Comparação de cursos");
        p("Completed", "Terminé", "Concluído"); p("Requested", "Demandé", "Pedido feito"); p("Not requested", "Non demandé", "Não pedido");
        p("Waiting for you", "En attente de votre décision", "A aguardar a sua decisão"); p("State", "État", "Estado"); p("Check", "Contrôle", "Verificação"); p("Approvals", "Validations", "Aprovações"); p("Open approvals", "Ouvrir les validations", "Abrir aprovações");
        p("Courses your team needs most", "Cours les plus nécessaires à votre équipe", "Cursos mais necessários à sua equipa"); p("People", "Personnes", "Pessoas"); p("Overdue", "En retard", "Em atraso"); p("Trends", "Tendances", "Tendências");
        p("Availability in {0}", "Disponibilité en {0}", "Disponibilidade em {0}"); p("Deadlines", "Échéances", "Prazos"); p("Availability", "Disponibilité", "Disponibilidade"); p("Delegations", "Délégations", "Delegações");
        p("Lowest compliance first", "Conformité la plus faible d'abord", "Conformidade mais baixa primeiro"); p("Highest compliance first", "Conformité la plus élevée d'abord", "Conformidade mais alta primeiro"); p("Compliant / total", "Conformes / total", "Conformes / total");
        p("Compliance by obligation: {0}", "Conformité par obligation : {0}", "Conformidade por obrigação: {0}"); p("Rate", "Taux", "Taxa");
        p("Suspended courses", "Cours suspendus", "Cursos suspensos"); p("Courses without enrolments", "Cours sans inscription", "Cursos sem inscrições"); p("Configuration", "Configuration", "Configuração"); p("Open Configuration", "Ouvrir la configuration", "Abrir a configuração");
        p("Latest import per source", "Dernier import par source", "Última importação por fonte"); p("Source", "Source", "Fonte"); p("Loaded", "Chargées", "Carregadas"); p("Rejected", "Rejetées", "Rejeitadas"); p("Open Imports", "Ouvrir les imports", "Abrir importações"); p("Imports", "Imports", "Importações");
        p("Decisions on {0}", "Décisions sur {0}", "Decisões sobre {0}"); p("Stage", "Étape", "Etapa"); p("Decision", "Décision", "Decisão"); p("By", "Par", "Por"); p("Date", "Date", "Data"); p("Audit", "Audit", "Auditoria"); p("Open the audit log", "Ouvrir le journal d'audit", "Abrir o registo de auditoria");
        p("Budget {0}", "Budget {0}", "Orçamento {0}"); p("Budget", "Budget", "Orçamento"); p("Spent", "Dépensé", "Gasto"); p("Forecast", "Prévision", "Previsão"); p("Remaining", "Reste", "Restante"); p("Used", "Utilisé", "Utilizado"); p("Open Budget", "Ouvrir le budget", "Abrir o orçamento");
        p("Spend by business unit {0}", "Dépense par unité {0}", "Despesa por unidade {0}"); p("Spend by provider {0}", "Dépense par fournisseur {0}", "Despesa por fornecedor {0}");
        p("Largest pending requests", "Plus grosses demandes en attente", "Maiores pedidos pendentes"); p("At stage", "À l'étape", "Na etapa"); p("Finance decisions in {0}", "Décisions Finance de {0}", "Decisões das Finanças em {0}"); p("Open history", "Ouvrir l'historique", "Abrir o histórico"); p("History", "Historique", "Histórico"); p("Unusual costs", "Coûts inhabituels", "Custos invulgares");
        p("IFCAM", "IFCAM", "IFCAM");
    }
}
