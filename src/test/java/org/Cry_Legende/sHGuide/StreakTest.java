package org.Cry_Legende.sHGuide;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StreakTest {

    private static final Set<Integer> STEPS = Set.of(7, 14, 21, 30);

    private static LocalDate d(String s) {
        return LocalDate.parse(s);
    }

    @Test
    void consecutiveDaysGrow() {
        PlayerState s = PlayerState.fresh("Bot");
        assertEquals(1, Streak.onComplete(s, d("2026-11-23"), 30, STEPS));
        assertEquals(2, Streak.onComplete(s, d("2026-11-24"), 30, STEPS));
        assertEquals(2, s.best);
    }

    @Test
    void sameDayTwiceCountsOnce() {
        PlayerState s = PlayerState.fresh("Bot");
        Streak.onComplete(s, d("2026-11-23"), 30, STEPS);
        assertEquals(1, Streak.onComplete(s, d("2026-11-23"), 30, STEPS));
        assertEquals(1, s.pending.size());
    }

    @Test
    void oneMissedDayUsesTheJoker() {
        PlayerState s = PlayerState.fresh("Bot");
        Streak.onComplete(s, d("2026-11-23"), 30, STEPS);
        assertEquals(2, Streak.onComplete(s, d("2026-11-25"), 30, STEPS));
        assertTrue(s.jokerWeeks.contains(Streak.week(d("2026-11-24"))));
        assertFalse(Streak.jokerAvailable(s, d("2026-11-25")));
    }

    @Test
    void jokerIsSpokenForByAnUncoveredMissedDay() {
        PlayerState s = PlayerState.fresh("Bot");
        Streak.onComplete(s, d("2026-11-23"), 30, STEPS);
        // mardi 24 raté : mercredi 25, le joker de la semaine couvre déjà ce jour
        assertFalse(Streak.jokerAvailable(s, d("2026-11-25")));
        assertTrue(Streak.jokerAvailable(s, d("2026-11-24")));
    }

    @Test
    void secondMissedDaySameWeekResets() {
        PlayerState s = PlayerState.fresh("Bot");
        Streak.onComplete(s, d("2026-11-23"), 30, STEPS);
        Streak.onComplete(s, d("2026-11-25"), 30, STEPS);
        assertEquals(1, Streak.onComplete(s, d("2026-11-27"), 30, STEPS));
    }

    @Test
    void twoMissedDaysInTwoWeeksSurvive() {
        PlayerState s = PlayerState.fresh("Bot");
        Streak.onComplete(s, d("2026-11-28"), 30, STEPS);
        // dimanche 29 (semaine 48) et lundi 30 (semaine 49) ratés : un joker par semaine
        assertEquals(2, Streak.onComplete(s, d("2026-12-01"), 30, STEPS));
    }

    @Test
    void displayDropsToZeroWhenBroken() {
        PlayerState s = PlayerState.fresh("Bot");
        Streak.onComplete(s, d("2026-11-23"), 30, STEPS);
        assertEquals(1, Streak.display(s, d("2026-11-24")));
        assertEquals(1, Streak.display(s, d("2026-11-25")));
        assertEquals(0, Streak.display(s, d("2026-11-26")));
    }

    @Test
    void cycleStepsGiveKeys() {
        PlayerState s = PlayerState.fresh("Bot");
        LocalDate day = d("2026-11-01");
        for (int i = 0; i < 37; i++) {
            Streak.onComplete(s, day.plusDays(i), 30, STEPS);
        }
        assertEquals(37, s.streak);
        assertEquals(37, s.pending.stream().filter("jour"::equals).count());
        assertEquals(List.of("palier:7", "palier:14", "palier:21", "palier:30", "palier:7"),
                s.pending.stream().filter(p -> p.startsWith("palier:")).toList());
    }

    @Test
    void recordBeatenOnlyAboveAnOldRecordOfFiveDays() {
        PlayerState s = PlayerState.fresh("Bot");
        s.best = 5;
        s.streak = 5;
        s.lastComplete = "2026-11-23";
        Streak.onComplete(s, d("2026-11-24"), 30, STEPS);
        assertEquals(5, s.recordBefore);
        assertEquals(6, s.best);
        assertTrue(Streak.recordBattu(s, 5));
        assertFalse(Streak.recordBattu(s, 6));
    }

    @Test
    void firstDaysNeverAnnounceARecord() {
        PlayerState s = PlayerState.fresh("Bot");
        Streak.onComplete(s, d("2026-11-23"), 30, STEPS);
        Streak.onComplete(s, d("2026-11-24"), 30, STEPS);
        assertEquals(1, s.recordBefore);
        assertFalse(Streak.recordBattu(s, 5));
        assertTrue(Streak.recordBattu(s, 0));
    }

    @Test
    void reachingTheOldRecordAgainIsNotARecord() {
        PlayerState s = PlayerState.fresh("Bot");
        s.best = 12;
        s.streak = 11;
        s.lastComplete = "2026-11-23";
        // 12e jour d'une nouvelle série : égale le record de 12, ne le bat pas
        Streak.onComplete(s, d("2026-11-24"), 30, STEPS);
        assertEquals(12, s.streak);
        assertEquals(12, s.recordBefore);
        assertFalse(Streak.recordBattu(s, 5));
        // le 13e jour le bat
        Streak.onComplete(s, d("2026-11-25"), 30, STEPS);
        assertTrue(Streak.recordBattu(s, 5));
    }

    @Test
    void aBrokenStreakBelowTheRecordIsNotARecord() {
        PlayerState s = PlayerState.fresh("Bot");
        s.best = 20;
        s.streak = 20;
        s.lastComplete = "2026-11-10";
        Streak.onComplete(s, d("2026-11-24"), 30, STEPS);
        assertEquals(1, s.streak);
        assertFalse(Streak.recordBattu(s, 5));
    }

    @Test
    void sameDayTwiceKeepsTheRecordBefore() {
        PlayerState s = PlayerState.fresh("Bot");
        s.best = 8;
        s.streak = 8;
        s.lastComplete = "2026-11-23";
        Streak.onComplete(s, d("2026-11-24"), 30, STEPS);
        Streak.onComplete(s, d("2026-11-24"), 30, STEPS);
        assertEquals(8, s.recordBefore);
        assertTrue(Streak.recordBattu(s, 5));
    }
}
