package io.github.thexykril.reizo.fabric.capture;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.BlockAttachedEntity;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.Block;

/**
 * Spawn packets for entities the client already has, built the way the server builds them. The
 * packet's data field means something per type (a facing, a block state, an owner), and paintings
 * and item frames are placed by their block position, so a generic packet is not enough: a
 * painting with data 0 faces down, which the client rejects and disconnects over.
 */
public final class SpawnPackets {
  private SpawnPackets() {}

  /** The spawn packet a server would send for {@code e}. */
  public static ClientboundAddEntityPacket of(Entity e) {
    if (e instanceof BlockAttachedEntity attached) {
      int data = e instanceof HangingEntity h ? h.getDirection().get3DDataValue() : 0;
      return new ClientboundAddEntityPacket(e, data, attached.getPos());
    }
    return new ClientboundAddEntityPacket(
        e.getId(),
        e.getUUID(),
        e.getX(),
        e.getY(),
        e.getZ(),
        e.getXRot(),
        e.getYRot(),
        e.getType(),
        data(e),
        e.getDeltaMovement(),
        e.getYHeadRot());
  }

  private static int data(Entity e) {
    if (e instanceof FallingBlockEntity falling) {
      return Block.getId(falling.getBlockState());
    }
    if (e instanceof Projectile projectile) {
      Entity owner = projectile.getOwner();
      return owner == null ? 0 : owner.getId();
    }
    if (e instanceof Warden warden) {
      return warden.hasPose(Pose.EMERGING) ? 1 : 0;
    }
    return 0;
  }

  /** How far a painting's or item frame's centre sits from its block's centre, toward the wall. */
  private static final double HANGING_INSET = 0.46875;

  /**
   * Repairs a painting or item frame spawn written by Reizo builds before 2026-12-01, which sent
   * the entity's centre and data 0 (facing down). The facing is read back from where the centre
   * sits in its block. Returns the packet unchanged when it needs no repair, or null when it cannot
   * be repaired and must be dropped.
   */
  public static ClientboundAddEntityPacket repairHanging(ClientboundAddEntityPacket p) {
    EntityType<?> type = p.getType();
    boolean painting = type == EntityType.PAINTING;
    if (!painting && type != EntityType.ITEM_FRAME && type != EntityType.GLOW_ITEM_FRAME) {
      return p;
    }
    // Servers send these at their block position, in whole numbers.
    if (isWhole(p.getX()) && isWhole(p.getY()) && isWhole(p.getZ())) {
      return p;
    }
    Direction facing = facingFromCentre(p.getX(), p.getY(), p.getZ(), painting);
    if (facing == null) {
      return null;
    }
    double x = p.getX() + facing.getStepX() * HANGING_INSET;
    double y = p.getY() + facing.getStepY() * HANGING_INSET;
    double z = p.getZ() + facing.getStepZ() * HANGING_INSET;
    if (painting) {
      // A painting with an even width or height has its centre on a block edge, half a block
      // along the wall (counter-clockwise) and up from its block's centre.
      Direction along = facing.getCounterClockWise();
      if (along.getAxis() == Direction.Axis.X ? isWhole(x) : isWhole(z)) {
        x -= along.getStepX() * 0.5;
        z -= along.getStepZ() * 0.5;
      }
      if (isWhole(y)) {
        y -= 0.5;
      }
    }
    BlockPos pos = BlockPos.containing(x, y, z);
    return new ClientboundAddEntityPacket(
        p.getId(),
        p.getUUID(),
        pos.getX(),
        pos.getY(),
        pos.getZ(),
        p.getXRot(),
        p.getYRot(),
        type,
        facing.get3DDataValue(),
        p.getMovement(),
        p.getYHeadRot());
  }

  private static Direction facingFromCentre(double x, double y, double z, boolean horizontalOnly) {
    double near = 0.5 - HANGING_INSET;
    double far = 0.5 + HANGING_INSET;
    if (close(frac(x), near)) return Direction.EAST;
    if (close(frac(x), far)) return Direction.WEST;
    if (close(frac(z), near)) return Direction.SOUTH;
    if (close(frac(z), far)) return Direction.NORTH;
    if (!horizontalOnly) {
      if (close(frac(y), near)) return Direction.UP;
      if (close(frac(y), far)) return Direction.DOWN;
    }
    return null;
  }

  private static boolean isWhole(double v) {
    return v == Math.floor(v);
  }

  private static double frac(double v) {
    return v - Math.floor(v);
  }

  private static boolean close(double a, double b) {
    return Math.abs(a - b) < 1e-4;
  }
}
