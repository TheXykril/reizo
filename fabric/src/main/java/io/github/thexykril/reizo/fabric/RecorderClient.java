/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric;

import io.github.thexykril.reizo.core.format.FrameType;
import io.github.thexykril.reizo.core.format.LocalPlayerState;
import io.github.thexykril.reizo.core.format.RecordingMetadata;
import io.github.thexykril.reizo.core.recording.CaptureController;
import io.github.thexykril.reizo.core.recording.RecorderSettings;
import io.github.thexykril.reizo.core.recording.RecordingSession;
import io.github.thexykril.reizo.core.recording.ShadowBuffer;
import io.github.thexykril.reizo.core.storage.RecordingStorage;
import io.github.thexykril.reizo.fabric.capture.LocalPlayerSampler;
import io.github.thexykril.reizo.fabric.capture.PacketTap;
import io.github.thexykril.reizo.fabric.capture.WorldSnapshot;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import io.github.thexykril.reizo.fabric.ui.DebugCommands;
import io.github.thexykril.reizo.fabric.ui.RecorderKeys;
import io.github.thexykril.reizo.fabric.ui.RecordingIndicator;
import io.github.thexykril.reizo.fabric.ui.ReplayHud;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Client entrypoint and owner of all recorder state. There is exactly one instance; mixins reach
 * the capture controller through {@link PacketTap} only.
 */
public final class RecorderClient implements ClientModInitializer {
  public static final String MOD_ID = "reizo";
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo");

  private static RecorderClient instance;

  private ClientConfig config;
  private RecordingStorage storage;
  private CaptureController capture;
  private final LocalPlayerSampler sampler = new LocalPlayerSampler();
  private final io.github.thexykril.reizo.fabric.capture.HudSampler hud =
      new io.github.thexykril.reizo.fabric.capture.HudSampler();
  private final io.github.thexykril.reizo.fabric.capture.HudSampler shadowHud =
      new io.github.thexykril.reizo.fabric.capture.HudSampler();
  private final io.github.thexykril.reizo.fabric.capture.ScreenSampler screens =
      new io.github.thexykril.reizo.fabric.capture.ScreenSampler();
  private final io.github.thexykril.reizo.fabric.capture.ScreenSampler shadowScreens =
      new io.github.thexykril.reizo.fabric.capture.ScreenSampler();
  private final LocalPlayerSampler shadowSampler = new LocalPlayerSampler();
  private final io.github.thexykril.reizo.core.recording.ViewSampler views =
      new io.github.thexykril.reizo.core.recording.ViewSampler();
  private final io.github.thexykril.reizo.core.recording.ViewSampler shadowViews =
      new io.github.thexykril.reizo.core.recording.ViewSampler();
  private final io.github.thexykril.reizo.core.recording.InputSampler inputs =
      new io.github.thexykril.reizo.core.recording.InputSampler();
  private final io.github.thexykril.reizo.core.recording.InputSampler shadowInputs =
      new io.github.thexykril.reizo.core.recording.InputSampler();
  private final io.github.thexykril.reizo.core.recording.SystemSampler systems =
      new io.github.thexykril.reizo.core.recording.SystemSampler();
  private final io.github.thexykril.reizo.core.recording.SystemSampler shadowSystems =
      new io.github.thexykril.reizo.core.recording.SystemSampler();
  private final io.github.thexykril.reizo.fabric.capture.EquipmentTracker equipment =
      new io.github.thexykril.reizo.fabric.capture.EquipmentTracker();
  private final io.github.thexykril.reizo.fabric.capture.EquipmentTracker shadowEquipment =
      new io.github.thexykril.reizo.fabric.capture.EquipmentTracker();

  /** Shadow lengths offered in the settings, in seconds. */
  public static final List<Integer> SHADOW_LENGTHS = List.of(30, 60, 120, 300, 600);

  public static RecorderClient get() {
    return instance;
  }

