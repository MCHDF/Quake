package moe.mchdf.quake.menu;

import moe.mchdf.quake.game.GameTeams;
import moe.mchdf.quake.game.PlayerStats;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

/**
 * 게임이 끝났을 때 채팅에 띄우는 결과 요약(사용자 시안). 참가자 모두 같은 내용을 받는다.
 *
 * <pre>
 * ======= ✦ MATCH RESULT ✦ =======
 *            RED 25 ⚔ 18 BLUE
 *
 * ▸ WINNER MVP
 *   Steve · 12 / 3 (K/D 4.0)
 * ▸ LOSER MVP
 *   Alex · 9 / 5 (K/D 1.8)
 * =================================
 * </pre>
 * 무승부면 두 MVP 줄을 「RED MVP」·「BLUE MVP」로 바꿔 팀 색으로 쓴다. 처치한 사람이 없는 팀은 「없음」이다.
 */
public final class MatchResultMessage {
    private static final String RULE = "=======";
    /** 채팅 기본 글꼴에서 맨 윗줄과 폭이 비슷하도록 맞춘 길이 */
    private static final String BOTTOM_RULE = "=".repeat(33);
    /** 점수 줄을 맨 윗줄 가운데쯤에 놓기 위한 들여쓰기 */
    private static final String SCORE_INDENT = " ".repeat(11);

    private MatchResultMessage() {
    }

    public static Component build(int redScore, int blueScore, PlayerStats redMvp, PlayerStats blueMvp) {
        int compare = Integer.compare(redScore, blueScore);
        Component first;
        Component second;
        if (compare == 0) {
            first = mvpBlock(Component.text("RED MVP", GameTeams.RED_COLOR), GameTeams.RED_COLOR, redMvp);
            second = mvpBlock(Component.text("BLUE MVP", GameTeams.BLUE_COLOR), GameTeams.BLUE_COLOR, blueMvp);
        } else {
            PlayerStats winner = compare > 0 ? redMvp : blueMvp;
            PlayerStats loser = compare > 0 ? blueMvp : redMvp;
            first = mvpBlock(Component.text("WINNER MVP", NamedTextColor.GOLD), NamedTextColor.GOLD, winner);
            second = mvpBlock(Component.text("LOSER MVP", NamedTextColor.AQUA), NamedTextColor.AQUA, loser);
        }
        return Component.textOfChildren(
                header(), Component.newline(),
                scores(redScore, blueScore), Component.newline(),
                Component.newline(),
                first, Component.newline(),
                second, Component.newline(),
                Component.text(BOTTOM_RULE, NamedTextColor.GOLD));
    }

    private static Component header() {
        return Component.textOfChildren(
                Component.text(RULE + " ", NamedTextColor.GRAY),
                Component.text("✦ ", NamedTextColor.YELLOW),
                Component.text("MATCH RESULT", NamedTextColor.YELLOW, TextDecoration.BOLD),
                Component.text(" ✦", NamedTextColor.YELLOW),
                Component.text(" " + RULE, NamedTextColor.GRAY));
    }

    private static Component scores(int redScore, int blueScore) {
        return Component.textOfChildren(
                Component.text(SCORE_INDENT),
                Component.text("RED ", GameTeams.RED_COLOR, TextDecoration.BOLD),
                Component.text(String.valueOf(redScore), NamedTextColor.WHITE, TextDecoration.BOLD),
                Component.text(" ⚔ ", NamedTextColor.GRAY),
                Component.text(String.valueOf(blueScore), NamedTextColor.WHITE, TextDecoration.BOLD),
                Component.text(" BLUE", GameTeams.BLUE_COLOR, TextDecoration.BOLD));
    }

    /** 「▸ 제목」 줄과 「  이름 · 킬 / 데스 (K/D)」 줄 */
    private static Component mvpBlock(Component label, TextColor arrowColor, PlayerStats mvp) {
        Component title = Component.textOfChildren(
                Component.text("▸ ", arrowColor), label.decoration(TextDecoration.BOLD, true));
        Component line = mvp == null
                ? Component.text("  없음", NamedTextColor.DARK_GRAY)
                : Component.textOfChildren(
                        Component.text("  "),
                        Component.text(mvp.name(), GameTeams.colorOf(mvp.team())),
                        Component.text(" · ", NamedTextColor.GRAY),
                        Component.text(mvp.kills() + " / " + mvp.deaths(), NamedTextColor.WHITE),
                        Component.text(" (K/D " + mvp.killDeathRatio() + ")", NamedTextColor.GRAY));
        return Component.textOfChildren(title, Component.newline(), line);
    }
}
