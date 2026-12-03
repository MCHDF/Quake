package moe.mchdf.quake.game;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import moe.mchdf.quake.world.GameWorld;
import moe.mchdf.quake.world.GameWorldInfo;
import moe.mchdf.quake.world.LobbyArrival;
import org.bukkit.Location;
import org.bukkit.World;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import moe.mchdf.quake.scoreboard.PlayerBoards;
import moe.mchdf.quake.item.HandPlaceholder;
import moe.mchdf.quake.item.RailGunItem;
import moe.mchdf.quake.menu.LobbyItems;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

public final class GameSession {
    private static final int ROTATION_WAIT_SECONDS = 30;
    private static final float WALK_SPEED_MULTIPLIER = 2.0F;
    private static final double SPECTATOR_HEIGHT = 8.0D;
    private static final float SPECTATOR_PITCH = 45.0F;
    private final LobbyItems lobbyItems;
    private final GameWorld worlds;
    private final LobbyArrival lobbyArrival;
    private GameWorldInfo currentWorld;
    private final WorldRotation worldRotation = new WorldRotation();
    private int waitingRemaining;
    /** 게임 종료까지 이 시간(초) 이하로 남으면 새로 관전을 시작하지 않는다. */
    static final int SPECTATE_CUTOFF_SECONDS = 10;
    private int gameRemaining;
    private final Map<UUID, Location> returnLocations = new HashMap<>();
    private final Map<UUID, Float> previousWalkSpeeds = new HashMap<>();
    // During a game, this set contains only the players who joined before it started.
    private final Set<UUID> participants = new LinkedHashSet<>();
    private final Set<UUID> nextGameQueue = new LinkedHashSet<>();
    private final GameTeams gameTeams;
    private final List<GameListener> listeners = new ArrayList<>();
    private final DoubleJump doubleJump = new DoubleJump();
    private final KillCam killCam;
    private final Spectators spectators;
    private final GameTimer timer;
    private final GameSettings settings;
    private GameState state = GameState.WAITING;
    private Predicate<Player> autoRejoin = player -> true;
    private Consumer<Player> equipRailGun = player -> {
        RailGunItem.removeFromInventory(player);
        player.getInventory().addItem(RailGunItem.create());
    };

    public GameSession(JavaPlugin plugin, LobbyItems lobbyItems, GameWorld worlds, LobbyArrival lobbyArrival,
                       PlayerBoards boards) {
        this.lobbyArrival = lobbyArrival;
        gameTeams = new GameTeams(boards);
        spectators = new Spectators(plugin);
        this.worlds = worlds;
        this.lobbyItems = lobbyItems;
        timer = new GameTimer(plugin);
        killCam = new KillCam(plugin, this::respawn);
        settings = new GameSettings(plugin);
        listeners.add(new GameDisplay());
        rotateWorld();
    }

    /** 게임이 끝났을 때 다음 게임에 자동으로 다시 참여시킬 플레이어인지 (개인 설정). 기본은 모두 참여 */
    public void setAutoRejoin(Predicate<Player> autoRejoin) {
        this.autoRejoin = autoRejoin;
    }

    /** 게임이 시작될 때 참가자에게 레일건을 쥐여 주는 방법 (개인 설정의 손). 기본은 인벤토리에 넣기 */
    public void setRailGunEquipper(Consumer<Player> equipRailGun) {
        this.equipRailGun = equipRailGun;
    }

    /** 게임 이벤트 구독자 등록 (채팅 알림, 모드 패킷 전송 등) */
    public void addListener(GameListener listener) {
        listeners.add(listener);
    }

    private void publish(GameEvent event) {
        for (GameListener listener : listeners) {
            listener.onGameEvent(event);
        }
    }

    public GameState getState() {
        return state;
    }

    public boolean isRunning() {
        return state == GameState.RUNNING;
    }

    public boolean contains(Player player) {
        return participants.contains(player.getUniqueId());
    }

    public boolean isQueued(Player player) {
        return nextGameQueue.contains(player.getUniqueId());
    }

    /** 진행 중인 게임의 참가자인지 */
    public boolean isPlaying(Player player) {
        return isRunning() && contains(player);
    }

