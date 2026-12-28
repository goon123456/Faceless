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
import net.minecraft.util.Mth;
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
import net.minecraft.world.phys.Vec3;

/**
 * One of his people: not a villager, not a player. Some wear his blank mask and a dark hood; some still look like the
 * hikers and campers they used to be, with his mark drawn on their faces in charcoal. They live in his encampments
 * (world/ProxyCampFeature), and now and then one walks the woods alone at night (haunt/ProxyWanderers).
 *
 * <p>They carry knives, and they come for anyone they see, day or night, whether or not that someone has touched
 * them; they can be fought and killed. If you're one of his (his proxy, or the one he's fixed on), they leave you be,
 * and might even talk. Hit one of them all the same and it depends who you are: a proxy like them gets the knife
 * back, from every one of them near enough to see it (until they've killed you, or you've kept your hands off them
 * for a couple of minutes); his favorite, or the one he's fixed on, they wouldn't dare touch: they cringe and say
 * sorry, for whatever it was they did.
 *
 * <p>No two carry themselves alike: each has a manner (how they stand, walk and come for you: see {@link #manner()},
 * and client/ProxyPose for what it looks like), a height of their own, and things they do with their hands at camp.
 */
public class ProxyEntity extends Monster {
    /** Masked: which of the people who were never here (textures/entity/players); else which turned hiker (textures/entity/skins). */
    private static final EntityDataAccessor<Integer> SKIN = SynchedEntityData.defineId(ProxyEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> MASKED = SynchedEntityData.defineId(ProxyEntity.class, EntityDataSerializers.BOOLEAN);
    public static final String[] HIKERS = {"hiker", "camper", "scout", "jogger", "photographer", "ranger", "student", "fisher", "artist", "woodsman", "runaway"};
    public static final int MASKED_SKINS = 36;

    /**
     * How they carry themselves. PROWL: bent low, long slow steps. TWITCH: head on one side, jerking, quick stiff steps.
     * LIMP: drags a leg, holds their side. DRIFT: loose as a sleepwalker, swaying, head lolling. RIGID: bolt upright
     * and dead still, walks without a sway or a swing. BOLT: restless on their feet, runs bent right over.
     */
    public static final int PROWL = 0, TWITCH = 1, LIMP = 2, DRIFT = 3, RIGID = 4, BOLT = 5, MANNERS = 6;
    /** How fast each manner gets about, against the usual. (A dragged leg is slow; the restless ones are a shade quicker.) */
    private static final double[] PACE = {0.94, 1.0, 0.9, 0.96, 1.0, 1.03};
    private static final EntityDataAccessor<Integer> MANNER = SynchedEntityData.defineId(ProxyEntity.class, EntityDataSerializers.INT);

    /** What they're doing with themselves at camp: nothing, hands out to the fire, sat whittling a stick, sat on the ground; or keeping low. */
    public static final byte NOTHING = 0, WARMING = 1, CARVING = 2, SITTING = 3, CROUCHING = 4;
    private static final EntityDataAccessor<Byte> DOING = SynchedEntityData.defineId(ProxyEntity.class, EntityDataSerializers.BYTE);
    /** Which of the named ones this is (see {@link NamedProxy}); 0 for nobody in particular. */
    private static final EntityDataAccessor<Integer> WHO = SynchedEntityData.defineId(ProxyEntity.class, EntityDataSerializers.INT);
    /** (To everyone watching: the knife goes down the stick now.) */
    private static final byte STROKE = 110;
    /** (To everyone watching: they cringe from the one who hit them, and say sorry.) */
    private static final byte SORRY = 111;
    /** (To everyone watching: a nod, a shake of the head, a shrug, a wave, pointing at what they're looking at, come on, here you are.) */
    public static final byte NOD = 112, SHAKE = 113, SHRUG = 114, WAVE = 115, POINT = 116, BECKON = 117, OFFER = 118;

    /** How long they hold it against one of their own who hit them (from the last blow). */
    public static final int GRUDGE_TICKS = 2400;
    /** His own who've hit one of them, and until when (by the world's clock) all of them hold it against that one. */
    private static final java.util.Map<java.util.UUID, Long> GRUDGES = new java.util.HashMap<>();

    // What a watcher's game keeps of them, to draw them by (only ever counted there): how far into each of these they
    // are, 0..1, now and a tick ago; and when (by their own age) they last saw someone to go for, and last cut the stick.
    public float hunt, huntO, sit, sitO, warm, warmO, carve, carveO;
    public int noticedAt = -1000, strokeAt = -1000, sorryAt = -1000, gestureAt = -1000;
    public byte gesture;
    public float crouch, crouchO;
    /** Until when (by their own age) they stand there being sorry, to whom, and when they last said so. */
    private int sorryUntil, sorrySaidAt = -1000, sorryLine;
    @Nullable
    private java.util.UUID sorryTo;
    /** A wanderer goes at dawn (camp people stay). */
    private boolean wanderer;
    /** One of the named ones: what it keeps in its head (only where the world is really run; null for anyone else). */
    @Nullable
    private Named named;

    /**
     * Coming for someone and getting nowhere: for how long, and where they were when they last got anywhere. Then, for
     * a while ({@code pressing}), they stop waiting on a way round and go straight at them; {@code climbing}: hauling
     * themselves up a ledge, to this height and this way.
     */
    private int stalled, pressing, climbing;
    private Vec3 stalledAt = Vec3.ZERO;
    private double climbTo, climbX, climbZ;

    public ProxyEntity(EntityType<? extends ProxyEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        // they're people: a shut door is nothing to them (see OpenDoorGoal below, which needs this to do anything)
        if (getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation ground) ground.setCanOpenDoors(true);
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
        builder.define(MANNER, 0);
        builder.define(DOING, NOTHING);
        builder.define(WHO, 0);
    }

    /** Which of the named ones this is, or null (nobody in particular). */
    @Nullable
    public NamedProxy who() {
        return NamedProxy.byId(entityData.get(WHO));
    }

    /** What a named one keeps in its head (null for an ordinary one, and for anyone only watching). */
    @Nullable
    public Named named() {
        return named;
    }

    /**
     * This is one of the named ones from now on: their face, what they carry, how they stand and move, and ten times
     * the life in them. (Who's allowed to be about is haunt/NamedProxies' business, not this.)
     */
    public void become(NamedProxy who) {
        entityData.set(WHO, who.id);
        entityData.set(MASKED, false);
        entityData.set(SKIN, 0);
        setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        setItemSlot(EquipmentSlot.MAINHAND, who.weapon == null ? ItemStack.EMPTY : trophy(who, who.weapon.get()));
        setItemSlot(EquipmentSlot.OFFHAND, who.offhand == null ? ItemStack.EMPTY : trophy(who, who.offhand.get()));
        // (what they carry is yours if you can take it off them: all but the gun)
        setDropChance(EquipmentSlot.MAINHAND, who.weapon != null && who.weapon.get() == ModItems.PISTOL.get() ? 0f : 2f);
        setDropChance(EquipmentSlot.OFFHAND, 2f);
        setManner(who.manner);
        set(Attributes.SCALE, who.scale);
        set(Attributes.MAX_HEALTH, who.health);
        set(Attributes.ATTACK_DAMAGE, who.damage);
        set(Attributes.FOLLOW_RANGE, who.way == NamedProxy.Way.SENT ? 64 : 40);
        set(Attributes.KNOCKBACK_RESISTANCE, who.has(Named.NO_PAIN) ? 1.0 : 0.3);
        setHealth(who.health);
        setCustomName(Component.literal(who.name));
        wanderer = false;
        xpReward = 80;
        if (!level().isClientSide) named = new Named(this, who);
    }

    private void set(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> which, double value) {
        var a = getAttribute(which);
        if (a != null) a.setBaseValue(value);
    }

    /** What one of the named ones carries, as it'll be when it's lying on the ground after: with their name on it. */
    private ItemStack trophy(NamedProxy who, net.minecraft.world.item.Item item) {
        ItemStack s = new ItemStack(item);
        if (who.weaponName == null || who.weapon == null || who.weapon.get() != item) return s;
        s.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                Component.literal(who.weaponName).withStyle(st -> st.withItalic(false).withColor(net.minecraft.ChatFormatting.DARK_RED)));
        s.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(java.util.List.of(
                Component.literal("Taken from " + who.name + ".").withStyle(st -> st.withItalic(false).withColor(net.minecraft.ChatFormatting.GRAY)))));
        level().registryAccess().lookup(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .flatMap(reg -> reg.get(net.minecraft.world.item.enchantment.Enchantments.SHARPNESS)).ifPresent(sharp -> s.enchant(sharp, 3));
        s.set(net.minecraft.core.component.DataComponents.ENCHANTMENT_GLINT_OVERRIDE, false); // (it's a pipe, not a wand)
        return s;
    }

