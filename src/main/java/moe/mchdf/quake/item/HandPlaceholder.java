package moe.mchdf.quake.item;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * 보이지 않는 자리 채움 아이템. 레일건을 왼손(보조 손)에 쥘 때 비어 있는 주 손 칸에 둔다.
 *
 * <p>바닐라 1인칭 화면은 주 손이 비어 있으면 맨손 팔을 그리지만, 보조 손이 비어 있으면 아무것도 그리지 않는다.
 * 그래서 레일건만 보조 손에 쥐면 반대쪽에 맨팔이 보인다. 주 손에 이 아이템을 두면 팔 대신 이 아이템을 그리는데,
 * 아이템 모델을 바닐라에 들어 있는 빈 모델({@code minecraft:air})로 바꿔 두어 화면에는 아무것도 보이지 않는다.
 * 리소스팩 없이 바닐라·모드 사용자 모두에게 같다. 툴팁과 이름도 숨겨 핫바에서는 빈 칸처럼 보인다.
 */
public final class HandPlaceholder {
    /** 우클릭해도 아무 동작이 없는 아이템이라야 클라이언트가 보조 손 레일건으로 넘어가 발사한다. */
    static final Material MATERIAL = Material.PAPER;
    static final NamespacedKey EMPTY_MODEL = NamespacedKey.minecraft("air");

    private HandPlaceholder() {
    }

    public static ItemStack create() {
        ItemStack item = new ItemStack(MATERIAL);
        item.editMeta(meta -> {
            meta.setItemModel(EMPTY_MODEL);
            meta.setHideTooltip(true);
            meta.itemName(Component.empty());
            QuakeItems.setId(meta, QuakeItems.HAND_PLACEHOLDER);
        });
        return item;
    }

    public static boolean is(ItemStack item) {
        return QuakeItems.is(item, QuakeItems.HAND_PLACEHOLDER);
    }

    /** 인벤토리(보조 손 포함)에서 자리 채움 아이템을 모두 치운다. */
    public static void removeFromInventory(Player player) {
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getSize(); i++) {
            if (is(inventory.getItem(i))) {
                inventory.clear(i);
            }
        }
    }
}
