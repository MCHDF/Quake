package moe.mchdf.quake.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import moe.mchdf.quake.game.PlayerStats;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class MatchResultMessageTest {
    private static final PlayerStats STEVE = new PlayerStats(UUID.randomUUID(), "Steve", "RED", 12, 3, 2, 30);
    private static final PlayerStats ALEX = new PlayerStats(UUID.randomUUID(), "Alex", "BLUE", 9, 5, 0, 41);

    private static String plain(int red, int blue, PlayerStats redMvp, PlayerStats blueMvp) {
        return PlainTextComponentSerializer.plainText().serialize(MatchResultMessage.build(red, blue, redMvp, blueMvp));
    }

    @Test
    void winnerAndLoserMvpFollowTheScore() {
        assertEquals("""
                ======= ✦ MATCH RESULT ✦ =======
                           RED 25 ⚔ 18 BLUE

                ▸ WINNER MVP
                  Steve · 12 / 3 (K/D 4.0)
                ▸ LOSER MVP
                  Alex · 9 / 5 (K/D 1.8)
                =================================""", plain(25, 18, STEVE, ALEX));

        String blueWins = plain(10, 25, STEVE, ALEX);
        assertTrue(blueWins.contains("WINNER MVP\n  Alex"));
        assertTrue(blueWins.contains("LOSER MVP\n  Steve"));
    }

    @Test
    void drawUsesTeamLabelsAndTeamWithoutKillsShowsNone() {
        String draw = plain(5, 5, STEVE, null);
        assertTrue(draw.contains("▸ RED MVP\n  Steve"));
        assertTrue(draw.contains("▸ BLUE MVP\n  없음"));
    }
}
