package com.klx.learninghub.ai;

import java.util.HashMap;
import java.util.Map;

/**
 * Assistant wording in French and Portuguese. English is the default text written at the call site, so a missing
 * translation falls back to English instead of showing a key. Placeholders are {0}, {1}...
 */
public final class Msg {
    private Msg() {}

    private static final Map<String, String[]> T = new HashMap<>();
    private static void m(String key, String fr, String pt) { T.put(key, new String[]{fr, pt}); }

    static {
        m("assign.date", "Une affectation obligatoire nécessite une date cible. Redemandez avec une date, par exemple « assign {0} as mandatory by {1} ».", "Uma atribuição obrigatória precisa de uma data-limite. Volte a pedir com uma data, por exemplo «assign {0} as mandatory by {1}».");
        m("assign.nobody", "Il ne reste personne à qui affecter « {0} ».", "Não resta ninguém a quem atribuir «{0}».");
        m("assign.nocourse", "Je ne trouve aucun cours actif pour « {0} ». Les plus proches : {1}. Lequel affecter ?", "Não encontro nenhum curso ativo para «{0}». Os mais próximos: {1}. Qual devo atribuir?");
        m("assign.ready", "Je peux affecter « {0} » ({1}) à {2} personne(s).", "Posso atribuir «{0}» ({1}) a {2} pessoa(s).");
        m("assign.skipped", "{0} l'ont déjà ou l'ont terminé : {1}.", "{0} já o têm ou concluíram: {1}.");
        m("assign.title", "Affecter « {0} » à {1} personne(s)", "Atribuir «{0}» a {1} pessoa(s)");
        m("atrisk", "élément(s) à risque", "item(ns) em risco");
        m("bulk.excluded", "{0} demande(s) payante(s) ne sont pas incluses ; décidez-les une par une.", "{0} pedido(s) pagos não estão incluídos; decida-os um a um.");
        m("bulk.ready", "{0} demande(s) à coût zéro peuvent être approuvées ensemble : {1}.", "{0} pedido(s) sem custo podem ser aprovados em conjunto: {1}.");
        m("bulk.title", "Approuver {0} demande(s) à coût zéro", "Aprovar {0} pedido(s) sem custo");
        m("cert.expiredsummary", "Vous avez {0} certification(s) enregistrée(s) ; expirée(s) : {1}.", "Tem {0} certificação(ões) registada(s); expirada(s): {1}.");
        m("confirm.below", "Confirmez ci-dessous.", "Confirme abaixo.");
        m("create.exists", "Un cours actif nommé « {0} » existe déjà ({1}).", "Já existe um curso ativo chamado «{0}» ({1}).");
        m("create.missing", "Pour ajouter un cours, il me manque : {0}. Par exemple : add course \"Kubernetes Basics\", provider LinkedIn, category IT, 6 hours, 0 €, https://example.org/course.", "Para adicionar um curso ainda preciso de: {0}. Por exemplo: add course \"Kubernetes Basics\", provider LinkedIn, category IT, 6 hours, 0 €, https://example.org/course.");
        m("create.ready", "Voici le cours tel que je l'ai compris. Vérifiez les champs et confirmez ci-dessous.", "Eis o curso tal como o entendi. Verifique os campos e confirme abaixo.");
        m("create.title", "Créer le cours « {0} »", "Criar o curso «{0}»");
        m("decide.notqueue", "{0} n'attend pas votre décision (déjà décidée, à une autre étape ou hors de votre périmètre).", "{0} não aguarda a sua decisão (já decidido, noutra etapa ou fora do seu âmbito).");
        m("decide.which", "De quelle demande parlez-vous ? En attente de vous : {0}.", "A que pedido se refere? A aguardar por si: {0}.");
        m("delegate.ask", "Dites-moi à qui et jusqu'à quand en une phrase, par exemple « delegate my approvals to {0} until {1} ». Managers possibles : {2}.", "Diga-me a quem e até quando numa frase, por exemplo «delegate my approvals to {0} until {1}». Gestores disponíveis: {2}.");
        m("delegate.nobody", "Personne d'autre n'a le rôle Manager : il n'y a personne à qui déléguer.", "Mais ninguém tem o perfil Gestor, por isso não há a quem delegar.");
        m("delegate.overlap", "Vous avez déjà une délégation sur cette période. Révoquez-la d'abord sur l'écran Délégations.", "Já tem uma delegação neste período. Revogue-a primeiro no ecrã Delegações.");
        m("delegate.past", "{0} est dans le passé. Donnez une date à partir d'aujourd'hui.", "{0} está no passado. Indique uma data a partir de hoje.");
        m("delegate.ready", "{0} déciderait vos validations du {1} au {2}. Confirmez ci-dessous.", "{0} decidiria as suas aprovações de {1} a {2}. Confirme abaixo.");
        m("delegate.title", "Déléguer les validations à {0}", "Delegar aprovações em {0}");
        m("export.where", "Je ne crée pas de fichiers dans le chat ; l'export CSV est sur l'écran ci-dessous.", "Não crio ficheiros no chat; a exportação CSV está no ecrã abaixo.");
        m("mandatory", "élément(s) obligatoire(s)", "item(ns) obrigatório(s)");
        m("nodata", "Je n'ai pas trouvé de données auxquelles vous avez accès pour cela. Essayez une des suggestions ci-dessous.", "Não encontrei dados a que tenha acesso para isso. Experimente uma das sugestões abaixo.");
        m("offtopic.try", "Voici ce avec quoi je peux aider.", "Eis em que posso ajudar.");
        m("offtopic.EMPLOYEE", "Je réponds uniquement aux questions sur votre formation et votre conformité.", "Só respondo a perguntas sobre a sua formação e conformidade.");
        m("offtopic.MANAGER", "Je réponds uniquement aux questions sur la formation de votre équipe et la vôtre.", "Só respondo a perguntas sobre a sua formação e a da sua equipa.");
        m("offtopic.TRAINING", "Je réponds uniquement aux questions sur la formation et la conformité.", "Só respondo a perguntas sobre formação e conformidade.");
        m("offtopic.FINANCE", "Je réponds uniquement aux questions sur les validations, budgets et dépenses de formation.", "Só respondo a perguntas sobre aprovações, orçamentos e despesas de formação.");
        m("scope.MANAGER", "Je ne peux montrer que vous et vos collaborateurs directs, pas les personnes ou unités hors de votre équipe. Voici votre équipe :", "Só posso mostrar-lhe a si e aos seus subordinados diretos, não pessoas ou unidades fora da sua equipa. Eis a sua equipa:");
        m("scope.EMPLOYEE", "Je ne peux montrer que vos propres données de formation, pas celles d'autres personnes. Voici les vôtres :", "Só posso mostrar os seus próprios dados de formação, não os de outras pessoas. Eis os seus:");
        m("scope.TRAINING", "Je ne peux pas montrer cela. Voici la vue de l'entreprise :", "Não posso mostrar isso. Eis a vista da empresa:");
        m("plan.title", "S'inscrire ou demander les {0} cours", "Inscrever-me ou pedir os {0} cursos");
        m("reject.reason", "Quel est le motif du refus de {0} ? Écrivez-le et je préparerai la confirmation.", "Qual é o motivo para rejeitar {0}? Escreva-o e preparo a confirmação.");
        m("reject.title", "Refuser {0}", "Rejeitar {0}");
        m("approve.title", "Approuver {0}", "Aprovar {0}");
        m("remind.exists", "Vous avez déjà un rappel pour « {0} » le {1}.", "Já tem um lembrete para «{0}» em {1}.");
        m("remind.nodeadline", "Vous n'avez aucune échéance datée à venir à rappeler.", "Não tem nenhum prazo futuro para lembrar.");
        m("remind.ready", "« {0} » est due le {1}. Je peux vous le rappeler le {2}. Confirmez ci-dessous.", "«{0}» tem prazo em {1}. Posso lembrá-lo em {2}. Confirme abaixo.");
        m("remind.title", "Me le rappeler le {0}", "Lembrar-me em {0}");
        m("remindbu.none", "Personne à {0} n'a de formation en retard.", "Ninguém em {0} tem formação em atraso.");
        m("remindbu.ready", "{0} personne(s) de {1} ont des formations en retard. Confirmez ci-dessous pour les relancer.", "{0} pessoa(s) de {1} têm formação em atraso. Confirme abaixo para as lembrar.");
        m("report.once", "La planification mensuelle n'est pas encore disponible ; je peux l'envoyer une fois maintenant.", "O agendamento mensal ainda não está disponível; posso enviar uma vez agora.");
        m("report.title", "M'envoyer ce résumé de conformité", "Enviar-me este resumo de conformidade");
        m("request", "demande(s)", "pedido(s)");
        m("role.missing", "Votre compte n'a pas le rôle {0} : je ne peux répondre qu'en tant que {1}.", "A sua conta não tem o perfil {0}, por isso só posso responder como {1}.");
        m("role.switch", "Cela relève du rôle {0}. Changez ci-dessous ; une nouvelle conversation commence pour ne jamais mélanger les périmètres.", "Isso pertence ao perfil {0}. Mude abaixo; começa uma nova conversa para nunca misturar âmbitos.");
        m("role.title", "Passer au rôle {0}", "Mudar para o perfil {0}");
        m("withdraw.nothing", "Vous n'avez aucune demande en attente à annuler.", "Não tem nenhum pedido pendente para cancelar.");
        m("withdraw.several", "{0} demandes en attente correspondent. Confirmez celle à annuler.", "Há {0} pedidos pendentes que correspondem. Confirme o que quer cancelar.");
        m("withdraw.title", "Annuler {0}", "Cancelar {0}");
        m("withdraw.which", "Je n'ai pas trouvé de correspondance. Vos demandes en attente : {0}. Laquelle annuler ?", "Não encontrei correspondência. Os seus pedidos pendentes: {0}. Qual devo cancelar?");
        m("req.none", "Vous n'avez encore aucune demande de formation.", "Ainda não tem pedidos de formação.");
        m("req.notfound", "Je ne trouve pas {0} parmi vos demandes.", "Não encontro {0} entre os seus pedidos.");
        m("req.waiting", "Vous avez {0} en attente : {1}.", "Tem {0} a aguardar: {1}.");
        m("req.nothing_waiting", "Rien n'est en attente : vos demandes sont toutes traitées.", "Nada está a aguardar: os seus pedidos estão todos tratados.");
        m("req.total", "Vous avez {0} au total ({1}).", "Tem {0} no total ({1}).");
        m("req.one.pending", "{0} « {1} » est en attente à l'étape {2}, depuis {3} (SLA {4} jours).", "{0} «{1}» está pendente na etapa {2}, há {3} (SLA {4} dias).");
        m("req.one.approved", "{0} « {1} » est approuvée ({2}).", "{0} «{1}» está aprovado ({2}).");
        m("req.one.rejected", "{0} « {1} » a été refusée ({2}).", "{0} «{1}» foi rejeitado ({2}).");
        m("stage.MANAGER", "votre manager", "o seu gestor");
        m("stage.TRAINING", "l'équipe Formation", "a equipa de Formação");
        m("stage.FINANCE", "la Finance", "as Finanças");
        m("plural.request", "demande(s)", "pedido(s)");
        m("plural.mandatory", "formation(s) obligatoire(s)", "formação(ões) obrigatória(s)");
        m("plural.atrisk", "formation(s) à risque", "formação(ões) em risco");
        m("missing.more", "et {0} de plus", "e mais {0}");
        m("missing.due", "échéance {0}", "prazo {0}");
        m("req.counts", "{0} approuvée(s), {1} refusée(s)", "{0} aprovado(s), {1} rejeitado(s)");
        m("approvals.free", "{0} à coût zéro.", "{0} sem custo.");
        m("approvals.unusual", "{0} avec un coût inhabituel.", "{0} com um custo invulgar.");
        m("budget.noremaining", "Dépensé {0} € et prévu {1} € sont indiqués sans reste.", "Gasto {0} € e previsto {1} € são apresentados sem valor restante.");
        m("withdraw.already", "{0} est déjà annulée.", "{0} já está cancelado.");
        m("withdraw.notpending", "{0} ne peut plus être annulée : elle est {1}.", "{0} já não pode ser cancelado: está {1}.");
        m("withdraw.found", "Je peux annuler {0} « {1} » (en attente). Confirmez ci-dessous.", "Posso cancelar {0} «{1}» (pendente). Confirme abaixo.");
        m("withdraw.none", "Je ne trouve aucune demande correspondante.", "Não encontro nenhum pedido correspondente.");
        m("withdraw.many", "Plusieurs demandes correspondent : {0}. Dites-moi laquelle annuler.", "Vários pedidos correspondem: {0}. Diga-me qual cancelar.");
        m("rec.none", "Aucune recommandation pour le moment.", "Não há recomendações de momento.");
        m("rec.some", "Vous avez {0} recommandation(s) : {1}.", "Tem {0} recomendação(ões): {1}.");
        m("rec.fallback.mandatory", "Prochaines formations obligatoires : {0}.", "Próximas formações obrigatórias: {0}.");
        m("rec.fallback.popular", "Populaires dans votre unité : {0}.", "Populares na sua unidade: {0}.");
        m("missing.none", "Vous n'avez aucune formation obligatoire en retard ni à risque.", "Não tem formações obrigatórias em atraso nem em risco.");
        m("missing.head", "Il vous reste {0} à faire : {1}.", "Tem {0} por fazer: {1}.");
        m("missing.overdue_since", "{0} en retard depuis le {1}", "{0} em atraso desde {1}");
        m("cert.expired", "« {0} » a expiré le {1}", "«{0}» expirou em {1}");
        m("cert.ok", "Vous avez {0} certification(s) valide(s).", "Tem {0} certificação(ões) válida(s).");
        m("course.notfound", "Je ne trouve aucun cours actif pour « {0} ».", "Não encontro nenhum curso ativo para «{0}».");
        m("course.info", "« {0} » : {1}, {2}, {3}. Parcours d'approbation : {4}.", "«{0}»: {1}, {2}, {3}. Percurso de aprovação: {4}.");
        m("course.status.requested", "Vous l'avez déjà demandée ({0}).", "Já o pediu ({0}).");
        m("course.status.completed", "Vous l'avez déjà terminée.", "Já o concluiu.");
        m("course.status.none", "Vous ne l'avez ni demandée ni terminée.", "Ainda não o pediu nem concluiu.");
        m("path.free", "gratuit : sans approbation, inscription directe", "gratuito: sem aprovação, inscrição direta");
        m("path.paid", "payant : manager, Formation puis Finance", "pago: gestor, Formação e depois Finanças");
        m("goal.head", "Voici un parcours de {0} cours pour « {1} » ({2} h, {3} € au total).", "Eis um plano de {0} cursos para «{1}» ({2} h, {3} € no total).");
        m("goal.none", "Je ne trouve pas de cours pour « {0} ». Voici les plus proches : {1}.", "Não encontro cursos para «{0}». Os mais próximos: {1}.");
        m("approvals.none", "Rien n'attend votre décision.", "Nada aguarda a sua decisão.");
        m("approvals.some", "{0} en attente de votre décision{1}.", "{0} a aguardar a sua decisão{1}.");
        m("approvals.escalated", " dont {0} escaladée(s)", " das quais {0} escalado(s)");
        m("approve.preview", "Je vais approuver {0}. Rien ne change avant votre confirmation.", "Vou aprovar {0}. Nada muda até confirmar.");
        m("reject.ask_reason", "Quel est le motif du refus de {0} ? Répondez avec le motif.", "Qual é o motivo da rejeição de {0}? Responda com o motivo.");
        m("reject.preview", "Je vais refuser {0} avec le motif « {1} ». Rien ne change avant votre confirmation.", "Vou rejeitar {0} com o motivo «{1}». Nada muda até confirmar.");
        m("notfound.request", "Je ne trouve pas {0} parmi les demandes qui vous attendent.", "Não encontro {0} entre os pedidos que o aguardam.");
        m("bulk.none", "Aucune demande à coût zéro n'attend votre décision.", "Nenhum pedido sem custo aguarda a sua decisão.");
        m("bulk.some", "{0} demande(s) à coût zéro peuvent être approuvées d'un coup : {1}.", "{0} pedido(s) sem custo podem ser aprovados de uma vez: {1}.");
        m("scope.team", "Je peux seulement montrer votre équipe directe, pas les autres équipes ni toute l'entreprise. Voici votre équipe :", "Só posso mostrar a sua equipa direta, não outras equipas nem a empresa toda. Eis a sua equipa:");
        m("scope.self", "Je peux seulement montrer vos propres données de formation, pas celles d'autres personnes. Voici votre situation :", "Só posso mostrar os seus próprios dados de formação, não os de outras pessoas. Eis a sua situação:");
        m("offtopic", "Je réponds aux questions sur la formation et la conformité dans votre périmètre.", "Respondo a perguntas sobre formação e conformidade no seu âmbito.");
        m("cannot", "Je ne peux pas encore faire cela depuis le chat, mais voici ce qui est possible :", "Ainda não consigo fazer isso no chat, mas isto é possível:");
        m("switch.offer", "Pour cela, passez au rôle {0}. Je ne mélange jamais les périmètres dans une réponse.", "Para isso, mude para o perfil {0}. Nunca misturo âmbitos numa resposta.");
        m("switch.unavailable", "Vous n'avez pas le rôle {0}.", "Não tem o perfil {0}.");
        m("budget.none", "Aucun budget défini pour {0}.", "Nenhum orçamento definido para {0}.");
        m("budget.bu", "{0} : budget {1} €, dépensé {2} €, prévu {3} €, reste {4} €.", "{0}: orçamento {1} €, gasto {2} €, previsto {3} €, resta {4} €.");
        m("anomaly.none", "Aucun coût inhabituel détecté.", "Nenhum custo invulgar detetado.");
        m("reminder.set", "Je vais vous rappeler {0} jours avant l'échéance « {1} » ({2}).", "Vou lembrá-lo {0} dias antes do prazo «{1}» ({2}).");
        m("reminder.nodeadline", "Vous n'avez aucune échéance à venir à rappeler.", "Não tem prazos futuros para lembrar.");
        m("done.already", "Déjà fait", "Já feito");
        m("done.nolonger", "Plus nécessaire", "Já não é necessário");
        m("greeting", "Bonjour ! Voici ce que je peux faire pour vous :", "Olá! Eis o que posso fazer por si:");
        m("rank.head", "{0} unités sur {1}, du taux le plus bas au plus haut (taux employés conformes, à risque inclus)", "{0} de {1} unidades, da taxa mais baixa à mais alta (taxa de colaboradores conformes, em risco incluídos)");
    }

    /** "3 requests" in the asked language; French and Portuguese use the plural.* wording. */
    public static String count(String lang, long n, String key, String one, String many) { return n + " " + t(lang, "plural." + key, n == 1 ? one : many); }

    public static String t(String lang, String key, String en, Object... args) {
        String s = en;
        String[] tr = T.get(key);
        if (tr != null) { if ("fr".equals(lang)) s = tr[0]; else if ("pt".equals(lang)) s = tr[1]; }
        for (int i = 0; i < args.length; i++) s = s.replace("{" + i + "}", String.valueOf(args[i]));
        return s;
    }

    /** The English sentence is the key: {@link Phrases} holds the French and Portuguese. Placeholders are {0}, {1}... */
    public static String f(String lang, String en, Object... args) {
        String s = en;
        if ("fr".equals(lang) || "pt".equals(lang)) { String[] t = Phrases.P.get(en); if (t != null) s = t["fr".equals(lang) ? 0 : 1]; }
        for (int i = 0; i < args.length; i++) s = s.replace("{" + i + "}", String.valueOf(args[i]));
        return s;
    }
}
