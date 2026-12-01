package moe.mchdf.quake.game;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PlayerStatsTest {
    private static PlayerStats stats(String name, int kills, int deaths, int headshots, long order) {
        return new PlayerStats(UUID.randomUUID(), name, "RED", kills, deaths, headshots, order);
    }

    private static String best(PlayerStats... candidates) {
        List<PlayerStats> list = new ArrayList<>(List.of(candidates));
        list.sort(PlayerStats.MVP_ORDER);
        return list.getFirst().name();
    }

    @Test
    void mostKillsWins() {
        assertEquals("a", best(stats("b", 3, 0, 3, 1), stats("a", 4, 9, 0, 2)));
    }

    @Test
    void tieOnKillsGoesToFewerDeathsThenHeadshotsThenWhoGotThereFirst() {
        assertEquals("a", best(stats("b", 4, 3, 4, 1), stats("a", 4, 2, 0, 9)));
        assertEquals("a", best(stats("b", 4, 2, 1, 1), stats("a", 4, 2, 2, 9)));
        assertEquals("a", best(stats("b", 4, 2, 2, 9), stats("a", 4, 2, 2, 5)));
    }

    @Test
    void killDeathRatioUsesOneDecimalAndTreatsZeroDeathsAsOne() {
        assertEquals("4.0", stats("a", 12, 3, 0, 1).killDeathRatio());
        assertEquals("1.8", stats("a", 9, 5, 0, 1).killDeathRatio());
        assertEquals("3.0", stats("a", 3, 0, 0, 1).killDeathRatio());
    }
}
