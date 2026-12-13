/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import io.github.thexykril.reizo.core.format.PlayerScreenState;
import io.github.thexykril.reizo.fabric.RecorderClient;
import io.github.thexykril.reizo.fabric.capture.HudSampler;
import io.github.thexykril.reizo.fabric.capture.ScreenSampler;
import io.github.thexykril.reizo.fabric.compat.Compat;
import io.github.thexykril.reizo.fabric.export.ExportSession;
import io.github.thexykril.reizo.fabric.mixin.MenuScreensAccessor;
import io.github.thexykril.reizo.fabric.playback.ReplayCamera;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import io.github.thexykril.reizo.fabric.playback.ReplayServer;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Draws the inventory or container screen the recorded player had open while the replay camera is
 * in POV. The screen is the game's own screen class, built with the recorded player's slots and
 * drawn with the recorded mouse position, so it looks exactly like the vanilla one (including the
 * hovered slot, its tooltip and the stack on the cursor). It is never opened: it takes no input and
 * the viewer keeps control of the replay. Shown in exports like the player HUD.
 */
public final class PlayerScreenOverlay {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Replay");

  private static PlayerScreenState built;
  private static Player builtFor;
  private static AbstractContainerScreen<?> screen;
  private static byte[] slotsFrom;
  private static List<ItemStack> slots = List.of();
  private static Object offersFrom;
  private static int builtWidth;
  private static long framesShown;
  private static long framesDrawn;
  private static String lastError;
  private static int builtHeight;

  private PlayerScreenOverlay() {}

  /**
   * Whether the recorded screen is drawn where the game draws an open screen (after the HUD, see
   * {@code GuiScreenSlotMixin}) rather than as part of the HUD.
   */
  //? if >=26.3 {
  /*private static final boolean IN_SCREEN_SLOT = true;
  *///?} else {
  private static final boolean IN_SCREEN_SLOT = false;
  //?}

  /** Whether the recorded screen takes the open screen's place this frame (it covers the HUD). */
  public static boolean drawnAsScreen() {
    Minecraft mc = Minecraft.getInstance();
    // The export's render screen is drawn over the captured picture, so the recorded screen still
    // takes the open screen's place under it (it was missing from 26.3 videos, 2026-12-06).
    return IN_SCREEN_SLOT
        && (mc.screen == null || ExportSession.isRenderScreen(mc.screen))
        && visible(mc);
  }

  /** Draws the recorded screen in the open screen's place, then the replay bar over it. */
  public static void renderInScreenSlot(GuiGraphics g, float partialTick) {
    if (!drawnAsScreen()) {
      return;
    }
    render(g, partialTick);
    // The replay's own controls stay usable above the recorded player's screen.
    g.nextStratum();
    ReplayHud.renderOver(g);
  }

  public static void register() {
    if (IN_SCREEN_SLOT) {
      return;
    }
    HudElementRegistry.attachElementAfter(
        Identifier.fromNamespaceAndPath(RecorderClient.MOD_ID, "player_hud"),
        Identifier.fromNamespaceAndPath(RecorderClient.MOD_ID, "player_screen"),
        //? if >=26.4 {
        /*graphics ->
            render(
                graphics,
                net.minecraft.client.Minecraft.getInstance()
                    .getDeltaTracker()
                    .getGameTimeDeltaPartialTick(false)));
        *///?} else {
        (graphics, tickCounter) -> render(graphics, tickCounter.getGameTimeDeltaPartialTick(false)));
        //?}
  }

  /** The recorded player, when {@code screen} is the replayed inventory screen; else null. */
  public static LivingEntity entityFor(Object screen) {
    return screen != null && screen == PlayerScreenOverlay.screen ? builtFor : null;
  }

  /** Whether a recorded screen is drawn this frame. */
  public static boolean visible(Minecraft mc) {
    ReplayServer server = ReplayPlayback.current();
    PlayerScreenState state = server == null ? null : server.screen();
    return state != null
        && state.open()
        && state.items() != null
        && ReplayCamera.povOfRecordedPlayer()
        // Leaving the view, the HUD goes before the camera starts moving out of the head.
        && !io.github.thexykril.reizo.fabric.playback.CameraBlend.glidingOutOfPov()
        && RecorderClient.get().config().showPlayerScreens
        && (!Compat.hudHidden(mc) || ExportSession.isExporting())
        && !(mc.screen instanceof EditorView)
        && recordedPlayer(mc) != null;
  }

