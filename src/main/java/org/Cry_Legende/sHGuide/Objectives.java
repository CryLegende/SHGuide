package org.Cry_Legende.sHGuide;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Objectif du moment : premier objectif de la config dont toutes les conditions sont vraies. */
final class Objectives {

    private Objectives() {
    }

    /** Lieu de l'objectif : « monde x y z » et le nom écrit sur la flèche. */
    record Place(String target, String name) {
    }

    /** « text » : son nom ; « todo » : ce qu'il faut faire, vide si la config ne le dit pas ; « place » : où aller, null s'il n'a pas de lieu. */
    record Choice(String id, String text, String todo, List<String> lore, String click, String icon, Place place) {

        /** Pour le scoreboard : ce qu'il faut faire si cela tient en « max » caractères, sinon son nom. */
        String shortText(int max) {
            return !todo.isEmpty() && Texte.strip(todo).length() <= max ? todo : text;
        }
    }

    /** Jetons que le guide calcule lui-même : annonce, récompense, tâche presque finie, prochaine tâche. */
    static Map<String, String> tokens(List<Programme.TaskView> tasks, boolean rewardReady, Annonces.Active annonce,
                                      double nearRatio, String nearTemplate) {
        Map<String, String> t = new HashMap<>();
        t.put("annonce", yes(annonce != null));
        t.put("annonce_texte", annonce == null ? "" : annonce.text());
        t.put("annonce_clic", annonce == null ? "" : annonce.click());
        t.put("recompense_prete", yes(rewardReady));
        Programme.TaskView near = null;
        Programme.TaskView next = null;
        for (Programme.TaskView v : tasks) {
            if (v.done()) {
                continue;
            }
            if (next == null) {
                next = v;
            }
            if (near == null && v.goal() > 1 && v.ratio() >= nearRatio) {
                near = v;
            }
        }
        t.put("tache_proche", yes(near != null));
        t.put("tache_proche_texte", near == null ? "" : Tokens.apply(nearTemplate,
                Map.of("reste", Num.format(near.left()), "tache", near.text())));
        t.put("tache_proche_clic", near == null ? "" : near.def().click());
        t.put("tache_suivante", yes(next != null));
        t.put("tache_suivante_texte", next == null ? "" : next.text());
        t.put("tache_suivante_clic", next == null ? "" : next.def().click());
        return t;
    }

    static Choice pick(List<Settings.ObjectiveDef> defs, Map<String, String> tokens, Resolver r) {
        for (Settings.ObjectiveDef d : defs) {
            Resolver best = null;
            String bestKey = null;
            for (int i = d.loopFrom(); i <= d.loopTo(); i++) {
                String loopKey = d.loop() ? "i" : null;
                String loopValue = d.loop() ? Integer.toString(i) : null;
                Resolver withTokens = text -> r.resolve(Tokens.apply(text, tokens, loopKey, loopValue));
                if (!matches(d.conditions(), withTokens)) {
                    continue;
                }
                if (d.sort().isEmpty()) {
                    best = withTokens;
                    break;
                }
                String key = withTokens.resolve(d.sort());
                if (bestKey == null || key.compareTo(bestKey) < 0) {
                    bestKey = key;
                    best = withTokens;
                }
            }
            if (best != null) {
                return new Choice(d.id(), best.resolve(d.text()), todo(best.resolve(d.todo())),
                        d.lore().stream().map(best::resolve).toList(), best.resolve(d.click()).trim(), d.icon(), place(d, best));
            }
        }
        return null;
    }

    /** Le premier lieu de l'objectif dont toutes les conditions sont vraies. */
    private static Place place(Settings.ObjectiveDef d, Resolver r) {
        for (Settings.PlaceDef p : d.places()) {
            if (matches(p.conditions(), r)) {
                return new Place(r.resolve(p.target()).trim(), r.resolve(p.name()));
            }
        }
        return null;
    }

    private static boolean matches(List<String> conditions, Resolver r) {
        for (String cond : conditions) {
            if (!Condition.test(cond, r)) {
                return false;
            }
        }
        return true;
    }

    /** « / » est ce que QuestCreator répond quand il n'a rien à dire ; un placeholder resté écrit n'a pas été lu. */
    private static String todo(String text) {
        String t = text.trim();
        return t.equals("/") || t.indexOf('%') >= 0 ? "" : t;
    }

    private static String yes(boolean b) {
        return b ? "oui" : "non";
    }
}
