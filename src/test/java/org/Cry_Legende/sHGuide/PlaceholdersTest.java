package org.Cry_Legende.sHGuide;

import org.bukkit.Material;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class PlaceholdersTest {

    @Test
    void theFourTotalsAreRecognisedWhateverTheCase() {
        assertSame(Statistic.MINE_BLOCK, Placeholders.total("%statistic_mine_block%"));
        assertSame(Statistic.MINE_BLOCK, Placeholders.total("%Statistic_Mine_Block%"));
        assertSame(Statistic.USE_ITEM, Placeholders.total("%statistic_use_item%"));
        assertSame(Statistic.BREAK_ITEM, Placeholders.total("%statistic_break_item%"));
        assertSame(Statistic.CRAFT_ITEM, Placeholders.total("%statistic_craft_item%"));
    }

    @Test
    void anythingElseStaysForPlaceholderApi() {
        assertNull(Placeholders.total("%statistic_mine_block:WHEAT%"));
        assertNull(Placeholders.total("%statistic_mob_kills%"));
        assertNull(Placeholders.total("%statistic_fish_caught%"));
        assertNull(Placeholders.total("%statistic_mine_block%%statistic_mine_block%"));
        assertNull(Placeholders.total("a %statistic_mine_block%"));
        assertNull(Placeholders.total("%shguide_serie%"));
        assertNull(Placeholders.total(""));
    }

    @Test
    void uneVariableEnPanneLaisseSonTexte() {
        Logger.getLogger("SHGuide").setLevel(Level.OFF);
        assertEquals("Niveau 12", Placeholders.guarded("Niveau %metier%", t -> t.replace("%metier%", "12")));
        assertEquals("Niveau %metier%", Placeholders.guarded("Niveau %metier%", t -> {
            throw new IllegalStateException("plugin d'à côté en panne");
        }));
    }

    /** Joueur d'essai : chaque statistique de type vaut « each », et compte combien de fois elle est lue. */
    private static Player player(UUID id, AtomicBoolean online, AtomicInteger each, AtomicInteger reads) {
        return (Player) Proxy.newProxyInstance(PlaceholdersTest.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, m, args) ->
                switch (m.getName()) {
                    case "getUniqueId" -> id;
                    case "isOnline" -> online.get();
                    case "getStatistic" -> {
                        reads.incrementAndGet();
                        yield each.get();
                    }
                    default -> throw new UnsupportedOperationException(m.getName());
                });
    }

    /** Les types comptés se cherchent dans les registres du serveur : ici, deux types donnés d'avance. */
    @SuppressWarnings("unchecked")
    private static void countTwoTypes(Statistic... stats) throws ReflectiveOperationException {
        Field counted = Placeholders.class.getDeclaredField("COUNTED");
        counted.setAccessible(true);
        for (Statistic s : stats) {
            ((Map<Statistic, Material[]>) counted.get(null)).put(s, new Material[]{Material.STONE, Material.DIRT});
        }
    }

    @Test
    void aTotalIsKeptAMomentThenForgottenWhenThePlayerLeaves() throws ReflectiveOperationException {
        countTwoTypes(Statistic.BREAK_ITEM, Statistic.CRAFT_ITEM);
        AtomicInteger each = new AtomicInteger(5);
        AtomicInteger reads = new AtomicInteger();
        AtomicBoolean online = new AtomicBoolean(true);
        UUID id = UUID.randomUUID();
        Player p = player(id, online, each, reads);
        Placeholders.keepTotals(60);
        try {
            assertEquals("10", Placeholders.resolve(p, "%statistic_break_item%"));
            each.set(7);
            reads.set(0);
            assertEquals("10", Placeholders.resolve(p, "%statistic_break_item%"));
            assertEquals(0, reads.get(), "le total gardé ne relit aucune statistique");
            assertEquals("14", Placeholders.resolve(p, "%statistic_craft_item%"), "chaque statistique a le sien");
            assertEquals("14", Placeholders.resolve(player(UUID.randomUUID(), online, each, reads), "%statistic_break_item%"), "chaque joueur aussi");

            Placeholders.forget(id);
            assertEquals("14", Placeholders.resolve(p, "%statistic_break_item%"), "départ : tout est relu au retour");

            Placeholders.forget(id);
            online.set(false);
            assertEquals("14", Placeholders.resolve(p, "%statistic_break_item%"));
            each.set(8);
            assertEquals("16", Placeholders.resolve(p, "%statistic_break_item%"), "un joueur parti n'est plus gardé");

            online.set(true);
            Placeholders.keepTotals(0);
            assertEquals("16", Placeholders.resolve(p, "%statistic_break_item%"));
            each.set(9);
            assertEquals("18", Placeholders.resolve(p, "%statistic_break_item%"), "0 : refait à chaque lecture");
        } finally {
            Placeholders.keepTotals(0);
        }
    }

    @Test
    void aTextWithoutPercentIsReturnedAsIs() {
        assertEquals("guide recompenses", Placeholders.resolve(null, "guide recompenses"));
    }
}
