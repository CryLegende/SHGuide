package org.Cry_Legende.sHGuide;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Où s'arrêtent les nouveaux joueurs dans le tutoriel, pour le staff : calculé à la demande d'après l'état gardé par le guide
 * (premier jour, étapes faites, dernière venue).
 */
final class Newcomers {

    /** En dessous de ce temps joué (AFK non compté), le joueur est reparti presque aussitôt. */
    static final int BRIEF_SECONDS = 60;
    /** Pseudos gardés par étape, les plus récents. */
    private static final int NAMES = 5;

    private Newcomers() {
    }

    /** Un joueur, et s'il est connecté en ce moment (il n'est alors arrêté nulle part). */
    record Entry(PlayerState state, boolean online) {
    }

    /**
     * Une étape : « done » joueurs l'ont faite, « stopped » s'y sont arrêtés, dont « brief » partis en moins d'une minute et
     * « back » revenus un autre jour sans la finir ; « names » : les derniers arrêtés.
     */
    record Row(AccueilConfig.Step step, int number, int done, int stopped, int brief, int back, List<String> names) {
    }

    /**
     * « returned » : revenus un autre jour, parmi les « returnable » arrivés avant aujourd'hui ; « playing » : connectés, tutoriel
     * en cours ; « worst » : numéro de l'étape où le plus de joueurs se sont arrêtés, 0 si personne ne s'est arrêté ; « moved » :
     * ceux qui ont fait le premier geste (la touche du menu), parmi les « keyboards » qui en ont un, en « moveSeconds » secondes
     * de jeu pour la moitié d'entre eux ; « before » : venus avant que le guide mesure ce geste, comptés nulle part ailleurs (leur
     * tutoriel n'était pas celui-ci).
     */
    record Report(int days, int total, int finished, int playing, int returnable, int returned, List<Row> rows, int worst,
                  int keyboards, int moved, int moveSeconds, int before) {
    }

    /** « days » jours, aujourd'hui compris. */
    static LocalDate since(LocalDate today, int days) {
        return today.minusDays(Math.max(1, days) - 1L);
    }

    static Report of(Collection<Entry> players, AccueilConfig c, LocalDate today, int days) {
        LocalDate since = since(today, days);
        List<AccueilConfig.Step> steps = c.tutorial().steps();
        List<List<Entry>> stopped = new ArrayList<>();
        int[] done = new int[steps.size()];
        steps.forEach(s -> stopped.add(new ArrayList<>()));
        int total = 0;
        int finished = 0;
        int playing = 0;
        int returnable = 0;
        int returned = 0;
        int keyboards = 0;
        int before = 0;
        boolean measured = !c.tutorial().firstMove().isEmpty();
        List<Integer> moves = new ArrayList<>();
        for (Entry e : players) {
            PlayerState s = e.state();
            LocalDate first = s.firstDay == null ? null : LocalDate.parse(s.firstDay);
            if (first == null || first.isBefore(since) || first.isAfter(today)) {
                continue;
            }
            if (measured && s.tutoSeconds == 0 && s.firstMove == null) {
                before++;
                continue;
            }
            total++;
            if (measured && (s.name == null || !Touches.isBedrock(s.name))) {
                keyboards++;
                if (s.firstMove != null) {
                    moves.add(s.firstMove);
                }
            }
            if (first.isBefore(today)) {
                returnable++;
                returned += returned(s, first, c) ? 1 : 0;
            }
            int current = -1;
            for (int i = 0; i < steps.size(); i++) {
                if (s.tutoFinished || s.tutoDone.contains(steps.get(i).id())) {
                    done[i]++;
                } else if (current < 0) {
                    current = i;
                }
            }
            if (current < 0) {
                finished++;
            } else if (e.online()) {
                playing++;
            } else {
                stopped.get(current).add(e);
            }
        }
        List<Row> rows = new ArrayList<>();
        int worst = 0;
        int most = 0;
        boolean timed = c.stay().minutes() > 0 && !c.stay().commands().isEmpty();
        for (int i = 0; i < steps.size(); i++) {
            List<Entry> here = stopped.get(i);
            here.sort(Comparator.comparing((Entry e) -> String.valueOf(e.state().lastSeen)).reversed()
                    .thenComparing(e -> String.valueOf(e.state().name), String.CASE_INSENSITIVE_ORDER));
            int brief = timed ? (int) here.stream().filter(e -> e.state().staySeconds < BRIEF_SECONDS && !e.state().welcome.contains("rester")).count() : 0;
            int back = (int) here.stream().filter(e -> returned(e.state(), LocalDate.parse(e.state().firstDay), c)).count();
            rows.add(new Row(steps.get(i), i + 1, done[i], here.size(), brief, back,
                    here.stream().limit(NAMES).map(e -> e.state().name).toList()));
            if (here.size() > most) {
                most = here.size();
                worst = i + 1;
            }
        }
        moves.sort(null);
        return new Report(Math.max(1, days), total, finished, playing, returnable, returned, List.copyOf(rows), worst,
                keyboards, moves.size(), moves.isEmpty() ? 0 : moves.get(moves.size() / 2), before);
    }

    /**
     * Revenu un autre jour. Une première visite qui passe minuit change aussi la dernière venue : tant que le cadeau du
     * lendemain, donné à une connexion d'un autre jour, n'est pas là, il faut deux jours d'écart.
     */
    static boolean returned(PlayerState s, LocalDate first, AccueilConfig c) {
        if (s.welcome.contains("demain")) {
            return true;
        }
        int gap = c.tomorrow().commands().isEmpty() ? 1 : 2;
        return s.lastSeen != null && ChronoUnit.DAYS.between(first, LocalDate.parse(s.lastSeen)) >= gap;
    }

    static int percent(int part, int total) {
        return total == 0 ? 0 : (int) Math.round(100.0 * part / total);
    }
}