  @Override
  public void onInitializeClient() {
    instance = this;
    FabricLoader loader = FabricLoader.getInstance();
    config = ClientConfig.load(loader.getConfigDir().resolve(MOD_ID + ".json"));
    Path recordings = loader.getGameDir().resolve(config.recordingsDirectory);
    storage = new RecordingStorage(recordings);
    io.github.thexykril.reizo.fabric.playback.ReplayEditor.init(
        new io.github.thexykril.reizo.core.project.ProjectStore(
            recordings.resolveSibling("projects")));
    // Proxies can send plugin messages before the level login; the login must still be cached.
    capture =
        new CaptureController(
            storage,
            RecorderSettings.DEFAULTS,
            System::nanoTime,
            io.github.thexykril.reizo.fabric.capture.PlayPacketIds::isLogin);
    PacketTap.install(capture);
    applyShadowSettings();

    RecorderKeys.register();
    io.github.thexykril.reizo.fabric.ui.MenuButtons.register();
    RecordingIndicator.register(this);
    io.github.thexykril.reizo.fabric.ui.ReplayHud.register();
    io.github.thexykril.reizo.fabric.ui.PlayerHudOverlay.register();
    io.github.thexykril.reizo.fabric.ui.PlayerScreenOverlay.register();
    io.github.thexykril.reizo.fabric.ui.VideoOverlay.register();
    io.github.thexykril.reizo.fabric.ui.VerticalHud.register();
    io.github.thexykril.reizo.fabric.playback.PathVisualizer.register();
    DebugCommands.register(this);

    ClientConfigurationConnectionEvents.START.register(
        (handler, client) -> {
          // The next server after a transfer: the recording carries on into it.
          transferDeadline = 0;
          if (config.autoRecordOnJoin && session() == null && !ReplayPlayback.isActive()) {
            client.execute(this::startRecording);
          }
        });
    ClientConfigurationConnectionEvents.DISCONNECT.register(
        (h, client) -> {
          ReplayPlayback.onConfigurationDisconnect();
          onDisconnect();
        });
    ClientPlayConnectionEvents.DISCONNECT.register(
        (h, client) -> {
          ReplayPlayback.onPlayDisconnect(h);
          onDisconnect();
        });
    ClientPlayConnectionEvents.INIT.register((h, client) -> ReplayPlayback.onPlayInit(h));
    ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    ClientLifecycleEvents.CLIENT_STARTED.register(client -> recoverAbandoned());
    ClientLifecycleEvents.CLIENT_STOPPING.register(client -> stopOnShutdown());

    LOGGER.info("Recorder ready; recordings go to {}", recordings);
  }

  // ---- public API used by keys, HUD and commands ----

  public RecordingSession session() {
    return capture.session();
  }

  public ClientConfig config() {
    return config;
  }

