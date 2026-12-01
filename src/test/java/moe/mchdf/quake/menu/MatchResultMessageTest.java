package moe.mchdf.quake.menu;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import moe.mchdf.quake.game.PlayerStats;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class MatchResultMessageTest {
    private static final PlayerStats STEVE = new PlayerStats(UUID.randomUUID(), "Steve", "RED", 12, 3, 2, 30);
    private static final PlayerStats ALEX = new PlayerStats(UUID.randomUUID(), "Alex", "BLUE", 9, 5, 0, 41);

    private static String[] lines(int red, int blue, PlayerStats redMvp, PlayerStats blueMvp) {
        return PlainTextComponentSerializer.plainText()
                .serialize(MatchResultMessage.build(red, blue, redMvp, blueMvp)).split("\n", -1);
    }

    @Test
    void showsOnlyTheWinnerMvpCentered() {
        String[] lines = lines(25, 18, STEVE, ALEX);

        assertEquals("=======  ✦  M A T C H   R E S U L T  ✦  =======", lines[0]);
        assertEquals("", lines[1]);
        assertEquals("RED   25    ⚔    18   BLUE", lines[2].strip());
        assertEquals("", lines[3]);
        assertEquals("★   WINNER  MVP   ★", lines[4].strip());
        assertEquals("Steve    ·    12 / 3    ·    K/D 4.0", lines[5].strip());
        assertEquals("", lines[6]);
        assertTrue(lines[7].matches("=+"));
        assertEquals(8, lines.length);
        assertFalse(String.join("\n", lines).contains("Alex"));
        // 가운데 정렬: 짧은 줄일수록 앞 띄어쓰기가 많다.
        assertTrue(indent(lines[4]) > indent(lines[5]));
        assertTrue(indent(lines[2]) > 0);
    }

    @Test
    void blueWinShowsBlueMvp() {
        String[] lines = lines(10, 25, STEVE, ALEX);
        assertTrue(lines[5].strip().startsWith("Alex"));
    }

    @Test
    void drawShowsNoMvpAndMissingWinnerMvpSaysSo() {
        String[] draw = lines(5, 5, STEVE, ALEX);
        assertEquals("D R A W", draw[4].strip());
        assertFalse(String.join("\n", draw).contains("MVP"));

        assertEquals("MVP 없음", lines(5, 3, null, ALEX)[5].strip());
    }

    @Test
    void ruleMatchesHeaderWidth() {
        int header = MatchResultMessage.width("=======  ✦  ", false)
                + MatchResultMessage.width("M A T C H   R E S U L T", true)
                + MatchResultMessage.width("  ✦  =======", false);
        int rule = MatchResultMessage.width(MatchResultMessage.rule(header), false);
        assertTrue(Math.abs(rule - header) <= 3);
    }

    private static int indent(String line) {
        return line.length() - line.stripLeading().length();
    }
}
