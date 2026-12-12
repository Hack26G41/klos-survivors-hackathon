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
        m("course.info", "« {0} » : {1}, {2} h, {3}. Parcours d'approbation : {4}.", "«{0}»: {1}, {2} h, {3}. Percurso de aprovação: {4}.");
        m("course.status.requested", "Vous l'avez déjà demandée ({0}).", "Já o pediu ({0}).");
        m("course.status.completed", "Vous l'avez déjà terminée.", "Já o concluiu.");
        m("course.status.none", "Vous ne l'avez ni demandée ni terminée.", "Ainda não o pediu nem concluiu.");
        m("path.free", "gratuit : manager puis Formation", "gratuito: gestor e depois Formação");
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
}