    /** 이 플레이어 기준의 상태 스냅샷. 참여 메뉴와 모드 화면이 같은 데이터를 쓰도록 한다. */
    public LobbyStatus lobbyStatus(Player player) {
        LobbyStatus.Participation participation;
        if (contains(player)) {
            participation = isRunning() ? LobbyStatus.Participation.PLAYING : LobbyStatus.Participation.WAITING;
        } else if (isQueued(player)) {
            participation = LobbyStatus.Participation.QUEUED;
        } else {
            participation = LobbyStatus.Participation.NONE;
        }
        return new LobbyStatus(state, participation, hasReadyWorlds(), currentWorldSummary(), participants.size());
    }

    private LobbyStatus.WorldSummary currentWorldSummary() {
        return currentWorld == null ? null
                : new LobbyStatus.WorldSummary(currentWorld.displayName(),
                        currentWorld.minPlayers(), currentWorld.maxPlayers());
    }

    public boolean hasReadyWorlds() {
        return !worlds.readyWorlds().isEmpty();
    }

    /** 참여를 처리하고 결과를 돌려준다. 안내 메시지는 호출한 화면 쪽에서 출력한다. */
    public JoinResult join(Player player) {
        if (!hasReadyWorlds()) {
            return JoinResult.NO_READY_WORLD;
        }
        if (isRunning()) {
            if (contains(player)) {
                return JoinResult.ALREADY_IN_GAME;
            }
            if (!nextGameQueue.add(player.getUniqueId())) {
                return JoinResult.ALREADY_QUEUED;
            }
            // 다음 판을 기다리는 동안 진행 중인 판을 관전한다. 끝나기 직전에는 관전 진입과 로비 복귀가
            // 겹치지 않도록 대기열에만 넣는다.
            if (!canStartSpectating()) {
                return JoinResult.QUEUED_WITHOUT_SPECTATING;
            }
            startSpectating(player);
            return JoinResult.QUEUED_FOR_NEXT_GAME;
        }
        if (!participants.add(player.getUniqueId())) {
            return JoinResult.ALREADY_WAITING;
        }
        updateAfterJoin();
        publish(new GameEvent.PlayerShown(player));
        return JoinResult.JOINED;
    }

    public void setGameDurationSeconds(int seconds) {
        settings.setDurationSeconds(seconds);
    }

    public GameWorldInfo getCurrentWorld() {
        return currentWorld;
    }

    private void rotateWorld() {
        timer.cancel();
        state = GameState.WAITING;
        currentWorld = worldRotation.next(worlds.readyWorlds(), currentWorld);
        beginWaiting();
    }

    public void onWorldSettingsChanged() {
        if (isRunning()) {
            return;
        }
        if (!refreshCurrentWorld()) {
            rotateWorld();
        } else if (state == GameState.COUNTDOWN && participants.size() < currentWorld.minPlayers()) {
            timer.cancel();
            beginWaiting();
        } else {
            updateAfterJoin();
        }
    }

    private boolean refreshCurrentWorld() {
        if (currentWorld == null) {
            return false;
        }
        GameWorldInfo fresh = worlds.readyWorlds().stream()
                .filter(info -> WorldRotation.sameRotationEntry(info, currentWorld))
                .findFirst().orElse(null);
        if (fresh == null) {
            return false;
        }
        currentWorld = fresh;
        return true;
    }

    private void beginWaiting() {
        state = GameState.WAITING;
        waitingRemaining = ROTATION_WAIT_SECONDS;
        // This is distinct from the existing game-start countdown.
        timer.start(ROTATION_WAIT_SECONDS, remaining -> {
            waitingRemaining = remaining;
            showPlayerCount();
        }, this::rotateWorld);
        updateAfterJoin();
    }

    private void updateAfterJoin() {
        if (state != GameState.WAITING) {
            return;
        }
        participants.removeIf(id -> Bukkit.getPlayer(id) == null);
        if (currentWorld == null) {
            if (!worlds.readyWorlds().isEmpty()) {
                rotateWorld();
            }
            return;
        }
        if (!refreshCurrentWorld()) {
            rotateWorld();
            return;
        }
        if (participants.size() >= currentWorld.minPlayers()) {
            state = GameState.COUNTDOWN;
            timer.start(GameSettings.COUNTDOWN_SECONDS,
                    remaining -> publish(new GameEvent.Countdown(currentWorld.displayName(), remaining,
                            GameSettings.COUNTDOWN_SECONDS, List.copyOf(participants))),
                    this::startGame);
        } else {
            showPlayerCount();
        }
    }

