package org.Cry_Legende.sHGuide;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NewcomersTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-23");

    private static AccueilConfig config() {
        YamlConfiguration c = new YamlConfiguration();
        for (String id : List.of("arbre", "generateur", "vendre")) {
            c.set("tutoriel.etapes." + id + ".texte", "Étape " + id);
            c.set("tutoriel.etapes." + id + ".fait-si", List.of("a == b"));
        }
        c.set("rester.minutes", 10);
        c.set("rester.commandes", List.of("say rester"));
        c.set("demain.jours", 3);
        c.set("demain.commandes", List.of("say demain"));
        return AccueilConfig.read(c);
    }

    private static Newcomers.Entry player(String name, String first, String last, int seconds, boolean online, String... done) {
        PlayerState s = PlayerState.fresh(name);
        s.firstDay = first;
        s.lastSeen = last;
        s.staySeconds = seconds;
        s.tutoDone.addAll(List.of(done));
        return new Newcomers.Entry(s, online);
    }

    @Test
    void countsWhereTheyStop() {
        List<Newcomers.Entry> all = new ArrayList<>();
        all.add(player("Ancien", null, "2026-12-23", 0, true));
        all.add(player("Vieux", "2026-12-16", "2026-12-16", 300, false));
        all.add(player("Limite", "2026-12-17", "2026-12-17", 20, false));
        all.add(player("Rapide", "2026-12-20", "2026-12-20", 5, false));
        all.add(player("Tenace", "2026-12-20", "2026-12-23", 600, false));
        all.add(player("Mineur", "2026-12-21", "2026-12-21", 400, false, "arbre"));
        all.add(player("Present", "2026-12-23", "2026-12-23", 90, true, "arbre", "generateur"));
        Newcomers.Entry fini = player("Fini", "2026-12-22", "2026-12-22", 600, false, "arbre", "generateur", "vendre");
        all.add(fini);
        Newcomers.Report r = Newcomers.of(all, config(), TODAY, 7);

        assertEquals(6, r.total(), "les anciens joueurs et ceux arrivés avant la semaine ne comptent pas");
        assertEquals(1, r.finished());
        assertEquals(1, r.playing(), "un joueur connecté n'est arrêté nulle part");
        assertEquals(5, r.returnable());
        assertEquals(1, r.returned());
        assertEquals(1, r.worst());

        Newcomers.Row arbre = r.rows().get(0);
        assertEquals(3, arbre.stopped());
        assertEquals(3, arbre.done());
        assertEquals(2, arbre.brief());
        assertEquals(1, arbre.back());
        assertEquals(List.of("Tenace", "Rapide", "Limite"), arbre.names(), "les plus récents d'abord");
        assertEquals(1, r.rows().get(1).stopped());
        assertEquals(0, r.rows().get(2).stopped());
        assertEquals(r.total(), r.finished() + r.playing() + r.rows().stream().mapToInt(Newcomers.Row::stopped).sum(), "chacun est compté une fois");
    }

    @Test
    void aFirstVisitPastMidnightIsNotAReturn() {
        AccueilConfig c = config();
        PlayerState s = player("Nuit", "2026-12-20", "2026-12-21", 600, false).state();
        assertFalse(Newcomers.returned(s, LocalDate.parse("2026-12-20"), c));
        s.welcome.add("demain");
        assertTrue(Newcomers.returned(s, LocalDate.parse("2026-12-20"), c));
        s.welcome.clear();
        s.lastSeen = "2026-12-22";
        assertTrue(Newcomers.returned(s, LocalDate.parse("2026-12-20"), c));
        s.lastSeen = null;
        assertFalse(Newcomers.returned(s, LocalDate.parse("2026-12-20"), c));
    }

    @Test
    void whoPressedTheMenuKey() {
        List<Newcomers.Entry> all = new ArrayList<>();
        int[] seconds = {12, 40, 200};
        for (int i = 0; i < seconds.length; i++) {
            Newcomers.Entry e = player("Touche" + i, "2026-12-22", "2026-12-22", 0, false);
            e.state().tutoSeconds = seconds[i];
            e.state().firstMove = seconds[i];
            all.add(e);
        }
        Newcomers.Entry never = player("Jamais", "2026-12-22", "2026-12-22", 0, false);
        never.state().tutoSeconds = 300;
        all.add(never);
        // sans clavier, ou venu avant que le guide le mesure : ni pour ni contre
        Newcomers.Entry bedrock = player(".Steve", "2026-12-22", "2026-12-22", 0, false);
        bedrock.state().tutoSeconds = 300;
        all.add(bedrock);
        all.add(player("Avant", "2026-12-22", "2026-12-22", 0, false));
        YamlConfiguration measured = new YamlConfiguration();
        measured.set("tutoriel.etapes.menu.fait-si", List.of("a == b"));
        measured.set("tutoriel.premier-geste", List.of("a == b"));
        Newcomers.Report r = Newcomers.of(all, AccueilConfig.read(measured), TODAY, 7);
        assertEquals(4, r.keyboards());
        assertEquals(3, r.moved());
        assertEquals(40, r.moveSeconds());
    }

    @Test
    void thoseFromBeforeTheMeasureDoNotCount() {
        YamlConfiguration c = new YamlConfiguration();
        c.set("tutoriel.etapes.menu.fait-si", List.of("a == b"));
        c.set("tutoriel.premier-geste", List.of("a == b"));
        List<Newcomers.Entry> all = new ArrayList<>();
        // l'ancien tutoriel : ni secondes ni geste, et pas la nouvelle étape
        all.add(player("Avant", "2026-12-22", "2026-12-22", 900, false, "arbre", "generateur"));
        Newcomers.Entry stopped = player("Parti", "2026-12-23", "2026-12-23", 30, false);
        stopped.state().tutoSeconds = 30;
        all.add(stopped);
        Newcomers.Entry done = player("Fait", "2026-12-23", "2026-12-23", 90, false, "menu");
        done.state().tutoSeconds = 9;
        done.state().firstMove = 9;
        all.add(done);
        Newcomers.Report r = Newcomers.of(all, AccueilConfig.read(c), TODAY, 7);
        assertEquals(2, r.total());
        assertEquals(1, r.before());
        assertEquals(1, r.rows().get(0).stopped());
        assertEquals(2, r.keyboards());
        assertEquals(1, r.moved());
    }

    @Test
    void emptyWeek() {
        Newcomers.Report r = Newcomers.of(List.of(), config(), TODAY, 7);
        assertEquals(0, r.total());
        assertEquals(0, r.worst());
        assertEquals(3, r.rows().size());
        assertEquals(0, Newcomers.percent(3, 0));
        assertEquals(39, Newcomers.percent(17, 44));
        assertEquals(LocalDate.parse("2026-12-17"), Newcomers.since(TODAY, 7));
    }

    @Test
    void stepsAreCentered() {
        assertEquals(List.of(11, 12, 13, 14, 15, 20, 21, 23, 24), NewcomersView.slots(9));
        assertEquals(List.of(13), NewcomersView.slots(1));
        assertEquals(15, NewcomersView.slots(40).size());
        for (int n = 1; n <= 15; n++) {
            assertTrue(NewcomersView.slots(n).stream().allMatch(s -> s > 9 && s < 35 && s % 9 > 1 && s % 9 < 7), "dans le cadre, " + n);
        }
    }
}
