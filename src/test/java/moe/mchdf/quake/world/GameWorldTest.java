package moe.mchdf.quake.world;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import moe.mchdf.quake.database.GameWorldRepository;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;

class GameWorldTest {
    @Test
    void readinessRequiresBothSpawnsAndValidWorldAndUsesSavedOrder() {
        var repository = mock(GameWorldRepository.class);
        UUID id = UUID.randomUUID();
        var info = new GameWorldInfo("arena", id, "Arena", GameWorldStatus.MAINTENANCE, null, null);
        when(repository.findAll()).thenReturn(List.of(info));
        when(repository.findSpawns()).thenReturn(Map.of());
        when(repository.setStatus("arena", GameWorldStatus.READY)).thenReturn(7L);
        World world = mock(World.class);
        when(world.getUID()).thenReturn(id);
        when(world.getName()).thenReturn("arena");
        org.bukkit.WorldBorder border = mock(org.bukkit.WorldBorder.class);
        when(world.getWorldBorder()).thenReturn(border);
        when(world.getSpawnLocation()).thenReturn(new Location(world, 0, 65, 0));
        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            GameWorld worlds = new GameWorld(plugin(), repository);
            assertTrue(worlds.readyWorlds().isEmpty());
            assertThrows(IllegalArgumentException.class, () -> worlds.setStatus("arena", GameWorldStatus.READY));
            worlds.setSpawn("arena", "RED", new Location(world, 1, 65, 2, 90, 20));
            assertThrows(IllegalArgumentException.class, () -> worlds.setStatus("arena", GameWorldStatus.READY));
            worlds.setSpawn("arena", "BLUE", new Location(world, 5, 66, -6, -90, 0));
            // 두 팀 스폰의 한가운데를 중심으로 기본 반지름 50(지름 100)의 경계
            verify(border).setCenter(3.0, -2.0);
            verify(border, atLeastOnce()).setSize(100.0);
            worlds.setStatus("arena", GameWorldStatus.READY);
            assertEquals(7, worlds.readyWorlds().getFirst().rotationOrder());
            assertEquals(new Location(world, 1, 65, 2, 90, 20), worlds.teamSpawn("arena", "RED"));
            assertThrows(IllegalArgumentException.class,
                    () -> worlds.setSpawn("arena", "RED", new Location(world, 2, 65, 2)));
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(null);
            assertTrue(worlds.readyWorlds().isEmpty());
        }
    }

    @Test
    void wrongWorldCannotBeSavedAndReadyWithoutSpawnsIsSkipped() {
        var repository = mock(GameWorldRepository.class);
        var info = new GameWorldInfo("arena", UUID.randomUUID(), "Arena", GameWorldStatus.READY, null, null);
        when(repository.findAll()).thenReturn(List.of(info));
        when(repository.findSpawns()).thenReturn(Map.of());
        try (var bukkit = mockStatic(Bukkit.class)) {
            GameWorld worlds = new GameWorld(plugin(), repository);
            assertTrue(worlds.readyWorlds().isEmpty());
            worlds.setStatus("arena", GameWorldStatus.MAINTENANCE);
            World other = mock(World.class);
            when(other.getUID()).thenReturn(UUID.randomUUID());
            assertThrows(IllegalArgumentException.class,
                    () -> worlds.setSpawn("arena", "RED", new Location(other, 0, 65, 0)));
            verify(repository, never()).setSpawn(anyString(), anyString(), any());
        }
    }

    @Test
    void configuredLobbyMustMoveBeforeItsWorldCanBeDeletedOrMadeReady() {
        var repository = mock(GameWorldRepository.class);
        var id = UUID.randomUUID();
        var info = new GameWorldInfo("arena", id, "Arena", GameWorldStatus.MAINTENANCE, null, null);
        when(repository.findAll()).thenReturn(List.of(info));
        when(repository.findLobbyWorld()).thenReturn(Optional.of(new LobbyWorldInfo("arena", id, Instant.now(), null)));
        World world = mock(World.class);
        when(world.getName()).thenReturn("arena");
        when(world.getUID()).thenReturn(id);

        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.getWorld("arena")).thenReturn(world);
            var worlds = new GameWorld(plugin(), repository);
            assertThrows(IllegalStateException.class, () -> worlds.delete(world));
            assertThrows(IllegalStateException.class, () -> worlds.setStatus("arena", GameWorldStatus.READY));
            bukkit.verify(() -> Bukkit.unloadWorld(world, true), never());
            verify(repository, never()).remove("arena");
        }
    }

    @Test
    void failedDeregistrationRestoresWorldAndKeepsRegistration() {
        var repository = mock(GameWorldRepository.class);
        var info = new GameWorldInfo("arena", UUID.randomUUID(), "Arena", GameWorldStatus.READY, null, null);
        when(repository.findAll()).thenReturn(List.of(info));
        when(repository.findSpawns()).thenReturn(Map.of());
        World world = mock(World.class);
        when(world.getName()).thenReturn(info.name());
        when(world.getUID()).thenReturn(info.worldUuid());
        when(world.getWorldFolder()).thenReturn(new java.io.File("arena"));
        var failure = new IllegalStateException("database unavailable");
        doThrow(failure).when(repository).remove(info.name());

        try (var bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getUnsafe).thenReturn(mock(org.bukkit.UnsafeValues.class));
            bukkit.when(() -> Bukkit.unloadWorld(world, true)).thenReturn(true);
            bukkit.when(() -> Bukkit.createWorld(any(org.bukkit.WorldCreator.class))).thenReturn(world);
            var worlds = new GameWorld(plugin(), repository);

            assertSame(failure, assertThrows(IllegalStateException.class, () -> worlds.delete(world)));
            assertEquals(0, failure.getSuppressed().length, () -> java.util.Arrays.toString(failure.getSuppressed()));
            assertEquals(info, worlds.requireInfo(info.name()));
            bukkit.verify(() -> Bukkit.createWorld(any(org.bukkit.WorldCreator.class)));
        }
    }


    /** config.yml이 비어 있는 플러그인 (월드 보더 반지름은 기본값) */
    private static JavaPlugin plugin() {
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getConfig()).thenReturn(new org.bukkit.configuration.file.YamlConfiguration());
        return plugin;
    }

    @Test
    void borderIsCenteredBetweenTeamSpawnsOrFallsBackToWorldSpawn() {
        var spawns = java.util.Map.of(
                "RED", new TeamSpawn(-30, 64, 10, 0, 0),
                "BLUE", new TeamSpawn(30, 64, -10, 0, 0));
        assertArrayEquals(new double[] {0, 0}, GameWorld.borderCenter(spawns, 5, 5));
        assertArrayEquals(new double[] {5, 7},
                GameWorld.borderCenter(java.util.Map.of("RED", new TeamSpawn(1, 1, 1, 0, 0)), 5, 7));
    }
}