    /** 플레이어가 직접 요청한 참여 취소. 안내 메시지는 호출한 화면 쪽에서 출력한다. */
    public LeaveResult requestLeave(Player player) {
        if (isPlaying(player)) {
            return LeaveResult.GAME_IN_PROGRESS;
        }
        return leave(player) ? LeaveResult.LEFT : LeaveResult.NOT_JOINED;
    }

    // Also used for actual disconnections, which must still remove the participant.
    public boolean leave(Player player) {
        if (nextGameQueue.remove(player.getUniqueId())) {
            stopSpectating(player);
            return true;
        }
        if (!participants.remove(player.getUniqueId())) {
            return false;
        }
        killCam.cancel(player);
        doubleJump.disable(player);
        restoreWalkSpeed(player);
        publish(new GameEvent.PlayerHidden(player));
        if (state == GameState.RUNNING) {
            spectators.removePlaying(player);
            gameTeams.remove(player);
            if (participants.size() <= 1 || gameTeams.hasEmptyTeam()) {
                finishGame(true);
            }
            return true;
        }
        // 카운트다운 중에 나가도 최소 인원이 남아 있으면 카운트다운을 이어 간다(누가 참여·취소를 반복해 시작을
        // 막지 못하게). 인원이 부족해질 때만 취소하고 대기로 돌아간다.
        if (state == GameState.COUNTDOWN) {
            if (participants.size() < currentWorld.minPlayers()) {
                timer.cancel();
                beginWaiting();
            }
        } else {
            showPlayerCount();
        }
        return true;
    }

    private void showPlayerCount() {
        publish(new GameEvent.Waiting(currentWorldSummary(), participants.size(), waitingRemaining));
    }

