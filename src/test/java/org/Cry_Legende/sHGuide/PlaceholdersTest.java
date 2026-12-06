package org.Cry_Legende.sHGuide;

import org.bukkit.Statistic;
import org.junit.jupiter.api.Test;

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
    void aTextWithoutPercentIsReturnedAsIs() {
        assertEquals("guide recompenses", Placeholders.resolve(null, "guide recompenses"));
    }
}