  /** Writes the current settings to the config file. */
  public void saveConfig() {
    config.save(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json"));
  }

  /** Turns the shadow buffer on, off or to a new length after a settings change. */
  public void applyShadowSettings() {
    if (!config.shadowEnabled) {
      capture.setShadow(null);
      return;
    }
    int seconds = Math.max(30, Math.min(600, config.shadowSeconds));
    long budget = Math.max(64, Math.min(4096, config.shadowMemoryMb)) * 1024L * 1024L;
    ShadowBuffer current = capture.shadow();
    if (current != null && current.windowSeconds() == seconds) {
      return;
    }
    capture.setShadow(
        new ShadowBuffer(
            seconds, ShadowBuffer.segmentSecondsFor(seconds), budget, System::nanoTime));
  }

  /** The shadow buffer while shadow recording is on, else null. */
  public ShadowBuffer shadow() {
    return capture.shadow();
  }

  /**
   * Saves the shadow buffer (the last minutes of play) as a recording, in the background. Client
   * thread only.
   *
   * @return the archive's future; it completes with null when there was nothing to save
   */
  public CompletableFuture<Path> saveShadow() {
    Minecraft mc = Minecraft.getInstance();
    CaptureController.ShadowSave save =
        ReplayPlayback.isActive() ? null : capture.prepareShadowSave();
    if (save == null) {
      toast("reizo.toast.shadow_empty", null);
      return CompletableFuture.completedFuture(null);
    }
    RecordingMetadata meta =
        RecordingMetadata.create(recordingName(mc), System.currentTimeMillis());
    fillMetadata(mc, meta);
    toast(
        "reizo.toast.shadow_saving",
        Component.literal(ReplayHud.time(save.contents().durationMillis())));
    CompletableFuture<Path> out = new CompletableFuture<>();
    Thread t =
        new Thread(
            () -> {
              try {
                CompletableFuture<Path> result = save.write(meta);
                reportSaved(result);
                result.whenComplete(
                    (path, error) -> {
                      if (error != null) {
                        out.completeExceptionally(error);
                      } else {
                        out.complete(path);
                      }
                    });
              } catch (IOException | RuntimeException e) {
                LOGGER.error("Could not save the shadow buffer", e);
                onClientThread(() -> toast("reizo.toast.save_failed", null));
                out.completeExceptionally(e);
              }
            },
            "Recorder-Shadow-Save");
    t.setDaemon(true);
    t.start();
    return out;
  }

  public RecordingStorage storage() {
    return storage;
  }

  /** Toggles recording on or off. Client thread only. */
  public void toggleRecording() {
    if (session() != null) {
      stopRecording();
    } else {
      startRecording();
    }
  }

  public void startRecording() {
    Minecraft mc = Minecraft.getInstance();
    if (ReplayPlayback.isActive()) {
      return; // never record a replay
    }
    if (!capture.canRecord()) {
      toast("reizo.toast.not_connected", null);
      return;
    }
    RecordingMetadata meta =
        RecordingMetadata.create(recordingName(mc), System.currentTimeMillis());
    fillMetadata(mc, meta);
    try {
      capture.start(meta, () -> WorldSnapshot.capture(mc));
      sampler.reset();
      views.reset();
      inputs.reset();
      systems.reset();
      equipment.reset();
      io.github.thexykril.reizo.fabric.capture.LocalEffects.reset();
      hud.reset();
      screens.reset();
      LOGGER.info("Recording started: {} (complete from join: {})", meta.id, meta.completeFromJoin);
      toast(
          "reizo.toast.started",
          meta.completeFromJoin ? null : Component.translatable("reizo.toast.started_partial"));
    } catch (IOException | IllegalStateException e) {
      LOGGER.error("Could not start recording", e);
      toast("reizo.toast.start_failed", Component.literal(String.valueOf(e.getMessage())));
    }
  }

  public void stopRecording() {
    CompletableFuture<Path> result = capture.stop();
    if (result == null) {
      return;
    }
    LOGGER.info("Stopping recording");
    onClientThread(() -> toast("reizo.toast.saving", null));
    reportSaved(result);
  }

  private void reportSaved(CompletableFuture<Path> result) {
    result.whenComplete(
        (path, error) -> {
          if (error != null) {
            LOGGER.error("Recording failed; it will be recovered on next start", error);
            onClientThread(() -> toast("reizo.toast.save_failed", null));
          } else {
            LOGGER.info("Recording saved to {}", path);
            onClientThread(
                () -> toast("reizo.toast.saved", Component.literal(path.getFileName().toString())));
          }
        });
  }

  public void togglePause() {
    RecordingSession s = session();
    if (s == null) {
      return;
    }
    if (s.state() == RecordingSession.State.PAUSED) {
      s.resume();
    } else {
      s.pause();
    }
  }

  public void addMarker(String label) {
    RecordingSession s = session();
    ShadowBuffer buffer = capture.shadow();
    if (buffer != null && !buffer.isEmpty()) {
      buffer.onFrame(FrameType.MARKER, label.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    if (s != null) {
      s.addMarker(label);
    }
    if (s != null || (buffer != null && !buffer.isEmpty())) {
      toast("reizo.toast.marker", Component.literal(label));
    }
  }

  /**
   * Records where the local player looked on a rendered frame (see {@link
   * io.github.thexykril.reizo.fabric.capture.PlayerViewCapture}). Client thread only.
   */
  public void onViewFrame(io.github.thexykril.reizo.core.format.PlayerViewState view) {
    if (ReplayPlayback.isActive()) {
      return;
    }
    long now = System.nanoTime();
    // Keys and clicks for keystroke and clicks-per-second HUD widgets, on the same frames.
    int held = io.github.thexykril.reizo.fabric.capture.InputCapture.held(Minecraft.getInstance());
    RecordingSession s = session();
    if (s != null && s.state() == RecordingSession.State.RECORDING) {
      var state = views.sample(now, view);
      if (state != null) {
        s.submit(FrameType.PLAYER_VIEW, state.encode());
      }
      var input = inputs.sample(held);
      if (input != null) {
        s.submit(FrameType.PLAYER_INPUT, input.encode());
      }
    }
    ShadowBuffer buffer = capture.shadow();
    if (buffer != null && !buffer.isEmpty() && capture.canRecord()) {
      var state = shadowViews.sample(now, view);
      if (state != null) {
        buffer.onFrame(FrameType.PLAYER_VIEW, state.encode());
      }
      var input = shadowInputs.sample(held);
      if (input != null) {
        buffer.onFrame(FrameType.PLAYER_INPUT, input.encode());
      }
    }
  }

  /**
   * Records an attack by the local player: the target and how far from the eyes it was hit, as
   * the reach HUD widget measures it. Client thread only.
   */
  public void onAttack(net.minecraft.world.entity.player.Player player, net.minecraft.world.entity.Entity target) {
    Minecraft mc = Minecraft.getInstance();
    if (ReplayPlayback.isActive() || player != mc.player || target == null) {
      return;
    }
    RecordingSession s = session();
    boolean recording = s != null && s.state() == RecordingSession.State.RECORDING;
    ShadowBuffer buffer = capture.shadow();
    boolean shadow = buffer != null && !buffer.isEmpty() && capture.canRecord();
    if (!recording && !shadow) {
      return;
    }
    float reach = 0;
    net.minecraft.world.entity.Entity eyes = mc.getCameraEntity();
    if (mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit
        && hit.getEntity() == target
        && eyes != null) {
      reach = (float) eyes.getEyePosition(1.0f).distanceTo(hit.getLocation());
    }
    byte[] bytes =
        new io.github.thexykril.reizo.core.format.PlayerAttackState(target.getId(), reach)
            .encode();
    if (recording) {
      s.submit(FrameType.PLAYER_ATTACK, bytes);
    }
    if (shadow) {
      buffer.onFrame(FrameType.PLAYER_ATTACK, bytes);
    }
  }

  // ---- lifecycle ----

  private void onClientTick(Minecraft mc) {
    long deadline = transferDeadline;
    if (deadline != 0 && System.currentTimeMillis() > deadline) {
      transferDeadline = 0;
      LOGGER.info("The transfer did not reach another server; ending the recording");
      stopRecording();
    }
    ReplayPlayback.tick(mc);
    RecorderKeys.handle(this);
    long start = System.nanoTime();
    boolean worked = tickShadow(mc);
    RecordingSession s = session();
    // The local player's own block cracks, particles and sounds collected this tick, for both the
    // recording and the shadow buffer.
    List<byte[]> effects =
        mc.getConnection() == null
            ? List.of()
            : io.github.thexykril.reizo.fabric.capture.LocalEffects.drain(
                mc.getConnection().registryAccess());
    ShadowBuffer shadowBuffer = capture.shadow();
    if (shadowBuffer != null && worked) {
      for (byte[] effect : effects) {
        shadowBuffer.onPacket(io.github.thexykril.reizo.core.format.ProtocolPhase.PLAY, effect);
      }
    }
    boolean recording =
        s != null && mc.player != null && s.state() == RecordingSession.State.RECORDING;
    io.github.thexykril.reizo.fabric.capture.LocalEffects.setEnabled(
        !ReplayPlayback.isActive() && (recording || worked));
    if (s == null || mc.player == null || s.state() != RecordingSession.State.RECORDING) {
      if (worked) {
        io.github.thexykril.reizo.fabric.capture.RecorderStats.tick(System.nanoTime() - start);
      }
      return;
    }
    LocalPlayerState state = sampler.sample(mc.player);
    if (state != null) {
      s.submit(FrameType.LOCAL_PLAYER, state.encode());
    }
    if (mc.getConnection() != null) {
      byte[] held = equipment.sample(mc.player, mc.getConnection().registryAccess());
      if (held != null) {
        s.submitPacket(io.github.thexykril.reizo.core.format.ProtocolPhase.PLAY, held);
      }
      for (byte[] effect : effects) {
        s.submitPacket(io.github.thexykril.reizo.core.format.ProtocolPhase.PLAY, effect);
      }
      byte[] hudBytes = hud.sample(mc, mc.player, mc.getConnection().registryAccess());
      if (hudBytes != null) {
        s.submit(FrameType.PLAYER_HUD, hudBytes);
      }
      byte[] screenBytes = screens.sample(mc, mc.getConnection().registryAccess());
      if (screenBytes != null) {
        s.submit(FrameType.PLAYER_SCREEN, screenBytes);
      }
    }
    long nowNanos = System.nanoTime();
    if (systems.due(nowNanos)) {
      var system =
          systems.sample(
              nowNanos, io.github.thexykril.reizo.fabric.capture.SystemCapture.read());
      if (system != null) {
        s.submit(FrameType.PLAYER_SYSTEM, system.encode());
      }
    }
    io.github.thexykril.reizo.fabric.capture.RecorderStats.tick(System.nanoTime() - start);
  }

  /** Keeps the shadow buffer going; returns whether it did any work this tick. */
  private boolean tickShadow(Minecraft mc) {
    ShadowBuffer buffer = capture.shadow();
    if (buffer == null
        || mc.level == null
        || mc.player == null
        || ReplayPlayback.isActive()
        || !capture.canRecord()) {
      return false;
    }
    if (buffer.needsSegment()) {
      long start = System.nanoTime();
      buffer.startSegment(WorldSnapshot.capture(mc));
      shadowSampler.reset();
      shadowViews.reset();
      shadowInputs.reset();
      shadowSystems.reset();
      shadowEquipment.reset();
      shadowHud.reset();
      shadowScreens.reset();
      LOGGER.debug(
          "Shadow segment started in {} ms, buffer {} MB",
          (System.nanoTime() - start) / 1_000_000,
          buffer.bytes() >> 20);
    }
    LocalPlayerState state = shadowSampler.sample(mc.player);
    if (state != null) {
      buffer.onFrame(FrameType.LOCAL_PLAYER, state.encode());
    }
    if (mc.getConnection() != null) {
      byte[] held = shadowEquipment.sample(mc.player, mc.getConnection().registryAccess());
      if (held != null) {
        buffer.onPacket(io.github.thexykril.reizo.core.format.ProtocolPhase.PLAY, held);
      }
      byte[] hudBytes = shadowHud.sample(mc, mc.player, mc.getConnection().registryAccess());
      if (hudBytes != null) {
        buffer.onFrame(FrameType.PLAYER_HUD, hudBytes);
      }
      byte[] screenBytes = shadowScreens.sample(mc, mc.getConnection().registryAccess());
      if (screenBytes != null) {
        buffer.onFrame(FrameType.PLAYER_SCREEN, screenBytes);
      }
    }
    long nowNanos = System.nanoTime();
    if (shadowSystems.due(nowNanos)) {
      var system =
          shadowSystems.sample(
              nowNanos, io.github.thexykril.reizo.fabric.capture.SystemCapture.read());
      if (system != null) {
        buffer.onFrame(FrameType.PLAYER_SYSTEM, system.encode());
      }
    }
    return true;
  }

  private void onDisconnect() {
    // May run on the network thread, and Minecraft drops queued client tasks while disconnecting,
    // so stop directly; stopRecording() is thread-safe.
    capture.onDisconnect();
    if (transferring && !ReplayPlayback.isActive() && session() != null) {
      // A transfer to another server (networks move players this way): keep recording into the
      // next server, which shows up in the replay as a server switch. If it never connects, the
      // recording ends after a while.
      transferring = false;
      transferDeadline = System.currentTimeMillis() + TRANSFER_WAIT_MS;
      LOGGER.info("Transferred to another server; the recording carries on");
      return;
    }
    transferring = false;
    transferDeadline = 0;
    stopRecording();
  }

  private static final long TRANSFER_WAIT_MS = 30_000;
  private volatile boolean transferring;
  private volatile long transferDeadline;

  /** The server is transferring the client to another server (any thread). */
  public static void onTransfer() {
    RecorderClient client = instance;
    if (client != null) {
      client.transferring = true;
    }
  }

  private void stopOnShutdown() {
    CompletableFuture<Path> result = capture.stop();
    if (result != null) {
      try {
        // Give the writer a moment to package the file; if it cannot, recovery handles it.
        result.get(10, java.util.concurrent.TimeUnit.SECONDS);
      } catch (Exception e) {
        LOGGER.warn("Recording not finalized at shutdown; it will be recovered next start", e);
      }
    }
  }

  private void recoverAbandoned() {
    Thread t = new Thread(this::recoverAbandonedNow, "Recorder-Recovery");
    t.setDaemon(true);
    t.start();
  }

  /**
   * Salvages recordings left by a crash or a killed game (working directories without a live owner)
   * and shows a toast when there were any. Blocks; runs on a background thread at startup. Returns
   * how many were recovered.
   */
  public int recoverAbandonedNow() {
    int recovered = 0;
    try {
      List<Path> abandoned = storage.findAbandoned();
      for (Path dir : abandoned) {
        RecordingStorage.RecoveryResult r = storage.recover(dir);
        if (r.recovered()) {
          recovered++;
          LOGGER.info("Recovered recording {} ({} frames)", r.archive(), r.frames());
        } else {
          LOGGER.warn("Could not recover {}: {}", dir, r.problem());
        }
      }
    } catch (IOException e) {
      LOGGER.error("Recording recovery failed", e);
    }
    if (recovered > 0) {
      int count = recovered;
      Minecraft.getInstance()
          .execute(() -> toast("reizo.toast.recovered", Component.literal(String.valueOf(count))));
    }
    return recovered;
  }

  // ---- helpers ----

  private String recordingName(Minecraft mc) {
    if (mc.isLocalServer() && mc.getSingleplayerServer() != null) {
      return mc.getSingleplayerServer().getWorldData().getLevelName();
    }
    ServerData server = mc.getCurrentServer();
    return server != null ? server.name : "recording";
  }

  private void fillMetadata(Minecraft mc, RecordingMetadata meta) {
    meta.minecraftVersion = SharedConstants.getCurrentVersion().name();
    meta.protocolVersion = SharedConstants.getProtocolVersion();
    meta.loader = "fabric";
    meta.modVersion =
        FabricLoader.getInstance()
            .getModContainer(MOD_ID)
            .map(c -> c.getMetadata().getVersion().getFriendlyString())
            .orElse("unknown");
    meta.client = io.github.thexykril.reizo.fabric.compat.OneClientDetection.version()
        .map(v -> "OneClient " + v)
        .orElse(null);
    meta.localPlayerName = mc.getUser().getName();
    meta.localPlayerUuid = String.valueOf(mc.getUser().getProfileId());
    ServerData server = mc.getCurrentServer();
    if (mc.isLocalServer()) {
      meta.serverType = "singleplayer";
      if (config.storeServerName && mc.getSingleplayerServer() != null) {
        meta.serverName = mc.getSingleplayerServer().getWorldData().getLevelName();
      }
    } else {
      meta.serverType = server != null && server.isRealm() ? "realms" : "multiplayer";
      if (config.storeServerName && server != null) {
        meta.serverName = server.ip;
      }
    }
  }

  /** Runs now if on the client thread, otherwise queues it. Queued tasks may be dropped. */
  private static void onClientThread(Runnable task) {
    Minecraft mc = Minecraft.getInstance();
    if (mc.isSameThread()) {
      task.run();
    } else {
      mc.execute(task);
    }
  }

  public static void toast(String titleKey, Component body) {
    Minecraft mc = Minecraft.getInstance();
    if (useOneConfigNotifications()) {
      try {
        io.github.thexykril.reizo.fabric.compat.OneConfigNotifications.send(
            toastKind(titleKey),
            Component.translatable(titleKey).getString(),
            body == null ? null : body.getString());
        return;
      } catch (Throwable t) {
        oneConfigNotificationsFailed(t);
      }
    }
    SystemToast.addOrUpdate(
        mc.getToastManager(),
        SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
        Component.translatable(titleKey),
        body);
  }

  private static boolean oneConfigNotificationsFailed;

  /** Whether messages go to OneConfig's notifications (installed, enabled, and working). */
  public static boolean useOneConfigNotifications() {
    return !oneConfigNotificationsFailed
        && instance != null
        && instance.config.oneConfigNotifications
        && net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("oneconfig");
  }

  /** Disables OneConfig notifications for this session after a failure. */
  public static void oneConfigNotificationsFailed(Throwable t) {
    oneConfigNotificationsFailed = true;
    LOGGER.warn("OneConfig notifications failed; using Minecraft toasts", t);
  }

  /**
   * How a message looks as a OneConfig notification, from its key. The enum is Reizo's own class,
   * so this works without OneConfig.
   */
  public static io.github.thexykril.reizo.fabric.compat.OneConfigNotifications.Kind toastKind(
      String key) {
    if (key.contains("failed") || key.contains("no_ffmpeg")) {
      return io.github.thexykril.reizo.fabric.compat.OneConfigNotifications.Kind.ERROR;
    }
    if (key.contains("not_connected") || key.contains("empty") || key.contains("cancelled")) {
      return io.github.thexykril.reizo.fabric.compat.OneConfigNotifications.Kind.WARNING;
    }
    if (key.endsWith(".saved") || key.endsWith(".done") || key.endsWith(".recovered")) {
      return io.github.thexykril.reizo.fabric.compat.OneConfigNotifications.Kind.SUCCESS;
    }
    return io.github.thexykril.reizo.fabric.compat.OneConfigNotifications.Kind.INFO;
  }
}
