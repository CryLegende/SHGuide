package org.Cry_Legende.sHGuide;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.KeybindComponent;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Étapes du tutoriel : titre, relances, étape passée ; touches du joueur dans les textes. */
class AccueilEtapesTest {

    private static AccueilConfig read(String steps) {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.loadFromString("rester:\n  minutes: 10\n  des-l-etape: jake\n  barre-pendant-tutoriel: false\ntutoriel:\n  etapes:\n" + steps);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return AccueilConfig.read(yaml);
    }

    @Test
    void lesOptionsDUneEtape() {
        AccueilConfig c = read("""
                    menu:
                      texte: "Ouvrez votre menu (touche {touche:key.swapOffhand})"
                      titre: "&aAppuyez sur {touche:key.swapOffhand}"
                      fait-si: ["%f% == oui"]
                      passe-si: ["%bedrock% == oui"]
                      relances: ["40 [console] ouvre {joueur}", "15 titre", "25 barre &7Touche {touche:key.swapOffhand}"]
                """);
        AccueilConfig.Step st = c.tutorial().steps().getFirst();
        assertEquals(List.of(15, 25, 40), st.nudges().stream().map(AccueilConfig.Relance::seconds).toList());
        assertEquals("titre", st.nudges().getFirst().action());
        assertEquals(1, st.skipIf().size());
        assertEquals("jake", c.stay().fromStep());
        assertFalse(c.stay().barInTutorial());
    }

    @Test
    void leLieuDUneEtape() {
        AccueilConfig c = read("""
                    arbre:
                      fait-si: ["%f% == oui"]
                      sous-titre: "devant vous"
                      ici-si: ["%ile% == Yes"]
                      sous-titre-ailleurs: "retournez-y"
                  heure: 6000
                """);
        AccueilConfig.Step st = c.tutorial().steps().getFirst();
        assertEquals("retournez-y", st.subtitleAway());
        assertTrue(Condition.test(st.hereIf().getFirst(), text -> text.replace("%ile%", "Yes")));
        assertFalse(Condition.test(st.hereIf().getFirst(), text -> text.replace("%ile%", "No")));
        assertEquals(6000, c.tutorial().time());
    }

    @Test
    void uneRelanceMalEcriteEstNommee() {
        String faulty = "    menu:\n      fait-si: [\"a == b\"]\n      relances: [\"titre\"]\n";
        assertTrue(assertThrows(IllegalArgumentException.class, () -> read(faulty)).getMessage().contains("menu.relances"));
    }

    @Test
    void unJoueurBedrockNaPasDeClavier() {
        assertTrue(Touches.isBedrock(".Steve"));
        assertFalse(Touches.isBedrock("Steve"));
        assertEquals("&f&e/menu&f, puis &aVendre", Touches.bedrock("&ftouche &e{touche:key.swapOffhand}&f, puis &aVendre"));
        assertEquals("Le menu (/menu)", Touches.bedrock("Le menu ({touche:key.swapOffhand})"));
        assertFalse(contains(Messages.chat("rien")));
    }

    @Test
    void leTutorielSArretePourUnHabitue() {
        AccueilConfig c = read("""
                    arbre:
                      fait-si: ["%f% == oui"]
                  tant-que: ["%heures% < 5"]
                """);
        assertEquals(List.of("%heures% < 5"), c.tutorial().whileIf());
        PlayerState s = new PlayerState();
        s.firstDay = "2026-12-24";
        assertTrue(Accueil.tutorialActive(s, c));
        s.tutoOver = true;
        assertFalse(Accueil.tutorialActive(s, c));
        // jamais enregistré : la condition est relue à chaque connexion
        assertFalse(GuideStore.toJson(s).contains("tutoOver"));
    }

    @Test
    void uneVariableIllisibleNeFermePasLeTutorielDuPremierJour() {
        List<String> tantQue = List.of("%heures% < 5");
        assertFalse(Accueil.over(tantQue, text -> text.replace("%heures%", "2"), false));
        assertTrue(Accueil.over(tantQue, text -> text.replace("%heures%", "7"), true));
        // le plugin du temps de jeu charge encore ce joueur, ou n'est plus là : la variable reste écrite telle quelle
        assertFalse(Accueil.over(tantQue, text -> text, true));
        assertTrue(Accueil.over(tantQue, text -> text, false));
    }

    @Test
    void leCadeauDeBienvenueNeCompteQueLesPremiersJours() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("rester.minutes", 10);
        yaml.set("rester.commandes", List.of("[console] cadeau {joueur}"));
        yaml.set("demain.jours", 3);
        AccueilConfig c = AccueilConfig.read(yaml);
        java.time.LocalDate day = java.time.LocalDate.of(2026, 12, 24);
        PlayerState s = new PlayerState();
        assertFalse(Accueil.stayActive(s, c, day));
        s.firstDay = "2026-12-24";
        assertTrue(Accueil.stayActive(s, c, day));
        assertTrue(Accueil.stayActive(s, c, day.plusDays(3)));
        assertFalse(Accueil.stayActive(s, c, day.plusDays(4)));
        assertFalse(Accueil.stayActive(s, c, day.minusDays(1)));
        s.welcome.add("rester");
        assertFalse(Accueil.stayActive(s, c, day));
    }

    @Test
    void leCompteurDeLaBarre() {
        AccueilConfig c = read("""
                    generateur:
                      fait-si: ["%f% == oui"]
                      progres: "%p%"
                      sur: 16
                      compteur: true
                      pause-apres: 8
                  titre-attente-ticks: 8
                  premier-geste: ["%touche% == oui"]
                """);
        AccueilConfig.Step st = c.tutorial().steps().getFirst();
        assertTrue(st.counted());
        assertEquals(8, st.pause());
        assertEquals(8, c.tutorial().titleDelay());
        assertEquals(List.of("%touche% == oui"), c.tutorial().firstMove());
        assertEquals(7, EtapeProgres.count(st, EtapeProgres.raw(st, text -> "7").getAsDouble()));
        assertEquals(16, EtapeProgres.count(st, EtapeProgres.raw(st, text -> "40").getAsDouble()));
    }

    @Test
    void laToucheDuJoueur() {
        assertEquals("Touche F ici", Touches.plain("Touche {touche:key.swapOffhand} ici"));
        assertEquals("key.inconnue", Touches.plain("{touche:key.inconnue}"));
        assertTrue(contains(Messages.chat("&aAppuyez sur &e{touche:key.swapOffhand}&a !")));
        assertFalse(contains(Messages.chat("&aRien ici")));
    }

    private static boolean contains(Component component) {
        return component instanceof KeybindComponent || component.children().stream().anyMatch(AccueilEtapesTest::contains);
    }
}
