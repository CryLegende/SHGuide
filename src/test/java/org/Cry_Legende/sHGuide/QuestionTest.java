package org.Cry_Legende.sHGuide;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuestionTest {

    private static Question.Config with(String command) {
        YamlConfiguration c = SettingsTest.example();
        c.set("question.commande", command);
        return Settings.read(c).question();
    }

    @Test
    void theExampleTakesNoQuestion() {
        Question.Config q = Settings.read(SettingsTest.example()).question();
        assertTrue(q.command().isEmpty());
        assertEquals(200, q.max());
        YamlConfiguration without = SettingsTest.example();
        without.set("question", null);
        assertTrue(Settings.read(without).question().command().isEmpty());
    }

    @Test
    void theQuestionIsOneCleanLine() {
        assertEquals("comment agrandir mon île ?", Question.clean("  comment\nagrandir \t mon§a île ?  ".replace("§a", "§ "), 200));
        assertEquals("abc", Question.clean("abc def", 4));
        assertEquals("", Question.clean(" \n ", 200));
        assertEquals("", Question.clean(null, 200));
    }

    @Test
    void theCommandCarriesTheQuestion() {
        Question.Config q = with("demander {question}");
        assertEquals("demander où est la box ?", q.commandFor("Steve", " où est la box ? "));
        assertEquals("", q.commandFor("Steve", "   "));
        // le pseudo est remplacé avant : une question qui écrit {joueur} reste telle quelle
        assertEquals("aide Steve qui est {joueur} ?", with("aide {joueur} {question}").commandFor("Steve", "qui est {joueur} ?"));
    }

    @Test
    void thePlayerNeverChoosesTheCommand() {
        for (String bad : List.of("{question}", "[console] {question}", "demander", "/{question}", "{joueur} {question}")) {
            assertThrows(IllegalArgumentException.class, () -> with(bad), bad);
        }
        assertEquals("[console] aide Steve oui", with("[console] aide {joueur} {question}").commandFor("Steve", "oui"));
    }

    @Test
    void conditionsAreChecked() {
        YamlConfiguration c = SettingsTest.example();
        c.set("question.si", List.of("%x% oui"));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> Settings.read(c)).getMessage().startsWith("question.si"));
    }

    @Test
    void theClickIsKnown() {
        assertEquals(Action.Type.QUESTION, Action.parse("[question]").type());
    }
}