    /** How they carry themselves: one of {@link #PROWL} .. {@link #BOLT}. */
    public int manner() {
        return Math.floorMod(entityData.get(MANNER), MANNERS);
    }

    public void setManner(int manner) {
        entityData.set(MANNER, Math.floorMod(manner, MANNERS));
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        NamedProxy who = who();
        if (speed != null) speed.setBaseValue(0.3 * (who != null ? who.speed : PACE[manner()]));
    }

    /** What they're doing at camp: one of {@link #NOTHING} .. {@link #SITTING}. */
    public byte doing() {
        return entityData.get(DOING);
    }

    public void setDoing(byte doing) {
        if (doing() == doing) return;
        entityData.set(DOING, doing);
        // (something to whittle, while they whittle)
        if (who() != null) return; // (the named ones have their own things to hold)
        setItemSlot(EquipmentSlot.OFFHAND, doing == CARVING ? new ItemStack(net.minecraft.world.item.Items.STICK) : ItemStack.EMPTY);
        setDropChance(EquipmentSlot.OFFHAND, 0f);
    }

    /** Something they do with their hands, or their head: one of {@link #NOD} .. {@link #OFFER}. */
    public void gesture(byte which) {
        if (!level().isClientSide && isAlive()) level().broadcastEntityEvent(this, which);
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
        goalSelector.addGoal(1, new OpenDoorGoal(this, true) {
            @Override
            public void stop() {
                // (they don't shut it after them, unless it's their own)
                if (named != null && named.home() != null && getTarget() == null) super.stop();
            }
        });
        goalSelector.addGoal(1, new Named.Hold(this));
        goalSelector.addGoal(2, new Duel(this));
        goalSelector.addGoal(3, new Errand.Run(this));
        goalSelector.addGoal(3, new Beside(this));
        goalSelector.addGoal(3, new AtHome.Life(this));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 0.8));
        goalSelector.addGoal(5, new CampLife(this));
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.7));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 12f));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this, ProxyEntity.class));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false, this::wants));
    }

    /** Who they'll come for: anyone they see who isn't one of his own (or is, and has hit one of them). Day or night; hit first or not. */
    public boolean wants(LivingEntity e) {
        if (!(e instanceof ServerPlayer p) || p.isCreative() || p.isSpectator()) return false;
        if (named != null && named.tame()) return named.company() == null && named.quarry(p) && !his(p); // (on a job with one of his: nobody but who they were sent for)
        if (named != null && named.home() != null && !named.home().after(p)) return false; // (at home, with no idea anybody's there)
        if (com.faceless.haunt.Bonds.holds(p, who())) return false; // (not that one. not any more, or not tonight)
        if (com.faceless.haunt.Captured.held(p) && (com.faceless.haunt.Captured.shutIn(p) || named == null || named.home() == null)) return false; // (they've got that one already)
        return !his(p) || grudge(p);
    }

    /** One of his: his proxy, or the one he's fixed on (or him, played by someone). */
    public static boolean his(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        return d.proxy && !com.faceless.haunt.Bonds.defying(p) || com.faceless.haunt.Obsession.isBeloved(p) || com.faceless.haunt.HimMode.active(p);
    }

    /** One of his they wouldn't dare touch, whatever that one does to them: his favorite, or the one he's fixed on (or him). */
    public static boolean dear(ServerPlayer p) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        return d.proxy && com.faceless.haunt.Favorite.is(d) || com.faceless.haunt.Obsession.isBeloved(p) || com.faceless.haunt.HimMode.active(p);
    }

    /** One of his own who hit one of them, not long ago: they've all turned on that one. */
    public static boolean grudge(ServerPlayer p) {
        Long until = GRUDGES.get(p.getUUID());
        if (until == null) return false;
        if (until > p.level().getGameTime() && !dear(p)) return true;
        GRUDGES.remove(p.getUUID());
        return false;
    }

    /** It's settled (they've killed that one), or it never happened. */
    public static void forgive(ServerPlayer p) {
        GRUDGES.remove(p.getUUID());
    }

    /** Stood there being sorry, just now, to someone who hit them. */
    public boolean sorry() {
        return tickCount < sorryUntil;
    }

    @Override
    public boolean canAttack(LivingEntity target) {
        if (target instanceof ServerPlayer p && (his(p) && !grudge(p) || named != null && named.with(p) || com.faceless.haunt.Bonds.holds(p, who()))) return false;
        return super.canAttack(target);
    }

    private static final String[] SORRY_LINES = {"sorry. sorry. whatever i did, i'm sorry.", "i'm sorry. was it the fire? i'll put it out.",
            "i didn't mean it, whatever it was. i'm sorry.", "please. i'm sorry. tell me what i did and i won't do it again.",
            "sorry. i'll keep out of your way. i'm sorry.", "i'm sorry. don't tell him. please don't tell him.",
            "if i took something of yours i'll give it back. i'm sorry.", "i'm sorry. i shouldn't have looked at you."};
    private static final String[] TURNED_LINES = {"we were told to leave you alone. not now.", "he'll hear what you did.", "you cut one of us. we cut back."};

    @Override
    public boolean hurt(net.minecraft.world.damagesource.DamageSource source, float amount) {
        if (named != null && named.who.has(Named.FIRE) && source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) return false;
        if (named != null && !level().isClientSide && source.getEntity() instanceof ServerPlayer p && (named.with(p) || com.faceless.haunt.Bonds.holds(p, who()) && getTarget() != p)
                && !dear(p) && named.letsItGo(p)) return false;
        if (named != null && !level().isClientSide && source.getEntity() instanceof ProxyEntity other && other.who() != null && getHealth() - amount < getMaxHealth() * 0.3f) {
            named.beaten(other);
            return false;
        }
        boolean landed = super.hurt(source, amount);
        if (landed && named != null) named.onHurt(source);
        if (landed && level() instanceof ServerLevel level && source.getEntity() instanceof ServerPlayer p && !p.isSpectator() && his(p)) struckByOneOfHis(level, p);
        return landed;
    }

    /** One of his own has hit them. His favorite (or the one he's fixed on): they say sorry. Anyone else of his: they all go for that one. */
    private void struckByOneOfHis(ServerLevel level, ServerPlayer p) {
        if (dear(p)) {
            setTarget(null);
            getNavigation().stop();
            sorryUntil = tickCount + 50;
            sorryTo = p.getUUID();
            level.broadcastEntityEvent(this, SORRY);
            if (isAlive() && tickCount - sorrySaidAt >= 50) {
                sorrySaidAt = tickCount;
                // (not the same thing twice running)
                sorryLine = (sorryLine + 1 + getRandom().nextInt(SORRY_LINES.length - 1)) % SORRY_LINES.length;
                p.sendSystemMessage(Component.literal("<???> " + SORRY_LINES[sorryLine]).withStyle(net.minecraft.ChatFormatting.GRAY));
            }
            return;
        }
        if (p.isCreative()) return;
        boolean already = grudge(p);
        GRUDGES.put(p.getUUID(), level.getGameTime() + GRUDGE_TICKS);
        if (!already && isAlive()) p.sendSystemMessage(Component.literal("<???> " + TURNED_LINES[getRandom().nextInt(TURNED_LINES.length)]).withStyle(net.minecraft.ChatFormatting.GRAY));
        // (and every one of them near enough to have seen it)
        for (ProxyEntity other : level.getEntitiesOfClass(ProxyEntity.class, getBoundingBox().inflate(20), o -> o.isAlive() && !o.isNoAi() && o.canAttack(p))) {
            if (other.getTarget() == null) other.setTarget(p);
        }
    }

    /** A named one's blow is exactly what they're down for, whatever's in their hand; and it leaves you with something. */
    @Override
    public boolean doHurtTarget(net.minecraft.world.entity.Entity target) {
        if (named == null) return super.doHurtTarget(target);
        return named.strike(target, 1f, 0f, false);
    }

    @Override
    public boolean canDisableShield() {
        return named != null && named.breaksShield() || super.canDisableShield();
    }

    @Override
    public void die(net.minecraft.world.damagesource.DamageSource source) {
        boolean was = isRemoved() || dead;
        super.die(source);
        if (!was && named != null) named.died(source);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (named != null) named.gone();
        super.remove(reason);
    }

    /** One of the named ones leaves more behind than a knife: something worth the fight. */
    @Override
    protected void dropCustomDeathLoot(ServerLevel level, net.minecraft.world.damagesource.DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, source, recentlyHit);
        NamedProxy who = who();
        if (who == null) return;
        spawnAtLocation(new ItemStack(net.minecraft.world.item.Items.DIAMOND, 2 + getRandom().nextInt(3) + (who.weaponName == null ? 2 : 0)));
        spawnAtLocation(new ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE, 1 + getRandom().nextInt(2)));
        spawnAtLocation(new ItemStack(net.minecraft.world.item.Items.EMERALD, 4 + getRandom().nextInt(6)));
    }

    @Override
    public boolean killedEntity(ServerLevel level, LivingEntity dead) {
        if (dead instanceof ServerPlayer p) forgive(p); // (that's settled)
        if (named != null && !(dead instanceof ServerPlayer) && named.partner() != null) {
            com.faceless.haunt.NamedTalk.killed(named.partner(), this, dead);
        }
        return super.killedEntity(level, dead);
    }

    @Nullable
    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, MobSpawnType reason, @Nullable SpawnGroupData data) {
        SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data);
        dress(level.getRandom().nextBoolean(), level.getRandom().nextInt(64));
        return out;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        // (for whoever's watching: easing into and out of what they're doing, so nothing snaps)
        boolean hunting = isAggressive() && isAlive();
        if (hunting && hunt <= 0f) noticedAt = tickCount;
        byte doing = isAlive() ? doing() : NOTHING;
        huntO = hunt;
        hunt = toward(hunt, hunting, 0.14f, 0.05f);
        sitO = sit;
        sit = toward(sit, doing == SITTING || doing == CARVING, 0.07f, 0.11f);
        warmO = warm;
        warm = toward(warm, doing == WARMING, 0.08f, 0.12f);
        crouchO = crouch;
        crouch = toward(crouch, doing == CROUCHING, 0.12f, 0.12f);
        carveO = carve;
        carve = toward(carve, doing == CARVING, 0.08f, 0.14f);
    }

    private static float toward(float now, boolean on, float up, float down) {
        return on ? Math.min(now + up, 1f) : Math.max(now - down, 0f);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == STROKE) strokeAt = tickCount;
        else if (id == SORRY) sorryAt = tickCount;
        else if (id >= NOD && id <= OFFER) {
            gesture = id;
            gestureAt = tickCount;
        }
        else super.handleEntityEvent(id);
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
        // and how they carry themselves, and how tall they stand (told apart from across the camp, mask or no mask)
        setManner(getRandom().nextInt(MANNERS));
        var scale = getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(0.93 + 0.13 * getRandom().nextDouble());
    }

    private static final String[] TALK = {"he's watching you too.", "we keep the trees for him.", "don't go out past the fire after dark.",
            "you smell like him. good.", "the others will find you. they always do.", "he likes you. i can tell."};

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (named != null && hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer p && !p.isShiftKeyDown() && com.faceless.haunt.Bonds.give(p, this, p.getMainHandItem())) {
            return InteractionResult.SUCCESS;
        }
        if (named != null && player instanceof ServerPlayer p && named.with(p)) {
            if (hand == InteractionHand.MAIN_HAND) com.faceless.haunt.Partners.talk(p, this);
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer p && (his(p) || named != null && com.faceless.haunt.Bonds.holds(p, who())) && getTarget() == null) {
            if (named != null && com.faceless.config.FacelessConfig.namedTalk()) {
                if (hand == InteractionHand.MAIN_HAND) com.faceless.haunt.NamedTalk.greet(p, this);
                return InteractionResult.SUCCESS;
            }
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
        // (being sorry: stood where they are, facing the one who hit them)
        if (!level().isClientSide && sorry() && sorryTo != null) {
            getNavigation().stop();
            Player to = level().getPlayerByUUID(sorryTo);
            if (to != null) getLookControl().setLookAt(to, 30f, 30f);
        }
        if (!level().isClientSide && wanderer && named == null && level().isDay() && tickCount % 40 == 0 && getTarget() == null
                && level().getNearestPlayer(this, 32) == null) discard();
    }

    /**
     * A block up is a step to them, not a jump (and so is a full block from the sunk top of a path): they don't
     * stop at the foot of one, whatever else in the world has a say about how things jump.
     */
    @Override
    public float maxUpStep() {
        return Math.max(super.maxUpStep(), 1.1f);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (named != null) named.tick();
        if (isRemoved()) return;
        press();
    }

    /**
     * They don't stand at the bottom of a step looking up at you. Someone they're after, close by, and a second gone without getting any nearer: they stop waiting for a way round and come straight on. A block in
     * the way they jump; a ledge twice that they haul themselves up (as anyone could); only a wall taller than that
     * stops them. (This runs after their path's had its say and before their legs move, so for these moments it wins.)
     */
    private void press() {
        LivingEntity t = getTarget();
        if (t == null || !t.isAlive() || sorry() || isPassenger() || named != null && named.holding()) {
            stalled = pressing = climbing = 0;
            return;
        }
        double dx = t.getX() - getX(), dz = t.getZ() - getZ(), flat = Math.sqrt(dx * dx + dz * dz);
        Vec3 dir = flat < 1e-3 ? Vec3.directionFromRotation(0, getYRot()) : new Vec3(dx / flat, 0, dz / flat);
        if (climbing > 0) {
            // up the face of it, then over the lip and onto the top
            climbing--;
            fallDistance = 0f;
            hasImpulse = true;
            getLookControl().setLookAt(t, 30f, 30f);
            if (onGround() && getY() >= climbTo - 0.01) climbing = 0;                                        // up
            else if (getY() < climbTo + 0.06) setDeltaMovement(climbX * 0.04, 0.22, climbZ * 0.04);         // the face of it
            else setDeltaMovement(climbX * 0.2, getDeltaMovement().y, climbZ * 0.2);                         // over the lip
            return;
        }
        if (isWithinMeleeAttackRange(t)) {
            stalled = pressing = 0;
            return;
        }
        if (position().distanceToSqr(stalledAt) > 0.5 * 0.5) {
            stalledAt = position();
            stalled = 0;
        } else {
            stalled++;
        }
        if (pressing <= 0) {
            if (stalled < 20) return;
            pressing = 60;
        }
        pressing--;
        if (flat > 12 || flat < 1e-3) return;
        BlockPos ahead = BlockPos.containing(getX() + dir.x * (getBbWidth() * 0.5 + 0.35), getY() + 0.1, getZ() + dir.z * (getBbWidth() * 0.5 + 0.35));
        boolean sameColumn = ahead.getX() == getBlockX() && ahead.getZ() == getBlockZ();
        // how much is in the way, right in front of their feet (0: nothing; 3: too much)
        int wall = 0;
        while (wall < 3 && !sameColumn && solid(ahead.above(wall))) wall++;
        if (wall == 0 && !safeAhead(ahead)) return; // not off a cliff, not into fire
        if (wall >= 3) return;                       // nothing to be done about that: they stand and look up at you
        getLookControl().setLookAt(t, 30f, 30f);
        if (onGround() && wall == 2 && t.getY() > getY() + 1.2 && !solid(ahead.above(2)) && !solid(ahead.above(3))
                && !solid(blockPosition().above(2)) && !solid(blockPosition().above(3))) {
            climbing = 40;
            climbTo = ahead.getY() + 2;
            climbX = dir.x;
            climbZ = dir.z;
            getNavigation().stop();
            level().playSound(null, blockPosition(), net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_LEATHER.value(),
                    net.minecraft.sounds.SoundSource.HOSTILE, 0.7f, 0.7f);
            return;
        }
        if (wall == 2) return; // a ledge with no room over it, or they're not up there: nothing to climb for
        getMoveControl().setWantedPosition(t.getX(), t.getY(), t.getZ(), 1.15);
        if (onGround() && wall == 1 && !solid(ahead.above(1)) && !solid(ahead.above(2)) && !solid(blockPosition().above(2))) getJumpControl().jump();
    }

    private boolean solid(BlockPos at) {
        return !level().getBlockState(at).getCollisionShape(level(), at).isEmpty();
    }

    /** Ground to walk on within a short drop of {@code at}, and nothing there that burns. */
    private boolean safeAhead(BlockPos at) {
        for (int down = 0; down <= 4; down++) {
            BlockPos q = at.below(down);
            var state = level().getBlockState(q);
            if (state.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) || state.is(net.minecraft.tags.BlockTags.FIRE)
                    || state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || state.is(net.minecraft.world.level.block.Blocks.CACTUS)
                    || state.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)) return false;
            if (down > 0 && solid(q)) return true;
        }
        return false;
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
        tag.putInt("Manner", manner());
        if (isNoAi() && doing() != NOTHING) tag.putByte("Doing", doing()); // (one that's been posed stays posed)
        NamedProxy who = who();
        if (who != null) {
            tag.putInt("Who", who.id);
            if (named != null) named.save(tag);
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(SKIN, tag.getInt("Skin"));
        entityData.set(MASKED, tag.getBoolean("Masked"));
        wanderer = tag.getBoolean("Wanderer");
        // (one of the named ones: what they carry, their health and so on came back with the rest of them)
        NamedProxy who = NamedProxy.byId(tag.getInt("Who"));
        entityData.set(WHO, who == null ? 0 : who.id);
        if (who != null && !level().isClientSide) {
            named = new Named(this, who);
            named.load(tag);
            xpReward = 80;
        }
        // (one from before they had manners: whichever they'd always have had)
        setManner(tag.contains("Manner") ? tag.getInt("Manner") : getUUID().hashCode());
        if (tag.contains("Doing")) setDoing((byte) Mth.clamp(tag.getByte("Doing"), NOTHING, SITTING));
    }

    /**
     * Life at the camp, by day: they gather round the fire and stand looking into it, hold their hands out to it, sit
     * down on the ground by it, sit whittling at a stick. (At night, and when someone walks in, they have other things
     * to do.)
     */
    static final class CampLife extends net.minecraft.world.entity.ai.goal.Goal {
        private final ProxyEntity me;
        private BlockPos spot;
        private int stay, there;
        private byte doing;

        CampLife(ProxyEntity me) {
            this.me = me;
            setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
        }

        private boolean day() {
            long t = me.level().getDayTime() % 24000L;
            return t < 12500 || t > 23500;
        }

        @Override
        public boolean canUse() {
            if (me.wanderer || me.who() != null || !me.hasRestriction() || me.getTarget() != null || !day() || me.getRandom().nextInt(80) != 0) return false;
            BlockPos fire = me.getRestrictCenter();
            var r = me.getRandom();
            int what = r.nextInt(8);
            doing = what < 2 ? CARVING : what < 4 ? SITTING : what < 6 ? WARMING : NOTHING;
            double a = r.nextDouble() * Math.PI * 2, d = doing == WARMING ? 2 : doing == NOTHING ? 2 + r.nextDouble() : 3 + r.nextDouble();
            spot = fire.offset((int) Math.round(Math.cos(a) * d), 0, (int) Math.round(Math.sin(a) * d));
            // (somewhere there's room for them: not on the logs, not in the crates)
            if (!me.level().getBlockState(spot).getCollisionShape(me.level(), spot).isEmpty() || !me.level().getBlockState(spot.above()).getCollisionShape(me.level(), spot.above()).isEmpty()
                    || me.level().getBlockState(spot.below()).getCollisionShape(me.level(), spot.below()).isEmpty()) return false;
            stay = 240 + r.nextInt(doing == NOTHING ? 400 : 700);
            return true;
        }

        @Override
        public boolean canContinueToUse() {
            return stay > 0 && me.getTarget() == null && day() && me.hurtTime == 0;
        }

        @Override
        public void start() {
            there = 0;
            me.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.6);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            BlockPos fire = me.getRestrictCenter();
            if (there == 0 && me.distanceToSqr(spot.getX() + 0.5, me.getY(), spot.getZ() + 0.5) > 1.2) {
                if (me.getNavigation().isDone()) me.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 0.6);
                if (--stay <= 0) stay = 0; // (can't get there: give it up in the end)
                return;
            }
            me.getNavigation().stop();
            stay--;
            there++;
            boolean down = doing == CARVING || doing == SITTING;
            me.getLookControl().setLookAt(fire.getX() + 0.5, fire.getY() + (doing == CARVING ? -0.2 : down ? 0.3 : 0.6), fire.getZ() + 0.5, 20f, 30f);
            // they turn to the fire first, then settle; and get up a little before they go
            float toFire = (float) (Mth.atan2(fire.getZ() + 0.5 - me.getZ(), fire.getX() + 0.5 - me.getX()) * Mth.RAD_TO_DEG) - 90f;
            if (down) {
                me.setYRot(Mth.approachDegrees(me.getYRot(), toFire, 12f));
                me.setYBodyRot(me.getYRot());
            }
            boolean facing = Math.abs(Mth.wrapDegrees(toFire - me.yBodyRot)) < 25f;
            me.setDoing(stay > 14 && (facing || there > 40) ? doing : NOTHING);
            if (me.doing() == CARVING && there > 30 && there % 23 == 0 && me.level() instanceof ServerLevel sl) {
                // the knife down the stick, shavings at their feet
                sl.broadcastEntityEvent(me, STROKE);
                Vec3 hands = me.position().add(Vec3.directionFromRotation(0, me.yBodyRot).scale(0.45)).add(0, 0.55 * me.getScale(), 0);
                sl.sendParticles(new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM,
                        new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK)), hands.x, hands.y, hands.z, 3, 0.05, 0.05, 0.05, 0.02);
                if (me.getRandom().nextInt(3) == 0) sl.playSound(null, me.blockPosition(), net.minecraft.sounds.SoundEvents.AXE_STRIP,
                        net.minecraft.sounds.SoundSource.HOSTILE, 0.25f, 1.6f);
            }
        }

        @Override
        public void stop() {
            spot = null;
            me.setDoing(NOTHING);
        }
    }

    /** One of them, dressed, at {@code at}, living round {@code home} (if not null). */
    public static ProxyEntity make(ServerLevel level, BlockPos at, @Nullable BlockPos home) {
        ProxyEntity e = com.faceless.registry.ModEntities.PROXY.get().create(level);
        if (e == null) return null;
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360f, 0f);
        e.dress(level.getRandom().nextBoolean(), level.getRandom().nextInt(64));
        if (home != null) e.restrictTo(home, 16);
        return e;
    }
}
