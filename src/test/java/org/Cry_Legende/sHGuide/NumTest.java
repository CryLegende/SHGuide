package org.Cry_Legende.sHGuide;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.OptionalDouble;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NumTest {

    @Test
    void parsesPlainAndFormatted() {
        assertEquals(12273.0, Num.parse("12 273").getAsDouble());
        assertEquals(12273.0, Num.parse("12 273").getAsDouble());
        assertEquals(5.0, Num.parse("5.0").getAsDouble());
        assertEquals(2.5, Num.parse("2,5").getAsDouble());
        assertEquals(-3.0, Num.parse(" -3 ").getAsDouble());
    }

    @Test
    void rejectsNonNumbers() {
        assertTrue(Num.parse("%questcreator_allcompletions%").isEmpty());
        assertTrue(Num.parse("Chargement...").isEmpty());
        assertTrue(Num.parse("").isEmpty());
        assertTrue(Num.parse(null).isEmpty());
        assertTrue(Num.parse("NaN").isEmpty());
        assertTrue(Num.parse("Infinity").isEmpty());
        assertTrue(Num.parse("-Infinity").isEmpty());
    }

    /** L'ancien Num.parse, qui laissait Double.parseDouble lever l'exception : le contrôle d'avant n'a rien changé au résultat. */
    private static OptionalDouble reference(String text) {
        if (text == null) {
            return OptionalDouble.empty();
        }
        String t = text.replace(" ", "").replace(" ", "").replace(" ", "").replace(',', '.').trim();
        if (t.isEmpty()) {
            return OptionalDouble.empty();
        }
        try {
            double d = Double.parseDouble(t);
            return Double.isFinite(d) ? OptionalDouble.of(d) : OptionalDouble.empty();
        } catch (NumberFormatException e) {
            return OptionalDouble.empty();
        }
    }

    @Test
    void sameAnswerAsParseDoubleOnAnyText() {
        String alphabet = "0123456789.,-+eExXpPdDfFaAbBcC /NIn_t%  	";
        Random random = new Random(26);
        for (int n = 0; n < 200_000; n++) {
            StringBuilder b = new StringBuilder();
            for (int len = random.nextInt(9); len > 0; len--) {
                b.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            String text = b.toString();
            assertEquals(reference(text), Num.parse(text), "« " + text + " »");
        }
        for (String text : new String[]{"oui", "non", "p01_03", "Terminé", "12/600", "/", "-", "+", ".", "1e3", "0x1p3", "12d", "5f", "-.5", "+7"}) {
            assertEquals(reference(text), Num.parse(text), text);
        }
    }

    @Test
    void formatsWithSpaces() {
        assertEquals("1 000", Num.format(1000));
        assertEquals("74", Num.format(74.0));
        assertEquals("6 000", Num.format(6000.4));
    }

    @Test
    void replacesTokens() {
        assertEquals("Pêcher 120 poissons", Tokens.apply("Pêcher {objectif} poissons", Map.of("objectif", "120")));
        assertEquals("{inconnu} reste", Tokens.apply("{inconnu} reste", Map.of()));
    }

    @Test
    void tokensAreReplacedInOnePass() {
        Map<String, String> tokens = Map.of("a", "{b}", "b", "B", "joueur", "Cry");
        assertEquals("{b} B Cry", Tokens.apply("{a} {b} {joueur}", tokens));
        assertEquals("{{b}", Tokens.apply("{{b}", Map.of("x", "1")));
        assertEquals("{B}", Tokens.apply("{{b}}", Map.of("b", "B")));
        assertEquals("ouvert { sans fin", Tokens.apply("ouvert { sans fin", tokens));
        assertEquals("{}", Tokens.apply("{}", tokens));
        assertEquals("", Tokens.apply(null, tokens));
        assertEquals("rien", Tokens.apply("rien", tokens));
    }

    @Test
    void anExtraTokenComesFirst() {
        Map<String, String> tokens = Map.of("i", "tard", "n", "2");
        assertEquals("1 2", Tokens.apply("{i} {n}", tokens, "i", "1"));
        assertEquals("tard 2 {x}", Tokens.apply("{i} {n} {x}", tokens, null, null));
        assertEquals("{i}", Tokens.apply("{i}", Map.of(), null, "ignoré"));
    }
}
