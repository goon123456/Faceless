package com.faceless.client;

import com.faceless.entity.RemainsEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Where every part of a torn body is, this frame. One transform, used to draw the pieces and to
 * aim his hands and tendrils at them, so they always meet exactly.
 *
 * Coordinates going in are player-model pixels (x: the person's left, y: down from the neck,
 * z: toward their back; head top y = -8, waist y = 12, feet y = 24).
 *
 * Bends are defined in the world, the same as on the server (Butcher): a backward lean (positive)
 * tips the top of a piece toward their back, where he stands; a sideways lean (split halves,
 * positive) tips it toward their left.
 */
final class RemainsPose {
    private RemainsPose() {}

    /** 0 while held, rising to 1 as a dropped piece falls flat: tipping as it drops, flat when it lands. */
    static float fall(RemainsEntity e, float partial) {
        return e.tipped(partial);
    }

    /** Hitting the ground: it comes back up off it a few degrees, once or twice, and lies still. */
    private static float thud(RemainsEntity e, float partial) {
        float s = e.sinceLanding(partial);
        return s <= 0f ? 0f : 9f * Math.abs(Ease.ring(s, 0.1f, 0.28f));
    }

    /** Held, and hauled on: it shudders, harder the harder he pulls (drawn fresh every frame, so it never smears). */
    private static float shudder(RemainsEntity e, float partial, int salt) {
        float strain = e.strain(partial);
        if (strain <= 0.001f) return 0f;
        return Ease.shake((e.tickCount + partial) * 1.5f, e.getId() * 13 + salt) * strain;
    }

    /** The backward lean, in degrees. */
    static float back(RemainsEntity e, float partial) {
        RemainsEntity.Part part = e.part();
        boolean split = part == RemainsEntity.Part.LEFT || part == RemainsEntity.Part.RIGHT;
        float held = split ? 0f : Mth.lerp(partial, e.tiltO, e.tiltNow);
        if (e.isHeld()) return held + (split ? 0f : 2.6f * shudder(e, partial, 11));
        float f = fall(e, partial);
        return Mth.lerp(f, split ? 0f : e.releasedTilt, part.fallTo) - Math.signum(part.fallTo) * thud(e, partial);
    }

    /** The sideways lean of a split half, in degrees. */
    static float side(RemainsEntity e, float partial) {
        RemainsEntity.Part part = e.part();
        if (part != RemainsEntity.Part.LEFT && part != RemainsEntity.Part.RIGHT) return 0f;
        if (e.isHeld()) return Mth.lerp(partial, e.tiltO, e.tiltNow) + 1.2f * shudder(e, partial, 11);
        float f = fall(e, partial);
        return e.releasedTilt * (1f - 0.35f * f); // it falls onto its back, legs still apart
    }

    /**
     * Applies the transform from player-model space (pixels / 16) to world space relative to the
     * entity's position. Rotations follow LivingEntityRenderer (180 - yaw, then the model flip).
     */
    static void apply(PoseStack pose, RemainsEntity e, float partial) {
        RemainsEntity.Part part = e.part();
        float fall = fall(e, partial);
        if (e.isHeld()) {
            pose.translate(0.022f * shudder(e, partial, 1), 0.014f * shudder(e, partial, 2), 0.022f * shudder(e, partial, 3));
        }
        pose.mulPose(Axis.YP.rotationDegrees(180f - e.yaw(partial)));
        switch (part) {
            case TOP, BOTTOM -> {
                pose.translate(0, 0.13 * fall, 0);
                pose.mulPose(Axis.XP.rotationDegrees(back(e, partial)));
                pose.translate(0, -0.75, 0); // the pivot is the waist, where it tore
            }
            case BODY -> {
                pose.translate(0, 0.13 * fall, 0);
                pose.mulPose(Axis.XP.rotationDegrees(back(e, partial))); // the pivot is the feet: it folds over
            }
            case HEAD -> {
                pose.translate(0, 0.25 * fall, 0);
                pose.mulPose(Axis.XP.rotationDegrees(back(e, partial)));
                pose.translate(0, -1.5, 0); // the pivot is the neck
            }
            case LEFT, RIGHT -> {
                pose.translate(0, 0.14 * fall, 0);
                pose.mulPose(Axis.XP.rotationDegrees(back(e, partial))); // falls onto its back...
                pose.mulPose(Axis.ZP.rotationDegrees(side(e, partial))); // ...keeping its lean (pivot: the feet), legs apart
            }
        }
        pose.scale(-1f, -1f, 1f);
        pose.translate(0, -1.501, 0);
    }

    /** A point on the body (model pixels), in world space. */
    static Vec3 point(RemainsEntity e, float partial, float px, float py, float pz) {
        PoseStack pose = new PoseStack();
        apply(pose, e, partial);
        Vector3f v = pose.last().pose().transformPosition(new Vector3f(px / 16f, py / 16f, pz / 16f));
        return e.getPosition(partial).add(v.x, v.y, v.z);
    }

    /** Which half of the model a split piece shows: the half that ends up on its own side. */
    static int splitSide(RemainsEntity e) {
        // With the 180 - yaw facing, model +x is the person's left, so the LEFT piece shows x >= 0.
        return e.part() == RemainsEntity.Part.LEFT ? 1 : -1;
    }
}
