package org.cubexmc.metro.bedrock;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.cubexmc.metro.Metro;
import org.cubexmc.metro.util.SchedulerUtil;
import org.cubexmc.scheduler.CubexScheduler;
import org.cubexmc.scheduler.CubexTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class BedrockCompatibilityTest {

    private Metro plugin;
    private CubexScheduler nativeScheduler;

    @BeforeEach
    void setUp() {
        plugin = mock(Metro.class);
        nativeScheduler = mock(CubexScheduler.class);
        when(plugin.getTaskScheduler$Metro()).thenReturn(nativeScheduler);
    }

    @Test
    void shouldDelegatePlainPlayerTeleportDirectly() {
        BedrockCompatibility compatibility = new BedrockCompatibility(plugin);
        Player player = onlinePlayer();
        Location destination = destination();
        when(player.getVehicle()).thenReturn(null);

        try (var scheduler = org.mockito.Mockito.mockStatic(SchedulerUtil.class)) {
            scheduler.when(() -> SchedulerUtil.teleportEntity(player, destination))
                    .thenReturn(CompletableFuture.completedFuture(true));

            assertTrue(compatibility.teleportPlayer(player, destination).join());

            scheduler.verify(() -> SchedulerUtil.teleportEntity(player, destination));
        }
    }

    @Test
    void shouldDismountMountedPlayerBeforeTeleporting() {
        BedrockCompatibility compatibility = new BedrockCompatibility(plugin);
        Player player = onlinePlayer();
        Entity vehicle = mock(Entity.class);
        Location destination = destination();
        when(player.getVehicle()).thenReturn(vehicle);
        when(nativeScheduler.runAtEntityLater(eq(player), any(Runnable.class), eq(1L))).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return mock(CubexTask.class);
        });

        try (var scheduler = org.mockito.Mockito.mockStatic(SchedulerUtil.class)) {
            scheduler.when(() -> SchedulerUtil.teleportEntity(player, destination))
                    .thenReturn(CompletableFuture.completedFuture(true));

            assertTrue(compatibility.teleportPlayer(player, destination).join());

            verify(vehicle).removePassenger(player);
            verify(nativeScheduler).runAtEntityLater(eq(player), any(Runnable.class), eq(1L));
        }
    }

    @Test
    void shouldTeleportAndMountPassenger() {
        BedrockCompatibility compatibility = new BedrockCompatibility(plugin);
        Player passenger = onlinePlayer();
        Location destination = destination();
        Minecart targetCart = mock(Minecart.class);
        when(targetCart.isValid()).thenReturn(true);
        when(targetCart.addPassenger(passenger)).thenReturn(true);
        when(nativeScheduler.runAtEntityLater(eq(passenger), any(Runnable.class), anyLong())).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return mock(CubexTask.class);
        });
        when(nativeScheduler.runAtLocationLater(eq(destination), any(Runnable.class), eq(2L))).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return mock(CubexTask.class);
        });

        try (var scheduler = org.mockito.Mockito.mockStatic(SchedulerUtil.class)) {
            scheduler.when(() -> SchedulerUtil.teleportEntity(passenger, destination))
                    .thenReturn(CompletableFuture.completedFuture(true));

            assertTrue(compatibility.teleportAndMountPassenger(passenger, destination, targetCart).join());

            verify(targetCart).addPassenger(passenger);
        }
    }

    @Test
    void onTrainArrivalShouldBeNoOpForJavaPlayer() {
        BedrockCompatibility compatibility = new BedrockCompatibility(plugin);
        Player passenger = onlinePlayer();
        Minecart minecart = mock(Minecart.class);
        when(minecart.getUniqueId()).thenReturn(UUID.randomUUID());

        try (var detector = org.mockito.Mockito.mockStatic(BedrockDetector.class)) {
            detector.when(() -> BedrockDetector.isBedrockPlayer(passenger)).thenReturn(false);

            compatibility.onTrainArrival(passenger, minecart);

            verify(nativeScheduler, never()).runAtEntityTimer(any(), any(Runnable.class), anyLong(), anyLong());
        }
    }

    @Test
    void onTrainArrivalShouldScheduleEntityTaskForBedrockPlayer() {
        BedrockCompatibility compatibility = new BedrockCompatibility(plugin);
        Player passenger = onlinePlayer();
        Minecart minecart = mock(Minecart.class);
        when(minecart.getUniqueId()).thenReturn(UUID.randomUUID());
        when(nativeScheduler.runAtEntityTimer(eq(minecart), any(Runnable.class), anyLong(), anyLong()))
                .thenReturn(mock(CubexTask.class));

        try (var detector = org.mockito.Mockito.mockStatic(BedrockDetector.class)) {
            detector.when(() -> BedrockDetector.isBedrockPlayer(passenger)).thenReturn(true);

            compatibility.onTrainArrival(passenger, minecart);

            verify(nativeScheduler).runAtEntityTimer(eq(minecart), any(Runnable.class), anyLong(), anyLong());
        }
    }

    @Test
    void onTrainDepartureShouldCancelActiveArrivalTask() {
        BedrockCompatibility compatibility = new BedrockCompatibility(plugin);
        Player passenger = onlinePlayer();
        Minecart minecart = mock(Minecart.class);
        when(minecart.getUniqueId()).thenReturn(UUID.randomUUID());
        CubexTask scheduledHandle = mock(CubexTask.class);
        when(nativeScheduler.runAtEntityTimer(eq(minecart), any(Runnable.class), anyLong(), anyLong()))
                .thenReturn(scheduledHandle);

        try (var detector = org.mockito.Mockito.mockStatic(BedrockDetector.class)) {
            detector.when(() -> BedrockDetector.isBedrockPlayer(passenger)).thenReturn(true);

            compatibility.onTrainArrival(passenger, minecart);
            compatibility.onTrainDeparture(minecart);

            verify(scheduledHandle).cancel();
        }
    }

    @Test
    void onTrainArrivalShouldBeNoOpWhenArrivalSyncIsDisabledInConfig() {
        BedrockCompatibility compatibility = new BedrockCompatibility(plugin, () -> false);
        Player passenger = onlinePlayer();
        Minecart minecart = mock(Minecart.class);
        when(minecart.getUniqueId()).thenReturn(UUID.randomUUID());

        try (var detector = org.mockito.Mockito.mockStatic(BedrockDetector.class)) {
            detector.when(() -> BedrockDetector.isBedrockPlayer(passenger)).thenReturn(true);

            compatibility.onTrainArrival(passenger, minecart);

            verify(nativeScheduler, never()).runAtEntityTimer(any(), any(Runnable.class), anyLong(), anyLong());
        }
    }

    @Test
    void onTrainArrivalShouldReadConfigFlagPerCallSoReloadTakesEffect() {
        java.util.concurrent.atomic.AtomicBoolean enabled = new java.util.concurrent.atomic.AtomicBoolean(false);
        BedrockCompatibility compatibility = new BedrockCompatibility(plugin, enabled::get);
        Player passenger = onlinePlayer();
        Minecart minecart = mock(Minecart.class);
        when(minecart.getUniqueId()).thenReturn(UUID.randomUUID());
        when(nativeScheduler.runAtEntityTimer(eq(minecart), any(Runnable.class), anyLong(), anyLong()))
                .thenReturn(mock(CubexTask.class));

        try (var detector = org.mockito.Mockito.mockStatic(BedrockDetector.class)) {
            detector.when(() -> BedrockDetector.isBedrockPlayer(passenger)).thenReturn(true);

            compatibility.onTrainArrival(passenger, minecart);
            enabled.set(true);
            compatibility.onTrainArrival(passenger, minecart);

            verify(nativeScheduler).runAtEntityTimer(eq(minecart), any(Runnable.class), anyLong(), anyLong());
        }
    }

    @Test
    void onTrainDepartureShouldBeNoOpWhenNothingActive() {
        BedrockCompatibility compatibility = new BedrockCompatibility(plugin);
        Minecart minecart = mock(Minecart.class);
        when(minecart.getUniqueId()).thenReturn(UUID.randomUUID());

        compatibility.onTrainDeparture(minecart);

        verify(nativeScheduler, never()).runAtEntityTimer(any(), any(Runnable.class), anyLong(), anyLong());
    }

    private Player onlinePlayer() {
        Player player = mock(Player.class);
        when(player.isOnline()).thenReturn(true);
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        return player;
    }

    private Location destination() {
        World world = mock(World.class);
        return new Location(world, 10, 65, 10);
    }
}
