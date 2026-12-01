package moe.mchdf.quake.menu;

import java.util.ArrayList;
import java.util.List;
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
 * =======  ✦  M A T C H   R E S U L T  ✦  =======
 *
 *             RED   5    ⚔    2   BLUE
 *
 *               ★   WINNER  MVP   ★
 *           MCHDF    ·    5 / 2    ·    K/D 2.5
 *
 * ===============================================
 * </pre>
 * 맨 윗줄 아래의 줄들은 기본 채팅 글꼴의 글자 폭({@link #width})으로 계산해 맨 윗줄 가운데에 놓는다.
 * 무승부면 MVP 대신 「DRAW」를 쓰고, 이긴 팀 MVP가 게임 중에 나가 없으면 「MVP 없음」을 쓴다.
 */
public final class MatchResultMessage {
    private static final String RULE = "=======";
    private static final int SPACE = 4;

    private MatchResultMessage() {
    }

    /** 한 줄을 이루는 조각. 폭 계산 때문에 글자와 굵기를 함께 들고 있는다. */
    private record Part(String text, TextColor color, boolean bold) {
        Component component() {
            return Component.text(text, color).decoration(TextDecoration.BOLD, bold);
        }
    }

    public static Component build(int redScore, int blueScore, PlayerStats redMvp, PlayerStats blueMvp) {
        List<Part> header = List.of(
                new Part(RULE + "  ", NamedTextColor.GRAY, false),
                new Part("✦  ", NamedTextColor.YELLOW, false),
                new Part("M A T C H   R E S U L T", NamedTextColor.YELLOW, true),
                new Part("  ✦", NamedTextColor.YELLOW, false),
                new Part("  " + RULE, NamedTextColor.GRAY, false));
        int lineWidth = width(header);

        List<List<Part>> lines = new ArrayList<>();
        lines.add(header);
        lines.add(List.of());
        lines.add(centered(lineWidth, List.of(
                new Part("RED   ", GameTeams.RED_COLOR, true),
                new Part(String.valueOf(redScore), NamedTextColor.WHITE, true),
                new Part("    ⚔    ", NamedTextColor.GRAY, false),
                new Part(String.valueOf(blueScore), NamedTextColor.WHITE, true),
                new Part("   BLUE", GameTeams.BLUE_COLOR, true))));
        lines.add(List.of());
        int compare = Integer.compare(redScore, blueScore);
        if (compare == 0) {
            lines.add(centered(lineWidth, List.of(new Part("D R A W", NamedTextColor.GOLD, true))));
        } else {
            lines.add(centered(lineWidth, List.of(
                    new Part("★   ", NamedTextColor.GOLD, false),
                    new Part("WINNER  MVP", NamedTextColor.GOLD, true),
                    new Part("   ★", NamedTextColor.GOLD, false))));
            lines.add(centered(lineWidth, mvpLine(compare > 0 ? redMvp : blueMvp)));
        }
        lines.add(List.of());
        lines.add(List.of(new Part(rule(lineWidth), NamedTextColor.GOLD, false)));

        List<Component> rendered = new ArrayList<>();
        for (List<Part> line : lines) {
            rendered.add(Component.textOfChildren(line.stream().map(Part::component).toArray(Component[]::new)));
        }
        return Component.join(net.kyori.adventure.text.JoinConfiguration.newlines(), rendered);
    }

    private static List<Part> mvpLine(PlayerStats mvp) {
        if (mvp == null) {
            return List.of(new Part("MVP 없음", NamedTextColor.DARK_GRAY, false));
        }
        return List.of(
                new Part(mvp.name(), GameTeams.colorOf(mvp.team()), true),
                new Part("    ·    ", NamedTextColor.GRAY, false),
                new Part(mvp.kills() + " / " + mvp.deaths(), NamedTextColor.WHITE, false),
                new Part("    ·    ", NamedTextColor.GRAY, false),
                new Part("K/D " + mvp.killDeathRatio(), NamedTextColor.GRAY, false));
    }

    /** {@code parts} 앞에 띄어쓰기를 넣어 폭 {@code lineWidth}인 줄의 가운데에 오게 한다. */
    private static List<Part> centered(int lineWidth, List<Part> parts) {
        int spaces = Math.max(0, Math.round((lineWidth - width(parts)) / 2f / SPACE));
        List<Part> result = new ArrayList<>();
        result.add(new Part(" ".repeat(spaces), NamedTextColor.WHITE, false));
        result.addAll(parts);
        return result;
    }

    /** 폭이 {@code lineWidth}에 가장 가까운 「=」 줄 */
    static String rule(int lineWidth) {
        return "=".repeat(Math.max(1, Math.round(lineWidth / (float) width("=", false))));
    }

    private static int width(List<Part> parts) {
        int total = 0;
        for (Part part : parts) {
            total += width(part.text(), part.bold());
        }
        return total;
    }

    /**
     * 기본 채팅 글꼴에서 {@code text}가 차지하는 폭(GUI 픽셀, 글자 사이 1픽셀 포함). 굵게면 글자마다 1픽셀 넓다.
     * 기본 글꼴(ascii.png)에 없는 기호·한글은 유니폰트 글자로 그려져 대략 9픽셀로 본다.
     */
    static int width(String text, boolean bold) {
        int total = 0;
        for (int i = 0; i < text.length(); i++) {
            total += charWidth(text.charAt(i)) + (bold ? 1 : 0);
        }
        return total;
    }

    private static int charWidth(char c) {
        if (c > '~') {
            return 9;
        }
        return switch (c) {
            case '!', '\'', ',', '.', ':', ';', '|', 'i' -> 2;
            case '`', 'l' -> 3;
            case ' ', 'I', 't', '[', ']' -> 4;
            case '"', '(', ')', '*', '<', '>', 'f', 'k', '{', '}' -> 5;
            case '@', '~' -> 7;
            default -> 6;
        };
    }
}