    private void startGame() {
        // Drop participants who went offline without a quit event so team assignment cannot fail.
        participants.removeIf(playerId -> Bukkit.getPlayer(playerId) == null);
        if (!refreshCurrentWorld()) {
            rotateWorld();
            return;
        }
        if (participants.size() < currentWorld.minPlayers()) {
            beginWaiting();
            return;
        }
        List<UUID> selected = participants.stream().limit(currentWorld.maxPlayers()).toList();
        // Assign teams before choosing each player's spawn, but remove the team display if a teleport fails.
        gameTeams.assign(selected);
        for (UUID id : selected) {
            Player player = Bukkit.getPlayer(id);
            returnLocations.put(id, player.getLocation());
            if (!player.teleport(worlds.teamSpawn(currentWorld.name(), gameTeams.getTeamOf(player)))) {
                gameTeams.clear();
                returnPlayers();
                publish(new GameEvent.TeleportFailed(List.copyOf(participants)));
                rotateWorld();
                return;
            }
        }
        // Preserve application order; overflow waits for the next game.
        List<Player> overflow = new ArrayList<>();
        int admitted = 0;
        var applicants = participants.iterator();
        while (applicants.hasNext()) {
            UUID id = applicants.next();
            if (++admitted > currentWorld.maxPlayers()) {
                nextGameQueue.add(id);
                applicants.remove();
                Player player = Bukkit.getPlayer(id);
                if (player != null) {
                    publish(new GameEvent.PlayerHidden(player));
                    publish(new GameEvent.NotAdmitted(player));
                    overflow.add(player);
                }
            }
        }
        state = GameState.RUNNING;
        List<Player> playing = new ArrayList<>();
        for (UUID playerId : participants) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                playing.add(player);
            }
        }
        spectators.startRound(Bukkit.getWorld(currentWorld.name()), playing, this::spectatorSpawn,
                gameTeams::getTeamOf);
        // Capture the duration so configuration changes apply only to the next game.
        int duration = settings.durationSeconds();
        // 관전 가능 여부를 남은 시간으로 판단하므로, 정원 초과 인원을 관전시키기 전에 이번 판 시간으로 맞춘다.
        gameRemaining = duration;
        // 정원을 넘어 다음 판을 기다리는 사람도 이번 판을 관전한다.
        overflow.forEach(this::startSpectating);
        for (UUID playerId : participants) {
            Player player = Bukkit.getPlayer(playerId);
            String team = gameTeams.getTeamOf(player);
            if (player != null && team != null) {
                publish(new GameEvent.TeamAssigned(player, team));
            }
        }
        int targetScore = settings.targetScore();
        gameTeams.setTargetScore(targetScore);
        gameTeams.setTargetReachedListener(() -> finishGame(false));
        for (UUID playerId : participants) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                player.closeInventory();
                lobbyItems.remove(player);
                equipRailGun.accept(player);
                doubleJump.enable(player);
                float walkSpeed = player.getWalkSpeed();
                previousWalkSpeeds.put(playerId, walkSpeed);
                player.setWalkSpeed(Math.max(-1.0F, Math.min(1.0F, walkSpeed * WALK_SPEED_MULTIPLIER)));
            }
        }
        Runnable updateScoreDisplay = () -> publish(new GameEvent.Running(gameRemaining, duration,
                gameTeams.getTeamScore("RED"), gameTeams.getTeamScore("BLUE"), targetScore));
        gameTeams.setPointScoredListener(event -> {
            publish(event);
            updateScoreDisplay.run();
            // 이 득점으로 목표 점수에 닿으면 곧바로 게임이 끝나므로 킬캠(과 모드 카드)을 시작하지 않는다.
            if (gameTeams.getTeamScore(event.shooterTeam()) >= targetScore) {
                return;
            }
            // 거리는 킬캠이 맞은 사람을 카메라 자리로 옮기기 전에 잰다.
            int distance = distance(event.shooter(), event.target());
            if (killCam.start(event.target(), event.shooter())) {
                publish(new GameEvent.KillCamStarted(event.target(), event.shooter(), distance,
                        gameTeams.getKills(event.shooter()), gameTeams.getDeaths(event.shooter()),
                        KillCam.KILL_CAM_TICKS));
            }
        });
        timer.start(duration, remaining -> {
            gameRemaining = remaining;
            spectators.keepInside();
            updateScoreDisplay.run();
            gameTeams.updateTabListFooter();
        },
                () -> finishGame(false));
    }

    private void restoreWalkSpeed(Player player) {
        Float walkSpeed = previousWalkSpeeds.remove(player.getUniqueId());
        if (walkSpeed != null) {
            player.setWalkSpeed(walkSpeed);
        }
    }

    private void finishGame(boolean cancelled) {
        timer.cancel();
        killCam.cancelAll();
        int redScore = gameTeams.getTeamScore("RED");
        int blueScore = gameTeams.getTeamScore("BLUE");
        PlayerStats redMvp = cancelled ? null : gameTeams.mvp("RED");
        PlayerStats blueMvp = cancelled ? null : gameTeams.mvp("BLUE");
        // 관전자도 참가자와 똑같이 로비로 보내고 결과를 띄운다. 다음 판 대기열에는 그대로 남는다.
        for (UUID spectatorId : spectators.list()) {
            spectators.remove(spectatorId);
            Player spectator = Bukkit.getPlayer(spectatorId);
            if (spectator != null) {
                publish(new GameEvent.PlayerHidden(spectator));
                lobbyArrival.resetAndSend(spectator);
                publish(new GameEvent.GameFinished(spectator, null, redScore, blueScore, cancelled, redMvp, blueMvp));
            }
        }
        spectators.endRound();
        for (UUID playerId : participants) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                doubleJump.disable(player);
                restoreWalkSpeed(player);
                publish(new GameEvent.PlayerHidden(player));
                lobbyArrival.resetAndSend(player);
                publish(new GameEvent.GameFinished(player, gameTeams.getTeamOf(player), redScore, blueScore, cancelled,
                        redMvp, blueMvp));
                if (player.isOnline() && autoRejoin.test(player)) {
                    nextGameQueue.add(playerId);
                }
            }
        }
        gameTeams.clear();
        previousWalkSpeeds.clear();
        returnLocations.clear();
        participants.clear();
        state = GameState.WAITING;
        promoteQueue(cancelled);
        rotateWorld();
    }

    private void promoteQueue(boolean previousGameCancelled) {
        // Move all online applicants before deciding whether to start the countdown.
        for (UUID playerId : nextGameQueue) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null && player.isOnline()) {
                participants.add(playerId);
                publish(new GameEvent.AutoJoined(player, previousGameCancelled));
            }
        }
        nextGameQueue.clear();
        for (UUID playerId : participants) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                publish(new GameEvent.PlayerShown(player));
            }
        }
    }

    private void returnPlayers() {
        returnLocations.forEach((id, location) -> {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                player.teleport(location);
            }
        });
        returnLocations.clear();
    }

    public void shutdown() {
        timer.cancel();
        killCam.cancelAll();
        for (UUID spectatorId : spectators.list()) {
            spectators.remove(spectatorId);
            Player spectator = Bukkit.getPlayer(spectatorId);
            if (spectator != null) {
                publish(new GameEvent.PlayerHidden(spectator));
                lobbyArrival.resetAndSend(spectator);
            }
        }
        spectators.endRound();
        state = GameState.WAITING;
        gameTeams.clear();
        for (UUID playerId : participants) {
            Player player = Bukkit.getPlayer(playerId);
            if (player != null) {
                doubleJump.disable(player);
                restoreWalkSpeed(player);
                RailGunItem.removeFromInventory(player);
                HandPlaceholder.removeFromInventory(player);
                publish(new GameEvent.PlayerHidden(player));
                lobbyItems.give(player);
            }
        }
        previousWalkSpeeds.clear();
        returnPlayers();
        participants.clear();
        nextGameQueue.clear();
        worldRotation.clear();
    }

    /** 타이머 기준으로 게임이 {@value #SPECTATE_CUTOFF_SECONDS}초 넘게 남았을 때만 새로 관전을 시작할 수 있다. */
    private boolean canStartSpectating() {
        return gameRemaining > SPECTATE_CUTOFF_SECONDS;
    }

    private void startSpectating(Player player) {
        if (!canStartSpectating()) {
            return;
        }
        if (spectators.add(player)) {
            gameTeams.addViewer(player);
            publish(new GameEvent.PlayerShown(player));
        }
    }

    private void stopSpectating(Player player) {
        if (spectators.remove(player)) {
            gameTeams.removeViewer(player);
            publish(new GameEvent.PlayerHidden(player));
            lobbyArrival.resetAndSend(player);
        }
    }

    /** 관전을 시작하는 자리: 두 팀 스폰 사이 가운데, 조금 위에서 아래를 내려다본다. */
    private Location spectatorSpawn() {
        Location red = worlds.teamSpawn(currentWorld.name(), "RED");
        Location blue = worlds.teamSpawn(currentWorld.name(), "BLUE");
        Location middle = red.clone().add(blue).multiply(0.5D);
        middle.setY(Math.max(red.getY(), blue.getY()) + SPECTATOR_HEIGHT);
        middle.setDirection(blue.toVector().subtract(red.toVector()).setY(0));
        middle.setPitch(SPECTATOR_PITCH);
        return middle;
    }

    public Spectators getSpectators() {
        return spectators;
    }

    /** 킬캠이 끝난 참가자를 팀 스폰으로 보내고 더블 점프를 다시 켠다(관전 모드를 거치며 비행 허용이 풀린다). */
    private void respawn(Player player) {
        String team = gameTeams.getTeamOf(player);
        if (!isPlaying(player) || team == null) {
            return;
        }
        player.setFallDistance(0.0F);
        player.teleport(worlds.teamSpawn(currentWorld.name(), team));
        doubleJump.enable(player);
    }

    /** 두 플레이어 발 위치 사이 거리(블록, 반올림). 월드가 다르면 0 */
    private static int distance(Player a, Player b) {
        Location from = a.getLocation();
        Location to = b.getLocation();
        if (from == null || to == null || !java.util.Objects.equals(from.getWorld(), to.getWorld())) {
            return 0;
        }
        return (int) Math.round(from.distance(to));
    }

    /** 레일건에 맞아 처치될 수 있는 참가자인지. 킬캠 중이거나 리스폰 직후 무적이면 아니다. */
    public boolean canBeKilled(Player player) {
        return isPlaying(player) && !killCam.isDead(player) && !killCam.isProtected(player);
    }

    public KillCam getKillCam() {
        return killCam;
    }

    public DoubleJump getDoubleJump() {
        return doubleJump;
    }

    public GameTeams getGameTeams() {
        return gameTeams;
    }

    public void setTargetScore(int score) {
        if (score <= 0) {
            throw new IllegalArgumentException("Target score must be positive");
        }
        settings.setTargetScore(score);
    }

    public int getTargetScore() {
        return settings.targetScore();
    }
}
