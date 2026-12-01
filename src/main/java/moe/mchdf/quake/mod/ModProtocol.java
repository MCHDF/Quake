package moe.mchdf.quake.mod;

/**
 * 클라이언트 모드와 함께 쓰는 프로토콜 정보입니다.
 * 모드의 {@code moe.mchdf.quake.network.QuakeProtocol}과 값이 같아야 합니다.
 */
public final class ModProtocol {
    /** 패킷 형식이 바뀌면 모드와 함께 올립니다. */
    public static final int VERSION = 7;

    /** 핸드셰이크 채널. 클라 → 서버: int 모드 버전 / 서버 → 클라: int 서버 버전, boolean 수락 여부. */
    public static final String HANDSHAKE_CHANNEL = "quake:handshake";

    /**
     * 사이드바 채널. 서버 → 클라: 제목, 강조색, 줄 목록(구분선·글자·값·막대). 형식은 {@link ModSidebar#encode}를 봅니다.
     * 문자열은 VarInt 바이트 길이 + UTF-8(마인크래프트 {@code STRING_UTF8}), 글자는 텍스트 컴포넌트 JSON입니다.
     */
    public static final String SIDEBAR_CHANNEL = "quake:sidebar";

    /** 명중 채널. 서버 → 클라(쏜 사람): byte 맞은 부위(0 몸통, 1 머리). 형식은 {@link ModHitMarker#encode}를 봅니다. */
    public static final String HIT_CHANNEL = "quake:hit";

    /** 설정 화면 열기 채널. 서버 → 클라: 내용 없음. 받으면 모드 전용 설정 화면을 엽니다. */
    public static final String OPEN_SETTINGS_CHANNEL = "quake:open_settings";

    /**
     * 플레이어 설정 채널. 서버 → 클라: 저장된 설정 전체. 클라 → 서버: 바꾼 항목 하나.
     * 형식은 {@link ModPlayerSettings}를 봅니다. 값은 서버 DB에 저장하고 모드는 보여 주고 바꾸기만 합니다.
     */
    public static final String PLAYER_SETTINGS_CHANNEL = "quake:player_settings";

    /** 처치 채널. 서버 → 클라(게임 참가자): 쏜 사람과 맞은 사람의 UUID·이름·팀 색, 맞은 부위. 형식은 {@link ModKillFeed#encode}를 봅니다. */
    public static final String KILL_CHANNEL = "quake:kill";

    /**
     * 킬캠 채널. 서버 → 클라(처치당한 사람): 처치한 사람의 UUID·이름, 거리, 킬·데스 수, 킬캠 길이.
     * 형식은 {@link ModKillCam#encode}를 봅니다. 모드는 핫바 위에 처치한 사람 카드를 그립니다.
     */
    public static final String KILL_CAM_CHANNEL = "quake:kill_cam";

    private ModProtocol() {
    }
}