  /** The replayed screen being drawn, or null. For tests. */
  public static AbstractContainerScreen<?> current() {
    return screen;
  }

  private static void render(GuiGraphics g, float partialTick) {
    Minecraft mc = Minecraft.getInstance();
    if (ReplayPlayback.current() == null) {
      screen = null; // let go of the last replay's world
      builtFor = null;
      built = null;
    }
    if (!visible(mc) || mc.getConnection() == null) {
      return;
    }
    framesShown++;
    PlayerScreenState state = ReplayPlayback.current().screen();
    Player player = recordedPlayer(mc);
    int width = g.guiWidth();
    int height = g.guiHeight();
    RegistryAccess access = mc.getConnection().registryAccess();
    try {
      if (screen == null || !state.sameScreen(built) || player != builtFor) {
        build(mc, state, player, access);
      }
      if (screen == null) {
        return;
      }
      if (width != builtWidth || height != builtHeight) {
        screen.init(width, height);
        builtWidth = width;
        builtHeight = height;
      }
      if (state.items() != slotsFrom) {
        slotsFrom = state.items();
        slots = HudSampler.decodeItems(state.items(), access);
      }
      // Fill every frame: the menu shares the recorded player's inventory, which the replay's own
      // packets (held items, armour) also write to; filling only on a change let them flicker.
      fill(screen.getMenu(), slots);
      if (screen.getMenu() instanceof net.minecraft.world.inventory.MerchantMenu merchant) {
        trades(merchant, ReplayPlayback.current().merchantOffers());
      }
      // The mouse was sampled once a tick; it glides between samples, the pointer to the sub-pixel.
      ReplayServer server = ReplayPlayback.current();
      float[] mouse = server.screenMouse().at(server.replayTimeMs());
      float fx = mouse != null ? mouse[0] : state.mouseX();
      float fy = mouse != null ? mouse[1] : state.mouseY();
      int mouseX = (int) Math.floor(fx * width);
      int mouseY = (int) Math.floor(fy * height);
      draw(screen, g, mouseX, mouseY, partialTick);
      cursor(g, fx * width, fy * height, mc.getWindow().getGuiScale());
      framesDrawn++;
    } catch (RuntimeException e) {
      // A screen that needs more than the replay has (a mod's menu, say): show none.
      if (!String.valueOf(e).equals(lastError)) {
        LOGGER.warn("Could not draw the recorded screen {}", state, e);
      }
      lastError = String.valueOf(e);
      screen = null;
      built = state;
      builtFor = player;
    }
  }

  /** Frames the recorded screen should have shown, and was drawn on; for tests. */
  public static long[] frames() {
    return new long[] {framesShown, framesDrawn};
  }

  /** The last error drawing the recorded screen, or null; for tests. */
  public static String lastError() {
    return lastError;
  }

  /** The classic arrow pointer: X outline, O fill, rows top to bottom. */
  private static final String[] ARROW = {
    "X", "XX", "XOX", "XOOX", "XOOOX", "XOOOOX", "XOOOOOX", "XOOOOOOX", "XOOOOOOOX", "XOOOOOOOOX",
    "XOOOOOOOOOX", "XOOOOOOXXXXX", "XOOOXOOX", "XOOXXOOX", "XOX XOOX", "XX   XOOX", "X     XOOX",
    "      XOOX", "       XX"
  };

  private static io.github.thexykril.reizo.core.util.XCursor.Image pointer;
  private static boolean pointerLoaded;

  /** The desktop's own pointer (its cursor theme on Linux), or null to draw the classic arrow. */
  private static io.github.thexykril.reizo.core.util.XCursor.Image pointer() {
    if (!pointerLoaded) {
      pointerLoaded = true;
      try {
        if (System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("linux")) {
          pointer = io.github.thexykril.reizo.core.util.XCursor.desktopPointer(System.getenv());
        }
      } catch (RuntimeException e) {
        LOGGER.debug("Could not read the desktop's cursor theme", e);
      }
    }
    return pointer;
  }

