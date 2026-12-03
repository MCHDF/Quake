package moe.mchdf.quake.item;

import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** 관전자 핫바: 첫 칸은 관전할 플레이어 목록, 맨 끝 칸은 대기열 나가기. */
public final class SpectatorItems {
    public static final int TARGET_SLOT = 0;
    public static final int LEAVE_SLOT = 8;

    private SpectatorItems() {
    }

    public static void give(Player player) {
        player.getInventory().setItem(TARGET_SLOT, item(Material.COMPASS, QuakeItems.SPECTATE_TARGET,
                "플레이어 관전", NamedTextColor.GREEN, "우클릭하여 관전할 플레이어를 고릅니다."));
        player.getInventory().setItem(LEAVE_SLOT, item(Material.RED_BED, QuakeItems.SPECTATE_LEAVE,
                "대기열 나가기", NamedTextColor.RED, "우클릭하여 다음 게임 대기열에서 나가 로비로 돌아갑니다."));
        player.getInventory().setHeldItemSlot(TARGET_SLOT);
    }

    public static boolean isTarget(ItemStack item) {
        return QuakeItems.is(item, QuakeItems.SPECTATE_TARGET);
    }

    public static boolean isLeave(ItemStack item) {
        return QuakeItems.is(item, QuakeItems.SPECTATE_LEAVE);
    }

    private static ItemStack item(Material material, String id, String name, NamedTextColor color, String lore) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(Component.text(lore, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
            QuakeItems.setId(meta, id);
        });
        return item;
    }
}
