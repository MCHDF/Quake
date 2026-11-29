package moe.mchdf.quake.settings;

import java.util.Optional;

/**
 * 게임 중 레일건을 쥘 손. 오른손이면 레일건을 주 손(핫바)에, 왼손이면 보조 손에 쥔다.
 * 마인크래프트 옵션의 「주 손」이 오른쪽(기본)일 때 이름 그대로 보인다.
 */
public enum RailGunHand {
    RIGHT("right", "오른손"),
    LEFT("left", "왼손");

    private final String id;
    private final String label;

    RailGunHand(String id, String label) {
        this.id = id;
        this.label = label;
    }

    /** DB와 모드 패킷에 쓰는 값 */
    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public RailGunHand other() {
        return this == RIGHT ? LEFT : RIGHT;
    }

    static Optional<RailGunHand> fromId(String id) {
        for (RailGunHand hand : values()) {
            if (hand.id.equals(id)) {
                return Optional.of(hand);
            }
        }
        return Optional.empty();
    }
}