  /**
   * The recorded mouse pointer over the screen: the desktop's own pointer at its real size when its
   * theme can be read, else a system-style arrow about the size of the real one.
   */
  private static void cursor(GuiGraphics g, float x, float y, double guiScale) {
    g.nextStratum();
    var image = pointer();
    g.pose().pushMatrix();
    g.pose().translate(x, y);
    if (image != null) {
      float size = (float) (1 / Math.max(1, guiScale));
      g.pose().scale(size, size);
      g.pose().translate(-image.xHot(), -image.yHot());
      int[] px = image.argb();
      int w = image.width();
      for (int row = 0; row < image.height(); row++) {
        int col = 0;
        while (col < w) {
          int c = px[row * w + col];
          int end = col + 1;
          while (end < w && px[row * w + end] == c) {
            end++;
          }
          if ((c >>> 24) != 0) {
            g.fill(col, row, end, row + 1, c);
          }
          col = end;
        }
      }
      g.pose().popMatrix();
      return;
    }
    float size = (float) (1.5 / Math.max(1, guiScale));
    g.pose().scale(size, size);
    for (int row = 0; row < ARROW.length; row++) {
      String line = ARROW[row];
      for (int col = 0; col < line.length(); col++) {
        char c = line.charAt(col);
        if (c == 'X') {
          g.fill(col, row, col + 1, row + 1, 0xFF000000);
        } else if (c == 'O') {
          g.fill(col, row, col + 1, row + 1, 0xFFFFFFFF);
        }
      }
    }
    g.pose().popMatrix();
  }

  /** Set while a recorded screen draws on 26.4, which reads the pointer from the graphics. */
  public static boolean drawingRecorded;

  public static int recordedMouseX;
  public static int recordedMouseY;

  private static void draw(Screen s, GuiGraphics g, int x, int y, float partialTick) {
    // The screen draws its own background, as when the player had it open: the game's in-game
    // shade, without a blur. Adding a blur and a second shade here made it darker than the game's
    // and flickered against blur mods.
    //? if >=26.4 {
    /*recordedMouseX = x;
    recordedMouseY = y;
    drawingRecorded = true;
    try {
      s.renderWithTooltipAndSubtitles(g);
    } finally {
      drawingRecorded = false;
    }
    *///?} else {
    s.renderWithTooltipAndSubtitles(g, x, y, partialTick);
    //?}
  }

  /** A trading screen's offers, from the last trades the server sent the recorded player. */
  private static void trades(
      net.minecraft.world.inventory.MerchantMenu menu,
      net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket p) {
    if (p == null || p == offersFrom) {
      return;
    }
    offersFrom = p;
    menu.setOffers(p.getOffers());
    menu.setXp(p.getVillagerXp());
    menu.setMerchantLevel(p.getVillagerLevel());
    menu.setShowProgressBar(p.showProgress());
    menu.setCanRestock(p.canRestock());
  }

  private static void fill(AbstractContainerMenu menu, List<ItemStack> stacks) {
    if (stacks.isEmpty()) {
      return;
    }
    List<ItemStack> slots = stacks.subList(0, stacks.size() - 1);
    if (slots.size() != menu.slots.size()) {
      return; // recorded with a different menu layout
    }
    menu.initializeContents(menu.getStateId(), slots, stacks.get(stacks.size() - 1));
  }

  @SuppressWarnings({"unchecked", "rawtypes"})
  private static void build(
      Minecraft mc, PlayerScreenState state, Player player, RegistryAccess access) {
    built = state;
    builtFor = player;
    slotsFrom = null;
    slots = List.of();
    offersFrom = null;
    screen = null;
    if (state.kind() == PlayerScreenState.CONTAINER) {
      MenuType type = BuiltInRegistries.MENU.getValue(Identifier.tryParse(state.menuType()));
      MenuScreens.ScreenConstructor constructor =
          type == null ? null : MenuScreensAccessor.reizo$getConstructor(type);
      if (constructor == null) {
        return;
      }
      AbstractContainerMenu menu = type.create(0, player.getInventory());
      screen =
          (AbstractContainerScreen<?>)
              constructor.create(
                  menu, player.getInventory(), ScreenSampler.decodeTitle(state.title(), access));
    } else {
      screen = new InventoryScreen(player);
    }
    builtWidth = 0;
    builtHeight = 0;
  }

  private static Player recordedPlayer(Minecraft mc) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || mc.level == null || server.view() == null) {
      return null;
    }
    return mc.level.getEntity(server.view().recordedEntityId()) instanceof Player p ? p : null;
  }
}
