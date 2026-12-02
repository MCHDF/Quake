package moe.mchdf.quake.game;

import java.time.Duration;
import java.util.Locale;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.entity.Player;

/** 보스바, 카운트다운 효과음, 결과 타이틀을 담당한다. 게임 이벤트를 구독해 화면만 갱신한다. */
final class GameDisplay implements GameListener {
    private static final Title.Times RESULT_TIMES =
            Title.Times.times(Duration.ZERO, Duration.ofSeconds(3), Duration.ofMillis(500));
    private final BossBar bar = BossBar.bossBar(Component.empty(), 0,
            BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);

    @Override
    public void onGameEvent(GameEvent event) {
        switch (event) {
            case GameEvent.PlayerShown e -> show(e.player());
            case GameEvent.PlayerHidden e -> hide(e.player());
            case GameEvent.Waiting e -> {
                if (e.world() == null) {
                    noWorld();
                } else {
                    rotating(e.world().displayName(), e.participantCount(), e.world().minPlayers(),
                            e.world().maxPlayers(), e.remainingSeconds());
                }
            }
            case GameEvent.Countdown e ->
                    countdown(e.worldName(), e.remainingSeconds(), e.totalSeconds());
            case GameEvent.Running e ->
                    running(e.remainingSeconds(), e.totalSeconds(), e.redScore(), e.blueScore(), e.targetScore());
            case GameEvent.GameFinished e -> {
                // 팀이 없으면 관전자다. 관전자에게는 이긴 팀을 보여 준다.
                if (!e.cancelled()) {
                    showResult(e.player(), e.team(), e.redScore(), e.blueScore(), winnerMvp(e));
                }
            }
            default -> {
                // 채팅 알림 등 보스바와 관계없는 이벤트
            }
        }
    }

    void show(Player player) {
        player.showBossBar(bar);
    }

    void hide(Player player) {
        player.hideBossBar(bar);
    }

    void rotating(String worldName, int count, int minimum, int maximum, int remaining) {
        bar.name(boldExceptBars(worldName + " | 참여 " + count + "명 (최소 " + minimum
                + ", 최대 " + maximum + ") | 다음 월드까지 " + remaining + "초", null));
        bar.progress(Math.min(1.0f, count / (float) minimum));
        bar.color(BossBar.Color.GREEN);
    }

    void noWorld() {
        bar.name(boldExceptBars("준비된 게임 월드를 기다리고 있습니다.", null));
        bar.progress(0);
        bar.color(BossBar.Color.GREEN);
    }

    void countdown(String worldName, int remaining, int total) {
        bar.name(boldExceptBars(worldName + " | 게임을 시작합니다! | 시작까지 " + remaining + "초", null));
        bar.progress(remaining / (float) total);
        bar.color(remaining <= 10 ? BossBar.Color.RED : BossBar.Color.YELLOW);
        // 카운트다운 소리는 플레이어별 음량을 따르도록 CountdownSound가 재생한다.
    }

    void running(int remaining, int total, int redScore, int blueScore, int targetScore) {
        String time = String.format(Locale.ROOT, "%02d:%02d", remaining / 60, remaining % 60);
        bar.name(Component.textOfChildren(
                teamScores(redScore, blueScore, true),
                boldExceptBars("  |  목표 " + targetScore + "점  |  " + time, NamedTextColor.WHITE)));
        bar.progress(remaining / (float) total);
        bar.color(leadingColor(redScore, blueScore));
    }

    /** 이긴 팀의 MVP. 무승부거나 이긴 팀에 처치한 사람이 없으면 {@code null} */
    private static PlayerStats winnerMvp(GameEvent.GameFinished e) {
        int compare = Integer.compare(e.redScore(), e.blueScore());
        return compare > 0 ? e.redMvp() : compare < 0 ? e.blueMvp() : null;
    }

    /** 승패 타이틀. 부제목에 최종 점수와, 이긴 팀 MVP가 있으면 그 이름(팀 색)을 붙인다. 두 팀 모두 같은 부제목을 본다. */
    void showResult(Player player, String team, int redScore, int blueScore, PlayerStats winnerMvp) {
        Component result = team == null ? spectatorResult(redScore, blueScore) : teamResult(team, redScore, blueScore);
        Component subtitle = Component.text("최종 점수  |  ").append(teamScores(redScore, blueScore, false));
        if (winnerMvp != null) {
            subtitle = Component.textOfChildren(subtitle,
                    Component.text("   ·   MVP ", NamedTextColor.GOLD),
                    Component.text(winnerMvp.name(), GameTeams.colorOf(winnerMvp.team())));
        }
        player.showTitle(Title.title(result, subtitle, RESULT_TIMES));
    }

    private static Component teamResult(String team, int redScore, int blueScore) {
        int teamScore = team.equals("RED") ? redScore : blueScore;
        int opponentScore = team.equals("RED") ? blueScore : redScore;
        return switch (Integer.compare(teamScore, opponentScore)) {
            case 1 -> Component.text("승리", NamedTextColor.GREEN, TextDecoration.BOLD);
            case -1 -> Component.text("패배", NamedTextColor.RED, TextDecoration.BOLD);
            default -> Component.text("무승부", NamedTextColor.GOLD, TextDecoration.BOLD);
        };
    }

    /** 관전자용: 「RED 승리」처럼 이긴 팀을 팀 색으로 */
    private static Component spectatorResult(int redScore, int blueScore) {
        int compare = Integer.compare(redScore, blueScore);
        if (compare == 0) {
            return Component.text("무승부", NamedTextColor.GOLD, TextDecoration.BOLD);
        }
        String winner = compare > 0 ? "RED" : "BLUE";
        return Component.text(winner + " 승리", GameTeams.colorOf(winner), TextDecoration.BOLD);
    }

    /** 앞서는 팀의 색으로 보스바를 칠하고, 동점이면 중립색(흰색)으로 둔다. */
    private static BossBar.Color leadingColor(int redScore, int blueScore) {
        return switch (Integer.compare(redScore, blueScore)) {
            case 1 -> BossBar.Color.RED;
            case -1 -> BossBar.Color.BLUE; // 보스바 막대에는 하늘색이 없어 가장 가까운 파랑 사용
            default -> BossBar.Color.WHITE;
        };
    }

    // 각 조각을 형제로 나열해, 앞 조각의 색이 뒤 조각으로 상속되지 않도록 한다.
    private Component teamScores(int redScore, int blueScore, boolean bold) {
        return Component.textOfChildren(
                Component.text("RED " + redScore, GameTeams.RED_COLOR).decoration(TextDecoration.BOLD, bold),
                Component.text("  |  ", NamedTextColor.WHITE),
                Component.text("BLUE " + blueScore, GameTeams.BLUE_COLOR).decoration(TextDecoration.BOLD, bold));
    }

    /** 문자열을 "|" 기준으로 나눠, 구분자 "|"만 빼고 나머지 조각을 굵게 표시한다. */
    private static Component boldExceptBars(String text, TextColor color) {
        TextComponent.Builder builder = Component.text();
        String[] parts = text.split("\\|", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                builder.append(Component.text("|", color));
            }
            if (!parts[i].isEmpty()) {
                builder.append(Component.text(parts[i], color, TextDecoration.BOLD));
            }
        }
        return builder.build();
    }
}
