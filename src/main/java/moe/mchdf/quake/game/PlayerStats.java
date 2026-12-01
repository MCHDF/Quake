package moe.mchdf.quake.game;

import java.util.Comparator;
import java.util.Locale;
import java.util.UUID;

/**
 * 한 판에서 한 플레이어의 기록. {@code killOrder}는 마지막 처치가 이번 게임 전체에서 몇 번째 처치였는지이며
 * (작을수록 지금 처치 수에 먼저 도달), MVP 동점을 가를 때만 쓴다.
 */
public record PlayerStats(UUID id, String name, String team, int kills, int deaths, int headshots, long killOrder) {
    /**
     * MVP 순서: 처치가 많은 순 → 데스가 적은 순 → 헤드샷이 많은 순 → 그 처치 수에 먼저 도달한 순.
     * 마지막 기준은 처치가 1 이상인 사람끼리는 겹치지 않으므로 늘 한 명이 정해진다.
     */
    public static final Comparator<PlayerStats> MVP_ORDER = Comparator
            .comparingInt(PlayerStats::kills).reversed()
            .thenComparingInt(PlayerStats::deaths)
            .thenComparing(Comparator.comparingInt(PlayerStats::headshots).reversed())
            .thenComparingLong(PlayerStats::killOrder);

    /** 처치 ÷ 데스를 소수 첫째 자리까지. 데스가 0이면 처치 수 그대로(1로 나눈 값) */
    public String killDeathRatio() {
        return String.format(Locale.ROOT, "%.1f", kills / (double) Math.max(1, deaths));
    }
}
