package com.faceless.entity;

import com.faceless.haunt.HauntData;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModItems;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;

/**
 * One of his people: not a villager, not a player. Some wear his blank mask and a dark hood; some still look like the
 * hikers and campers they used to be, with his mark drawn on their faces in charcoal. They live in his encampments
 * (world/ProxyCampFeature), and now and then one walks the woods alone at night (haunt/ProxyWanderers).
 *
 * <p>They carry knives. At night, or when you're hurt, or when you come walking into their camp alone, they come for
 * you; they can be fought and killed. If you're one of his (his proxy, or the one he's fixed on), they leave you be,
 * and might even talk.
 */
public class ProxyEntity extends Monster {
    /** Masked: which of the people who were never here (textures/entity/players); else which turned hiker (textures/entity/skins). */
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(ProxyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> MASKED = SynchedEntityData.defineId(ProxyEntity.class, EntityDataSerializers.BOOLEAN);
    public static final String[] HIKERS = {"hiker", "camper", "scout", "jogger", "photographer", "ranger", "student", "fisher", "artist", "woodsman", "runaway"};
    public static final int MASKED_SKINS = 36;
    /** A wanderer goes at dawn (camp people stay). */
    private boolean wanderer;

    public ProxyEntity(EntityType<? extends ProxyEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 24.0)
                .add(Attributes.ATTACK_DAMAGE, 5.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(SKIN, 0);
        builder.define(MASKED, false);
    }

    public int skin() {
        return entityData.get(SKIN);
    }

    public boolean masked() {
        return entityData.get(MASKED);
    }

    public void setWanderer(boolean w) {
        wanderer = w;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, false));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, false));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 0.8));
        goalSelector.addGoal(5, new CampLife(this));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 12f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this, ProxyEntity.class));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, this::prey));
    }

    /** Who they'll come for: not one of his own; and then at night, or when you're hurt, or when you're alone in their camp. */
    private boolean prey(LivingEntity e) {
        if (!(e instanceof ServerPlayer p) || p.isCreative() || p.isSpectator()) return false;
        if (his(p)) return false;
        if (!level().isDay()) return true;
        if (p.getHealth() < p.getMaxHealth() * 0.5f) return true;
        boolean alone = level().getEntitiesOfClass(Player.class, p.getBoundingBox().inflate(24), o -> o != p && !o.isSpectator()).isEmpty();
        return alone && hasRestriction() && p.blockPosition().closerThan(getRestrictCenter(), 14);
    }

    /** One of his: his proxy, or the one he's fixed on. */
    public static boolean his(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        return d.proxy || com.faceless.haunt.Obsession.isBeloved(p);
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        if (target instanceof ServerPlayer p && his(p)) return false;
        return super.canAttack(target);
    }

    @Nullable
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason, @Nullable SpawnGroupData data) {
        SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data);
        dress(level.getRandom().nextBoolean(), level.getRandom().nextInt(64));
        return out;
    }

    /** What they look like: masked and hooded, or a hiker with his mark on their face; {@code which} picks the face. */
    public void dress(boolean masked, int which) {
        entityData.set(MASKED, masked);
        entityData.set(SKIN, Math.floorMod(which, masked ? MASKED_SKINS : HIKERS.length));
        if (masked) {
            // the same mask his players wear, on the face; and a hood
            setItemSlot(EquipmentSlot.HEAD, new ItemStack(ModItems.MASK.get()));
            setDropChance(EquipmentSlot.HEAD, 0.08f);
            setItemSlot(EquipmentSlot.CHEST, new ItemStack(ModItems.HOOD.get()));
            setDropChance(EquipmentSlot.CHEST, 0.05f);
        } else {
            setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        }
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.KNIFE.get()));
        setDropChance(EquipmentSlot.MAINHAND, 0.1f);
    }

    private static final String[] TALK = {"he's watching you too.", "we keep the trees for him.", "don't go out past the fire after dark.",
            "you smell like him. good.", "the others will find you. they always do.", "he likes you. i can tell."};

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer p && his(p) && getTarget() == null) {
            p.sendSystemMessage(Component.literal("<???> " + TALK[getRandom().nextInt(TALK.length)]).withStyle(net.minecraft.ChatFormatting.GRAY));
            getLookControl().setLookAt(p);
            return InteractionResult.SUCCESS;
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        // a wanderer goes back into the trees at dawn, if nobody's looking
        if (!level().isClientSide && wanderer && level().isDay() && tickCount % 40 == 0 && getTarget() == null
                && level().getNearestPlayer(this, 32) == null) discard();
    }

    @Override
    public boolean removeWhenFarAway(double dist) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Skin", skin());
        tag.putBoolean("Masked", masked());
        tag.putBoolean("Wanderer", wanderer);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(SKIN, tag.getInt("Skin"));
        entityData.set(MASKED, tag.getBoolean("Masked"));
        wanderer = tag.getBoolean("Wanderer");
    }

    /** One of them, dressed, at {@code at}, living round {@code home} (if not null). */
    /**
     * Life at the camp, by day: they gather round the fire and stand looking into it, go to the crates, carve at a
     * log. (At night, and when someone walks in, they have other things to do.)
     */
    static final class CampLife extends net.minecraft.world.entity.ai.goal.Goal {
        private final ProxyEntity me;
        private BlockPos spot;
        private int stay;
        private boolean carving;

        CampLife(ProxyEntity me) {
            this.me = me;
            setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        private boolean day() {
            long t = me.level().getDayTime() % 24000L;
            return t < 12500 || t > 23500;
        }

        @Override
        public boolean canUse() {
            if (me.wanderer || !me.hasRestriction() || me.getTarget() != null || !day() || me.getRandom().nextInt(80) != 0) return false;
            BlockPos fire = me.getRestrictCenter();
            var r = me.getRandom();
            carving = r.nextInt(4) == 0;
            double a = r.nextDouble() * Math.PI * 2, d = carving ? 3 + r.nextDouble() : 2 + r.nextDouble();
            spot = fire.offset((int) Math.round(Math.cos(a) * d), 0, (int) Math.round(Math.sin(a) * d));
            stay = 200 + r.nextInt(500);
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return stay > 0 && me.getTarget() == null && day();
        }

        @Override
        public void start() {
            me.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.6);
        }

        @Override
        public void tick() {
            BlockPos fire = me.getRestrictCenter();
            if (me.distanceToSqr(spot.getX() + 0.5, me.getY(), spot.getZ() + 0.5) > 2.5) {
                if (me.getNavigation().isDone()) me.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.6);
                return;
            }
            me.getNavigation().stop();
            stay--;
            me.getLookControl().setLookAt(fire.getX() + 0.5, fire.getY() + (carving ? 0.2 : 0.6), fire.getZ() + 0.5);
            if (carving && me.tickCount % 25 == 0) {
                // whittling at a stick, shavings at their feet
                me.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                if (me.level() instanceof ServerLevel sl) {
                    sl.sendParticles(new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM,
                            new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK)), me.getX(), me.getY() + 1.0, me.getZ(), 3, 0.1, 0.1, 0.1, 0.02);
                    if (me.getRandom().nextInt(3) == 0) sl.playSound(null, me.blockPosition(), net.minecraft.sounds.SoundEvents.AXE_STRIP,
                            net.minecraft.sounds.SoundSource.HOSTILE, 0.25f, 1.6f);
                }
            }
        }

        @Override
        public void stop() {
            spot = null;
        }
    }

    public static ProxyEntity make(ServerLevel level, BlockPos at, @Nullable BlockPos home) {
        ProxyEntity e = com.faceless.registry.ModEntities.PROXY.get().create(level);
        if (e == null) return null;
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360f, 0f);
        e.dress(level.getRandom().nextBoolean(), level.getRandom().nextInt(64));
        if (home != null) e.restrictTo(home, 16);
        return e;
    }
}
