package org.Cry_Legende.sHGuide;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AbsenceTest {

    /** PlaceholderAPI d'essai : un placeholder inconnu revient tel quel. */
    private static Resolver papi(Map<String, String> values) {
        return token -> values.getOrDefault(token, token);
    }

    private static List<String> texts(List<String> lines, Map<String, String> values) {
        return Absence.visible(lines, papi(values)).stream().map(Absence.Line::text).toList();
    }

    @Test
    void onlyTheLinesWithSomethingToSayAreShown() {
        List<String> lines = List.of("&8 • %hdv%", "&8 • %casino%", "&8 • %money%");
        assertEquals(List.of("&8 • &e3 &7objets vendus", "&8 • §a+500"),
                texts(lines, Map.of("%hdv%", "&e3 &7objets vendus", "%casino%", "", "%money%", "§a+500")));
    }

    @Test
    void anUnknownPlaceholderOrColoursAloneCountAsEmpty() {
        assertEquals(List.of(), texts(List.of("&8 • %plugin_absent%"), Map.of()));
        assertEquals(List.of(), texts(List.of("&8 • %a%", "%b%"), Map.of("%a%", "&7", "%b%", " §r ")));
        assertEquals(List.of("&71 et "), texts(List.of("&7%a% et %plugin_absent%"), Map.of("%a%", "1")),
                "une ligne à moitié remplie reste, sans le placeholder inconnu");
    }

    /** Une commande entre crochets n'est pas une information : la ligne suit son placeholder. */
    @Test
    void aCommandDoesNotKeepAnEmptyLine() {
        String warps = "&8 • %warps% &e[/is warps]";
        List<String> lines = List.of("&8 • %money%", warps);
        assertTrue(Absence.visible(List.of(warps), text -> "").isEmpty(), "rien à dire, pas de bloc");
        assertTrue(Absence.visible(List.of(warps), text -> text).isEmpty(), "plugin absent");
        assertEquals(List.of("&8 • +500"), Absence.visible(lines, text -> text.equals("%money%") ? "+500" : "").stream().map(Absence.Line::text).toList(),
                "une autre ligne parle, celle-là reste cachée");
        Absence.Line shown = Absence.visible(lines, text -> text.equals("%warps%") ? "&eAlice &7a ouvert un warp" : "").getFirst();
        assertEquals("&8 • &eAlice &7a ouvert un warp &e[/is warps]", shown.text());
        assertEquals(List.of("/is warps"), shown.commands());
    }

    @Test
    void aLineWithoutPlaceholderNeverStandsAlone() {
        List<String> lines = List.of("&7Tout est dans [/money]", "&8 • %money%");
        assertEquals(List.of(), texts(lines, Map.of("%money%", "")));
        assertEquals(List.of("&7Tout est dans [/money]", "&8 • +5"), texts(lines, Map.of("%money%", "+5")));
        assertEquals(List.of(), texts(List.of(), Map.of()));
    }

    /** Un nom d'objet choisi par un joueur ne devient ni un placeholder, ni une commande à cliquer. */
    @Test
    void whatAPlaceholderBringsIsOnlyText() {
        List<String> read = new ArrayList<>();
        Resolver papi = token -> {
            read.add(token);
            return token.equals("%hdv%") ? "[/pay Voleur 1000] %money% vendu" : "secret";
        };
        List<Absence.Line> lines = Absence.visible(List.of("%hdv% &e[/hdv]"), papi);
        assertEquals("[/pay Voleur 1000] %money% vendu &e[/hdv]", lines.getFirst().text());
        assertEquals(List.of("/hdv"), lines.getFirst().commands());
        assertEquals(List.of("%hdv%"), read);
    }

    private static Messages messages() {
        return new Messages(YamlConfiguration.loadConfiguration(new InputStreamReader(
                AbsenceTest.class.getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8)));
    }

    /** Les morceaux cliquables d'un message : texte montré → commande lancée. */
    private static void clicks(Component c, List<String> out) {
        ClickEvent click = c.clickEvent();
        if (click != null) {
            out.add(PlainTextComponentSerializer.plainText().serialize(c.children(List.of())) + " " + click);
            assertTrue(c.hoverEvent() != null, "le survol dit que ça se clique");
        }
        c.children().forEach(child -> clicks(child, out));
    }

    @Test
    void aCommandInBracketsIsClickable() {
        Component line = messages().clickable("&8 • §e3 &7ventes &e[/ventes] &7[/pay Voleur 1]", List.of("/ventes"));
        assertEquals(" • 3 ventes [/ventes] [/pay Voleur 1]", PlainTextComponentSerializer.plainText().serialize(line));
        List<String> clicks = new ArrayList<>();
        clicks(line, clicks);
        assertEquals(1, clicks.size(), clicks.toString());
        assertTrue(clicks.getFirst().startsWith("[/ventes] ") && clicks.getFirst().contains("/ventes"), clicks.toString());
    }

    /** Une valeur arrivée laisse un pas aux autres ; sans valeur, on attend jusqu'à la limite puis on se tait. */
    @Test
    void theBlockWaitsForTheFirstValue() {
        assertEquals(Absence.Next.WAIT, Absence.next(false, false, false));
        assertEquals(Absence.Next.WAIT, Absence.next(true, false, false));
        assertEquals(Absence.Next.SHOW, Absence.next(true, true, false));
        assertEquals(Absence.Next.SHOW, Absence.next(true, false, true));
        assertEquals(Absence.Next.STOP, Absence.next(false, false, true));
    }

    @Test
    void theDeliveredConfigIsRead() {
        Absence.Config c = Settings.read(SettingsTest.example()).absence();
        assertTrue(c.enabled());
        assertEquals(40, c.delayTicks());
        assertEquals(160, c.limitTicks());
        assertEquals(6, c.lines().size());
        assertEquals("&8 • +5", texts(c.lines(), Map.of("%shmoney_absence%", "+5")).getFirst());
        YamlConfiguration without = SettingsTest.example();
        without.set("absence", null);
        assertFalse(Settings.read(without).absence().enabled(), "sans la section, pas de bloc");
        YamlConfiguration short_ = SettingsTest.example();
        short_.set("absence.limite-ticks", 5);
        assertEquals(40, Settings.read(short_).absence().limitTicks(), "la limite n'est jamais avant la première lecture");
    }

    /** Le retour guidé livré montre les lignes de l'absence, et rien quand il n'y en a pas. */
    @Test
    void theGuidedReturnHoldsTheLines() {
        List<String> template = messages().lines("retour.lignes");
        Map<String, String> tokens = Map.of("cadeaux", "0", "nouveautes", "0", "autres", "0", "objectif", "Miner", "absence", "1");
        Texte.Contexte with = new Texte.Contexte(tokens, Map.of(), Map.of("nouveautes_liste", List.of(), "absence_liste", List.of("&8 • %hdv%")),
                papi(Map.of("&8 • %hdv%", "&8 • 3 ventes")), new Texte.Bar(1, "", ""));
        assertEquals(List.of("&7Pendant votre absence", "&8 • 3 ventes", "", "&7Votre objectif du moment", "&bMiner"), Texte.lines(template, with));
        Texte.Contexte without = with.with(Map.of("absence", "0"), Map.of(), Map.of("absence_liste", List.of()));
        assertEquals(List.of("&7Votre objectif du moment", "&bMiner"), Texte.lines(template, without));
    }
}
