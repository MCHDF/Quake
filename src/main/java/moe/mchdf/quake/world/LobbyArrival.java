package moe.mchdf.quake.world;

import moe.mchdf.quake.menu.LobbyItems;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public final class LobbyArrival {
    private final LobbyWorldManager lobby;
    private final LobbyItems lobbyItems;

    public LobbyArrival(LobbyWorldManager lobby, LobbyItems lobbyItems) {
        this.lobby = lobby;
        this.lobbyItems = lobbyItems;
    }

    public void resetAndSend(Player player) {
        player.closeInventory();
        player.getInventory().clear();
        player.setItemOnCursor(null);
        player.getInventory().setHeldItemSlot(0);
        restoreVitals(player);
        lobbyItems.give(player);
        player.setGameMode(GameMode.ADVENTURE);

        Location spawn = lobby.spawn();
        if (spawn != null) {
            player.teleport(spawn);
        }
    }

    /**
     * 체력·허기는 이 게임에서 쓰지 않으므로 늘 가득 찬 상태로 맞추고, 불과 상태 효과를 지운다.
     * 최대 체력은 {@code Attribute.MAX_HEALTH}로도 읽을 수 있지만, 그 상수는 서버 레지스트리가 있어야 만들어져
     * 단위 테스트에서 쓸 수 없어 {@code getMaxHealth()}를 쓴다.
     */
    @SuppressWarnings("deprecation")
    static void restoreVitals(Player player) {
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(5.0F);
        player.setFireTicks(0);
        player.clearActivePotionEffects();
    }
}
