package com.faceless.haunt;

import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModAttachments;
import com.faceless.registry.ModEntities;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.faceless.config.FacelessConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Decides, per player, when and where he shows up. */
public final class HauntManager {
    private HauntManager() {}

    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();

        // The Dead Forest runs every tick (flashlight, hunter, the door).
        if (data.forest.active || data.forest.pendingExit != 0) {
            DeadForest.tick(player, data, now);
            if (data.forest.active) {
                if (player.tickCount % 20 == 0) {
                    Endings.tick(player, data, now);
                    Sanity.quiet(player);
                }
                return;
            }
        }

        if (player.tickCount % 20 != 0) return;
        Endings.tick(player, data, now);
        com.faceless.death.Carrying.everySecond(player); // (slowed while carrying a body)
        HimMode.everySecond(player);
        if (player.isSpectator() || data.forest.active || HimMode.active(player)) { // (an admin playing him isn't haunted)
            Sanity.quiet(player);
            return;
        }
        if (data.proxy && player.level().dimension() != Level.OVERWORLD) {
            // his sickness, and the need for blood, go wherever they go
            Sickness.tick(player, data, now);
            Thirst.tick(player, data, now);
        }
        if (!data.proxy && (data.sickStage > 0 || data.fever > 0f)) Sickness.tick(player, data, now); // (anyone can catch it; it follows them anywhere)
        if (data.firstTick < 0) data.firstTick = now;
        Deals.tick(player, data, now);
        Habits.tick(player, data, now); // he's always learning where you go
        Adapt.tick(player, data, now);  // and how you keep yourself safe
        Tactics.tick(player, data, now); // and how you look, and run, and hide
        // (all eight taken, even someone else's: the woods, whatever else is going on)
        if (data.takenAt >= 0) PageManager.handleTaken(player, data, now);
        if (player.level().dimension() == Level.OVERWORLD) PageManager.show(player, data, now);
        // (his people have minds of their own, whatever he's doing about you)
        Bonds.tick(player, data, now);
        NamedTalk.tick(player, now);
        if (data.captured.held) return; // (his people have them: he knows where they are, and he's coming)
        if (data.ending.stopsHaunting()) {
            Sanity.quiet(player);
            return;
        }
        // Newcomers get a few days of complete quiet.
        if (data.stageOverride < 0 && !data.proxy && now - data.firstTick < FacelessConfig.quietDays() * HauntData.DAY) return;
        // His proxies aren't haunted: they work for him (and his favorite, now and then, finds something by their bed).
        if (player.level().dimension() == Level.OVERWORLD) Correspondence.scanSigns(player, data, now);
        HisHeart.tick(player, data, now);
        if (player.level().dimension() == Level.OVERWORLD && Proxy.tick(player, data, now)) {
            Favorite.tick(player, data, now);
            if (Bonds.defying(player)) NamedProxies.tick(player, data, now, Math.max(1, data.stage(now)));
            Sanity.quiet(player);
            return;
        }

        int stage = data.stage(now);
        if (player.level().dimension() != Level.OVERWORLD) return;

        com.faceless.voice.VoiceHandler.maybeEcho(player, data, now, stage);
        com.faceless.voice.VoiceLures.tick(player, data, now, stage);
        Atmosphere.tick(player, data, now, stage);
        Landmarks.tick(player, data, now, stage);
        Radio.tick(player, data, now, stage);
        Ribbons.tick(player, data, now, stage);
        ProxyWanderers.tick(player, data, now, stage);
        NamedProxies.tick(player, data, now, stage);
        Framing.tick(player, data, now, stage);
        MissingTrail.tick(player, data, now, stage);
        Company.splitUp(player, data, now, stage);
        Dread.tick(player, data, stage, now);
        Sanity.tick(player, data, now, stage);
        Sickness.exposed(player, data, now, stage);
        Noise.tick(player, data, stage, now);
        Butcher.tick(player, data, stage, now);
        Notes.tick(player, data, stage, now);

        // In the middle of something with them (see HisMind): then that, and nothing else.
        if (HisMind.tick(player, data, stage, now)) {
            PageManager.tick(player, data, now);
            return;
        }
        // Sounds, messages and tampering start on day one. He himself waits.
        Torment.tick(player, data, stage, now);
        PageManager.tick(player, data, now);
        if (stage <= 0) return;

        RandomSource rand = player.getRandom();
        if (data.nextSighting < 0) {
            // He has only just noticed you. Give it a minute or four.
            data.nextSighting = now + (1200 + rand.nextInt(3600)) * (long) FacelessConfig.rarity();
            return;
        }
        if (now < data.nextSighting || hasActiveSighting(player) || Dread.resting(data, now)) return;
        // crouched and still in the dark, they're hard to hear: he waits (see Tactics)
        if (Tactics.holdOff(player, data)) {
            data.nextSighting = now + 600;
            return;
        }
        // He waits for the tension to build (up to half a day), so he comes when it hurts most.
        if (data.tension < 20f && now - data.nextSighting < HauntData.DAY / 2) return;
        // He comes no more often for knowing your places; he just waits until you're at one (up to a day).
        if (Habits.knowsAny(data) && !Habits.atOne(player, data) && now - data.nextSighting < HauntData.DAY) return;

        // Early on he only appears in the woods, and never deep in a cave.
        boolean underground = !player.serverLevel().canSeeSky(player.blockPosition().above());
        if (underground && stage < 2) {
            data.nextSighting = now + 600L * FacelessConfig.rarity();
            return;
        }

        if (spawnSighting(player, stage, false)) {
            shown(player, data, stage, now);
        } else {
            data.nextSighting = now + 200; // nowhere good to stand; try again soon
        }
    }

    /** They've had their sighting: when the next is, and a breather now. */
    static void shown(ServerPlayer player, HauntData data, int stage, long now) {
        data.sightings++;
        data.nextSighting = now + (long) (cooldown(stage, player.getRandom()) * Dread.sightingFactor(data) / Him.pressure(data)
                / com.faceless.world.Woods.pressure(player) / Company.factor(player));
        Dread.peak(player, data, now); // that was the moment
        Sanity.shock(data, 10f);
    }

    /** Time until he tries again: stretched by the rarity setting, and early on, twice more. */
    private static long cooldown(int stage, RandomSource rand) {
        return baseCooldown(stage, rand) * FacelessConfig.rarity() * (stage <= 1 ? 2 : 1);
    }

    private static long baseCooldown(int stage, RandomSource rand) {
        return switch (stage) {
            case 1 -> 6000 + rand.nextInt(6000);  // 5-10 min
            case 2 -> 3600 + rand.nextInt(3600);  // 3-6 min
            default -> 1800 + rand.nextInt(1800); // 1.5-3 min
        };
    }

    static double[] distanceRange(int stage) {
        return switch (stage) {
            case 1 -> new double[] {40, 60};
            case 2 -> new double[] {28, 48};
            default -> new double[] {20, 38};
        };
    }

    public static boolean hasActiveSighting(ServerPlayer player) {
        return !player.serverLevel().getEntitiesOfClass(FacelessEntity.class,
                player.getBoundingBox().inflate(160), f -> f.isVictim(player)).isEmpty();
    }

    public static boolean spawnSighting(ServerPlayer player, int stage, boolean forced) {
        double[] range = distanceRange(stage);
        boolean isDay = player.serverLevel().isDay();
        HauntData data = player.getData(ModAttachments.HAUNT);
        // You never go near the trees? Then he doesn't need them.
        boolean avoider = !forced && Adapt.countering(player, data, Adapt.Strategy.AVOIDER, stage);
        boolean needTrees = !forced && !avoider && (stage == 1 || (stage == 2 && isDay));

        Vec3 pos = null;
        // You hide indoors every night? Then he's inside, in the dark corner.
        boolean indoors = !player.serverLevel().canSeeSky(player.blockPosition().above());
        if (!forced && indoors && Adapt.countering(player, data, Adapt.Strategy.HIDER, stage) && player.getRandom().nextFloat() < 0.6f) {
            pos = Adapt.darkCorner(player);
            if (pos != null && com.faceless.world.Wards.covers(player.serverLevel(), BlockPos.containing(pos))) pos = null; // not in a warded room
        }
        // Now and then, at the edge of the trees, he does something with his hands (see Gestures).
        if (pos == null && !forced) {
            FacelessEntity.Gesture gesture = Gestures.pick(stage, player.getRandom());
            if (gesture != FacelessEntity.Gesture.NONE && Gestures.show(player, stage, gesture, false)) return true;
        }
        if (pos == null) pos = SightingFinder.find(player, range[0], range[1], needTrees, false, true,
                Tactics.preferred(player, data, range[1]), Tactics.looksBack(data));
        if (pos == null && forced) pos = SightingFinder.find(player, 12, 40, false, true);
        return pos != null && place(player, stage, pos);
    }

    /** He's there, at {@code pos}, watching them. */
    static boolean place(ServerPlayer player, int stage, Vec3 pos) {
        Tactics.watchFlight(player, pos);

        ServerLevel level = player.serverLevel();
        FacelessEntity faceless = ModEntities.FACELESS.get().create(level);
        if (faceless == null) return false;
        faceless.moveTo(pos.x, pos.y, pos.z, 0f, 0f);
        faceless.init(player, stage);
        if (!level.addFreshEntity(faceless)) return false;
        teleportSound(player, pos);
        com.faceless.ai.Events.note(player, "seen", "you showed yourself to them, standing in the trees");
        return true;
    }

    /** You looked away; when you look back, he is nearer. */
    public static boolean relocateCloser(FacelessEntity faceless, ServerPlayer player, int stage) {
        double current = faceless.distanceTo(player);
        double max = Math.max(12, current - 6);
        HauntData data = player.getData(ModAttachments.HAUNT);
        Vec3 pos = SightingFinder.find(player, Math.max(10, max - 10), max, false, false, true, null, Tactics.looksBack(data));
        if (pos == null) return false;
        faceless.teleportTo(pos.x, pos.y, pos.z);
        teleportSound(player, pos);
        return true;
    }

    /** A burst of static and a low thump where he just moved to. Only the victim hears it. */
    public static void teleportSound(ServerPlayer victim, Vec3 at) {
        double dist = victim.position().distanceTo(at);
        float volume = (float) Math.max(0.7, Math.min(3.0, dist / 14.0)); // reaches about as far as he is
        victim.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
                com.faceless.registry.ModSounds.TELEPORT, net.minecraft.sounds.SoundSource.HOSTILE, at.x, at.y + 1.5, at.z,
                volume, 0.9f + victim.getRandom().nextFloat() * 0.2f, victim.getRandom().nextLong()));
    }

    // ---------------------------------------------------------------- commands (ops only, for testing)

    /** /faceless tear (or teardemo), optionally naming how: waist, split or head. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> tearCommand(String name, boolean demo) {
        var cmd = forPlayer(name, (ctx, p) -> runTear(p, demo, null)); // /faceless tear [player]
        for (Butcher.Kind kind : Butcher.Kind.values()) {
            cmd.then(forPlayer(kind.name().toLowerCase(), (ctx, p) -> runTear(p, demo, kind))); // /faceless tear waist [player]
        }
        return cmd;
    }

    private static int cheesePull(CommandContext<CommandSourceStack> ctx, ServerPlayer target, @javax.annotation.Nullable Butcher.Kind kind) {
        Butcher.Kind k = kind != null ? kind : target.getRandom().nextBoolean() ? Butcher.Kind.WAIST : Butcher.Kind.SPLIT;
        if (Butcher.tear(target, k)) {
            ctx.getSource().sendSuccess(() -> Component.literal("He is behind " + target.getGameProfile().getName() + "."), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.literal("He's already busy with them."));
        return 0;
    }

    /** A body a few steps in front of you: a person (or a villager), lying (or hanging, or impaled) as asked. */
    private static int layBody(CommandContext<CommandSourceStack> ctx, String skin, String lieName) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        var r = p.getRandom();
        com.faceless.entity.CorpseEntity.Lie lie;
        try {
            lie = com.faceless.entity.CorpseEntity.Lie.valueOf(lieName.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            ctx.getSource().sendFailure(Component.literal("Lie: back, face, side, hanging, hooked or impaled."));
            return 0;
        }
        boolean masked = skin.endsWith("+mask");
        String key = masked ? skin.substring(0, skin.length() - 5) : skin;
        var looks = key.equals("villager") ? com.faceless.death.BodyLooks.villager(r, false)
                : com.faceless.death.BodyLooks.person(key.equals("random") ? com.faceless.death.BodyLooks.randomSkin(r) : key, masked, "");
        var body = com.faceless.entity.CorpseEntity.create(p.level());
        body.setLooks(looks);
        var at = p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(2.5));
        double y = lie.anchored() ? p.getY() + (lie == com.faceless.entity.CorpseEntity.Lie.IMPALED ? 1.5 : 0.6) : p.getY();
        body.moveTo(at.x, y, at.z, p.getYRot() + 180f, 0f);
        body.setLie(lie);
        body.setPreserved(lie.anchored());
        if (lie.anchored()) body.setAnchor(null);
        body.setDied(p.level().getGameTime());
        p.level().addFreshEntity(body);
        ctx.getSource().sendSuccess(() -> Component.literal("A body (" + looks.getString("skin") + looks.getString("kind").replace("faceless:person", "")
                + ", " + lie.name().toLowerCase(java.util.Locale.ROOT) + ")."), false);
        return 1;
    }

    /**
     * Him, doing {@code gesture}: where the command's run (execute positioned), or 25 blocks or so in front of you.
     * {@code demo}: he just keeps at it there for a minute, however close you come (to show someone).
     */
    private static int gestureHere(CommandContext<CommandSourceStack> ctx, FacelessEntity.Gesture gesture, boolean demo)
            throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        var src = ctx.getSource().getPosition();
        Vec3 at = null;
        if (src.distanceToSqr(p.position()) > 0.25) {
            at = src;
        } else {
            Vec3 ahead = p.getLookAngle().multiply(1, 0, 1).normalize();
            for (int d = 25; d >= 12 && at == null; d -= 2) {
                BlockPos stand = SightingFinder.standingSpot(p.serverLevel(), (int) Math.floor(p.getX() + ahead.x * d),
                        (int) Math.floor(p.getZ() + ahead.z * d), p.getBlockY());
                if (stand != null) at = Vec3.atBottomCenterOf(stand);
            }
        }
        if (at == null || !Gestures.makeRoom(p, true)) { // (if he's only watching you somewhere, he's here instead)
            ctx.getSource().sendFailure(Component.literal(at == null ? "Nowhere for him to stand out there."
                    : "He's busy with you right now (a hunt, a meeting, or worse)."));
            return 0;
        }
        int stage = Math.max(2, p.getData(ModAttachments.HAUNT).stage(p.getServer().overworld().getGameTime()));
        boolean ok = Gestures.showAt(p, stage, gesture, at, demo);
        if (ok) ctx.getSource().sendSuccess(() -> Component.literal("He's there (" + gesture.name().toLowerCase() + ")."), false);
        return ok ? 1 : 0;
    }

    /**
     * Grows one of his spindly trees where you're looking (or as near as there's room), with someone on it (see
     * {@code /faceless spindly}), facing {@code facing} (or any way).
     */
    private static int growSpindly(CommandContext<CommandSourceStack> ctx, String who, @javax.annotation.Nullable String facing)
            throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        net.minecraft.core.Direction face = facing == null ? null : net.minecraft.core.Direction.byName(facing.toLowerCase(java.util.Locale.ROOT));
        if (facing != null && (face == null || !face.getAxis().isHorizontal())) {
            ctx.getSource().sendFailure(Component.literal("Facing: north, east, south or west."));
            return 0;
        }
        boolean dressed = !who.equals("bare");
        boolean masked = who.endsWith("+mask");
        String key = masked ? who.substring(0, who.length() - 5) : who;
        net.minecraft.nbt.CompoundTag looks = !dressed || key.equals("random") && !masked ? null
                : key.equals("villager") ? com.faceless.death.BodyLooks.villager(p.getRandom(), false)
                : com.faceless.death.BodyLooks.person(key.equals("random") ? com.faceless.death.BodyLooks.randomSkin(p.getRandom()) : key, masked, "");
        ServerLevel level = p.serverLevel();
        // where you're looking; or, run somewhere else (execute positioned ...), right there
        var src = ctx.getSource().getPosition();
        var hit = p.pick(64, 1f, false);
        BlockPos aim = src.distanceToSqr(p.position()) > 0.25 ? BlockPos.containing(src)
                : hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK ? ((net.minecraft.world.phys.BlockHitResult) hit).getBlockPos()
                : BlockPos.containing(p.position().add(p.getLookAngle().multiply(1, 0, 1).normalize().scale(6)));
        var r = p.getRandom();
        for (int attempt = 0; attempt < 30; attempt++) {
            int x = aim.getX() + (attempt == 0 ? 0 : r.nextInt(9) - 4), z = aim.getZ() + (attempt == 0 ? 0 : r.nextInt(9) - 4);
            BlockPos base = new BlockPos(x, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
            var tree = com.faceless.world.SpindlyTree.grow(level, base, r, true, face);
            if (tree == null) continue;
            com.faceless.world.SpindlyTrees.remember(level, tree.base());
            if (dressed) com.faceless.world.SpindlyVictim.dress(level, level, tree, r, looks);
            ctx.getSource().sendSuccess(() -> Component.literal("A spindly tree at " + tree.base().toShortString() + ", " + tree.height()
                    + " tall" + (dressed ? ", someone on it." : ".")), true);
            return 1;
        }
        ctx.getSource().sendFailure(Component.literal("No room for one there: it needs open ground and clear sky, 17 blocks up."));
        return 0;
    }

    private static int runTear(ServerPlayer player, boolean demo, Butcher.Kind kind) {
        return (demo ? Butcher.demo(player, kind) : Butcher.tear(player, kind)) ? 1 : 0;
    }

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        var scare = Commands.literal("scare");
        for (ScareKind kind : ScareKind.values()) {
            scare.then(Commands.literal(kind.name().toLowerCase())
                    .executes(ctx -> cmdScare(ctx, kind, ctx.getSource().getPlayerOrException()))
                    .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                            .executes(ctx -> cmdScare(ctx, kind, net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player")))));
        }
        // /faceless scare jumpscare [rush|behind|grab|fakeout|crawl|above|blink]: him, in your face, that way (none given: any of them).
        var jump = Commands.literal("jumpscare").executes(ctx -> {
            com.faceless.network.Net.send(ctx.getSource().getPlayerOrException(), new com.faceless.network.JumpscarePayload(4));
            return 1;
        });
        String[] ways = {"rush", "behind", "grab", "fakeout", "crawl", "above", "blink"};
        for (int i = 0; i < ways.length; i++) {
            int which = i + 1;
            jump.then(Commands.literal(ways[i]).executes(ctx -> {
                com.faceless.network.Net.send(ctx.getSource().getPlayerOrException(), new com.faceless.network.JumpscarePayload(4 | which << 4));
                return 1;
            }));
        }
        scare.then(jump);
        // /faceless scare cheesepull [player] [half|spine|head]: he comes for them and tears them apart (they really die).
        // half (or waist): in two at the waist; spine (or split): down the middle; head: the head off. None given: half or spine.
        var cheese = Commands.literal("cheesepull");
        var cheeseFor = Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                .executes(ctx -> cheesePull(ctx, net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player"), null));
        for (String[] k : new String[][] {{"half", "WAIST"}, {"waist", "WAIST"}, {"spine", "SPLIT"}, {"split", "SPLIT"}, {"head", "HEAD"}}) {
            Butcher.Kind kind = Butcher.Kind.valueOf(k[1]);
            cheeseFor.then(Commands.literal(k[0]).executes(ctx -> cheesePull(ctx,
                    net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player"), kind)));
            cheese.then(Commands.literal(k[0]).executes(ctx -> cheesePull(ctx, ctx.getSource().getPlayerOrException(), kind)));
        }
        scare.then(cheese.then(cheeseFor));
        event.getDispatcher().register(Commands.literal("faceless")
                .requires(src -> src.hasPermission(2))
                // Everything below, and more, from one panel.
                .then(Commands.literal("admin").executes(ctx -> AdminPanel.open(ctx.getSource().getPlayerOrException()))
                        // a key of your own that opens it (kept on your computer, not in the controls list): "none" to stop
                        .then(Commands.literal("keybind").requires(src -> src.hasPermission(2)).then(Commands.argument("key", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    String key = com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "key");
                                    CompoundTag t = new CompoundTag();
                                    t.putString("adminKey", key);
                                    com.faceless.network.Net.send(p, new com.faceless.network.HimStatePayload(t));
                                    return 1;
                                }))))
                // A body where you're looking: /faceless body [skin] [lie] (skin: random, villager, mod:hiker, builtin:wide/steve...).
                .then(Commands.literal("body")
                        .executes(ctx -> layBody(ctx, "random", "back"))
                        .then(Commands.argument("skin", com.mojang.brigadier.arguments.StringArgumentType.string())
                                .executes(ctx -> layBody(ctx, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "skin"), "back"))
                                .then(Commands.argument("lie", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .executes(ctx -> layBody(ctx, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "skin"),
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "lie"))))))
                // Him at the edge of the trees, waving, beckoning, or holding a child's hand: /faceless gesture <what> (about 25
                // blocks in front of you, or where it's run: execute positioned).
                .then(Commands.literal("gesture")
                        .then(Commands.literal("wave").executes(ctx -> gestureHere(ctx, FacelessEntity.Gesture.WAVE, false))
                                .then(Commands.literal("demo").executes(ctx -> gestureHere(ctx, FacelessEntity.Gesture.WAVE, true))))
                        .then(Commands.literal("beckon").executes(ctx -> gestureHere(ctx, FacelessEntity.Gesture.BECKON, false))
                                .then(Commands.literal("demo").executes(ctx -> gestureHere(ctx, FacelessEntity.Gesture.BECKON, true))))
                        .then(Commands.literal("child").executes(ctx -> gestureHere(ctx, FacelessEntity.Gesture.CHILD, false))
                                .then(Commands.literal("demo").executes(ctx -> gestureHere(ctx, FacelessEntity.Gesture.CHILD, true)))))
                // One of his spindly trees where you're looking (or where it's run: execute positioned), someone on it and their camcorder:
                // /faceless spindly [who] [facing] (who: random, bare (nobody), villager, mod:hiker, builtin:wide/steve...,
                // +mask on the end for one of his; facing: north, east, south or west, the way the body faces).
                .then(Commands.literal("spindly")
                        .executes(ctx -> growSpindly(ctx, "random", null))
                        .then(Commands.argument("who", com.mojang.brigadier.arguments.StringArgumentType.string())
                                .executes(ctx -> growSpindly(ctx, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "who"), null))
                                .then(Commands.argument("facing", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .executes(ctx -> growSpindly(ctx, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "who"),
                                                com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "facing"))))))
                // Villagers: make the one you're looking at his (or not), have him take one, set how much they suspect you.
                .then(Commands.literal("villager")
                        .then(Commands.literal("his").executes(ctx -> {
                            String msg = com.faceless.village.VillageLife.toggleHis(ctx.getSource().getPlayerOrException());
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("mask").executes(ctx -> {
                            String msg = com.faceless.village.VillageLife.toggleWatch(ctx.getSource().getPlayerOrException());
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("hunt").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            var v = com.faceless.village.VillageLife.lookedAt(p);
                            String msg = v == null ? "Look at a villager first (within 8 blocks)." : com.faceless.village.VillagerHunt.force(v, p);
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("take").executes(ctx -> {
                            String msg = com.faceless.village.VillageLife.takeNow(ctx.getSource().getPlayerOrException());
                            ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                            return 1;
                        }))
                        .then(Commands.literal("suspicion").then(Commands.argument("value", IntegerArgumentType.integer(0, 100))
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    int v = IntegerArgumentType.getInteger(ctx, "value");
                                    p.getData(ModAttachments.HAUNT).suspicion = v;
                                    ctx.getSource().sendSuccess(() -> Component.literal("Village suspicion of you: " + v
                                            + (v >= 60 ? " (they're sure you're his)" : v >= 25 ? " (they suspect you)" : " (none)")
                                            + ". It only grows on its own for his proxies."), false);
                                    return 1;
                                }))))
                // Play as him (again to stop): his abilities on your hotbar.
                .then(Commands.literal("become").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    String msg = HimMode.toggle(p);
                    ctx.getSource().sendSuccess(() -> Component.literal(msg), false);
                    return 1;
                }))
                .then(forPlayer("summon", HauntManager::cmdSummon))
                .then(forPlayer("note", (ctx, p) -> Notes.forceNext(p) ? 1 : 0))
                .then(scare)
                .then(Commands.literal("forest")
                        .executes(HauntManager::cmdForest)
                        .then(Commands.literal("leave").executes(HauntManager::cmdForestLeave))
                        // straight into one version of his woods: bare, snow or burned
                        .then(Commands.literal("bare").executes(ctx -> { DeadForest.nextVariant = 0; return cmdForest(ctx); }))
                        .then(Commands.literal("snow").executes(ctx -> { DeadForest.nextVariant = 1; return cmdForest(ctx); }))
                        .then(Commands.literal("burned").executes(ctx -> { DeadForest.nextVariant = 2; return cmdForest(ctx); }))
                        .then(Commands.literal("exit").executes(HauntManager::cmdForestExit)))
                .then(Commands.literal("regard")
                        .executes(HauntManager::cmdAffection)
                        .then(Commands.argument("value", IntegerArgumentType.integer(-100, Him.CEILING))
                                .executes(HauntManager::cmdSetAffection)))
                .then(Commands.literal("talk").executes(ctx -> {
                    Him.startDialogue(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                // His sickness, and the need for blood: /faceless sickness <0-3>, /faceless thirst <days since a drink>.
                .then(Commands.literal("sickness")
                        .then(Commands.argument("stage", IntegerArgumentType.integer(0, Sickness.WORST))
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    HauntData d = p.getData(ModAttachments.HAUNT);
                                    int stage = IntegerArgumentType.getInteger(ctx, "stage");
                                    if (stage == 0) {
                                        Sickness.cure(p, d);
                                    } else {
                                        d.sickStage = stage - 1;
                                        Sickness.worsen(p, d, now(p));
                                    }
                                    return 1;
                                })))
                .then(Commands.literal("thirst")
                        .then(Commands.argument("days", IntegerArgumentType.integer(0, 30))
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    HauntData d = p.getData(ModAttachments.HAUNT);
                                    long now = now(p);
                                    d.lastBlood = now - IntegerArgumentType.getInteger(ctx, "days") * HauntData.DAY;
                                    d.lastWithdrawalHit = now;
                                    return 1;
                                })))
                // Carrying bodies, for admins: /faceless carry lift|hook|hang|drop [player].
                .then(Commands.literal("carry")
                        .then(forPlayer("lift", (ctx, p) -> com.faceless.death.Carrying.liftNearest(p) ? 1 : 0))
                        .then(forPlayer("hook", (ctx, p) -> com.faceless.death.Carrying.hookNearest(p) ? 1 : 0))
                        .then(forPlayer("hang", (ctx, p) -> com.faceless.death.Carrying.hangNearest(p) ? 1 : 0))
                        .then(forPlayer("drop", (ctx, p) -> {
                            var body = com.faceless.death.Carrying.carried(p);
                            if (body == null) return 0;
                            com.faceless.death.Carrying.putDown(p, body);
                            return 1;
                        })))
                .then(forPlayer("favoritegift", (ctx, p) -> {
                    Favorite.leaveGiftNow(p);
                    return 1;
                }))
                .then(Commands.literal("page").executes(HauntManager::cmdPage))
                .then(Commands.literal("pages")
                        .then(Commands.argument("count", IntegerArgumentType.integer(0, PageManager.TOTAL - 1))
                                .executes(HauntManager::cmdPages)))
                .then(Commands.literal("info").executes(HauntManager::cmdInfo))
                // Endings: play one directly, or undo one.
                .then(tearCommand("tear", false))
                .then(tearCommand("teardemo", true))
                .then(forPlayer("nightmare", (ctx, p) -> {
                    if (Nightmare.begin(p)) {
                        ctx.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " is in one of his nightmares: "
                                + "everything's black and he's behind them. He only moves while they look away; staring too long, or "
                                + "letting him reach them, and he has them. Keep him in sight without staring (or get 40 blocks away) "
                                + "and in half a minute or so they wake up. Nobody gets hurt."), false);
                        return 1;
                    }
                    ctx.getSource().sendFailure(Component.literal("Nowhere for him to stand nearby."));
                    return 0;
                }))
                .then(endingArgs())
                .then(proxyArgs())
                .then(namedArgs())
                // /faceless backstab <attacker> <victim>: the attacker (a player holding the knife, or a villager) appears behind them and does it.
                .then(Commands.literal("backstab")
                        .then(Commands.argument("attacker", net.minecraft.commands.arguments.EntityArgument.entity())
                                .then(Commands.argument("victim", net.minecraft.commands.arguments.EntityArgument.entity())
                                        .executes(HauntManager::cmdBackstab))))
                // Takes you to the nearest of his woods (the Slender Woods biome), if there are any within a few km.
                .then(Commands.literal("woods").executes(HauntManager::cmdWoods))
                // For looking at him: /faceless him <blocks> puts him that far in front of you, facing you, and holds him there
                // (he doesn't move or vanish); /faceless him freeze | unfreeze holds or lets go of any that are about;
                // /faceless him gone removes them.
                .then(Commands.literal("him")
                        .then(Commands.argument("blocks", com.mojang.brigadier.arguments.IntegerArgumentType.integer(2, 64)).executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            int far = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "blocks");
                            ServerLevel level = p.serverLevel();
                            for (FacelessEntity old : level.getEntitiesOfClass(FacelessEntity.class, p.getBoundingBox().inflate(128), f -> f.isVictim(p))) old.discard();
                            Vec3 at = p.position().add(p.getViewVector(1f).multiply(1, 0, 1).normalize().scale(far));
                            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z));
                            FacelessEntity him = com.faceless.registry.ModEntities.FACELESS.get().create(level);
                            if (him == null) return 0;
                            float yaw = p.getYRot() + 180f;
                            him.moveTo(at.x, Math.abs(y - p.getY()) < 12 ? y : p.getY(), at.z, yaw, 0f);
                            him.setYHeadRot(yaw);
                            him.setYBodyRot(yaw);
                            him.init(p, 3);
                            him.setFrozen(true);
                            level.addFreshEntity(him);
                            ctx.getSource().sendSuccess(() -> Component.literal("He's " + far + " blocks in front of you, held there."), false);
                            return 1;
                        }))
                        .then(Commands.literal("freeze").executes(ctx -> holdHim(ctx, true)))
                        .then(Commands.literal("unfreeze").executes(ctx -> holdHim(ctx, false)))
                        .then(Commands.literal("gone").executes(ctx -> {
                            ServerPlayer p = ctx.getSource().getPlayerOrException();
                            int n = 0;
                            for (FacelessEntity f : p.serverLevel().getEntitiesOfClass(FacelessEntity.class, p.getBoundingBox().inflate(128))) {
                                f.discard();
                                n++;
                            }
                            int gone = n;
                            ctx.getSource().sendSuccess(() -> Component.literal("Removed " + gone + "."), false);
                            return n;
                        })))
                // The settings screen (the same one as Mods > this mod > Config).
                // What he's up to with someone: /faceless plan; /faceless plan <what he wants> sets him on it now.
                .then(planCommand())
                .then(houseArgs())
                .then(Commands.literal("ai").executes(ctx -> {
                    com.faceless.config.Settings.test(ctx.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("settings").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    var state = com.faceless.config.Settings.allowed(p) ? com.faceless.config.Settings.state("") : com.faceless.config.Settings.nothing();
                    state.putBoolean("open", true);
                    com.faceless.network.Net.send(p, new com.faceless.network.AdminStatePayload(state));
                    return 1;
                }))
                // The dark romance: where it stands; make someone his obsession; push it on a step; he asks now; give in; break it; end it.
                .then(Commands.literal("obsession")
                        .executes(ctx -> {
                            ctx.getSource().sendSuccess(() -> Component.literal(Obsession.describe(ctx.getSource().getServer())), false);
                            return 1;
                        })
                        .then(forPlayer("choose", (ctx, p) -> {
                            Obsession.choose(p, ctx.getSource().getServer().overworld().getGameTime());
                            ctx.getSource().sendSuccess(() -> Component.literal(Obsession.describe(ctx.getSource().getServer())), false);
                            return 1;
                        }))
                        .then(forPlayer("step", (ctx, p) -> {
                            String s = Obsession.step(p);
                            ctx.getSource().sendSuccess(() -> Component.literal(s), false);
                            return 1;
                        }))
                        .then(forPlayer("givein", (ctx, p) -> {
                            Obsession.giveIn(p);
                            ctx.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " went to him."), false);
                            return 1;
                        }))
                        .then(forPlayer("break", (ctx, p) -> {
                            Obsession.breakIt(p);
                            ctx.getSource().sendSuccess(() -> Component.literal("His love for " + p.getGameProfile().getName() + " has turned into a hunt."), false);
                            return 1;
                        }))
                        .then(Commands.literal("end").executes(ctx -> {
                            Obsession.end(ctx.getSource().getServer());
                            ctx.getSource().sendSuccess(() -> Component.literal("He isn't obsessed with anyone now."), false);
                            return 1;
                        })))
                // For testing: the ground as a long rain leaves it, at once (and it goes on raining).
                .then(forPlayer("puddles", (ctx, p) -> {
                    int n = soak(p, com.faceless.world.Puddles.RAIN_MOST, false);
                    ctx.getSource().sendSuccess(() -> Component.literal("The ground is as wet as a long rain leaves it: " + n + " blocks of standing water put down around you."), false);
                    return 1;
                }))
                // ... as a thunderstorm leaves it
                .then(forPlayer("downpour", (ctx, p) -> {
                    int n = soak(p, com.faceless.world.Puddles.STORM_MOST, true);
                    ctx.getSource().sendSuccess(() -> Component.literal("The ground is as wet as a thunderstorm leaves it: " + n + " blocks of standing water put down around you."), false);
                    return 1;
                }))
                // ... and bone dry again, under a clear sky
                .then(forPlayer("dryground", (ctx, p) -> {
                    ServerLevel lvl = p.serverLevel();
                    lvl.setWeatherParameters(20 * 600, 0, false, false);
                    com.faceless.world.Puddles.setWetness(lvl, 0f);
                    for (int dx = -32; dx <= 32; dx++) for (int dz = -32; dz <= 32; dz++) com.faceless.world.Puddles.settle(lvl, p.getBlockX() + dx, p.getBlockZ() + dz);
                    ctx.getSource().sendSuccess(() -> Component.literal("The ground is dry."), false);
                    return 1;
                }))
                // Playtesting: writes down what you saw, with everything about the moment, in faceless_bugs.txt.
                .then(Commands.literal("bug").then(Commands.argument("what", com.mojang.brigadier.arguments.StringArgumentType.greedyString()).executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    String where = BugNotes.write(p, com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "what"));
                    if (where == null) {
                        ctx.getSource().sendFailure(Component.literal("Couldn't write the note."));
                        return 0;
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal("Noted, in " + where), false);
                    return 1;
                })))
                // For testing: lightning somewhere off from you, for you alone (near: a crack; plain: a boom; far: a rumble).
                .then(forPlayer("thunder", (ctx, p) -> {
                    com.faceless.world.Storms.strike(p.serverLevel(), p, p.getRandom(), p, 500);
                    ctx.getSource().sendSuccess(() -> Component.literal("Lightning, 500 blocks off: its thunder is a second and a half behind it."), false);
                    return 1;
                }))
                .then(forPlayer("thundernear", (ctx, p) -> {
                    com.faceless.world.Storms.strike(p.serverLevel(), p, p.getRandom(), p, 170);
                    ctx.getSource().sendSuccess(() -> Component.literal("Lightning, 170 blocks off."), false);
                    return 1;
                }))
                .then(forPlayer("thunderfar", (ctx, p) -> {
                    com.faceless.world.Storms.strike(p.serverLevel(), p, p.getRandom(), p, 1700);
                    ctx.getSource().sendSuccess(() -> Component.literal("Lightning, a mile off: its thunder is five seconds behind it."), false);
                    return 1;
                }))
                // A missing person's trail, starting just ahead of you: poster, boot prints, backpack, nailed pages, his tree.
                .then(forPlayer("trail", (ctx, p) -> {
                    String who = MissingTrail.lay(p, true);
                    if (who == null) {
                        ctx.getSource().sendFailure(Component.literal("No room for a trail from here (it needs about 50 blocks of open ground ahead)."));
                        return 0;
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal(who + " went that way."), false);
                    return 1;
                }))
                // Moves a few of one player's things into another's chest, with boot prints between: /faceless frame <victim> <blamed>
                .then(Commands.literal("frame").then(Commands.argument("victim", net.minecraft.commands.arguments.EntityArgument.player())
                        .then(Commands.argument("blamed", net.minecraft.commands.arguments.EntityArgument.player()).executes(ctx -> {
                            ServerPlayer v = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "victim");
                            ServerPlayer b = net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "blamed");
                            String who = Framing.frame(v, b);
                            if (who == null) {
                                ctx.getSource().sendFailure(Component.literal("Couldn't: it needs a chest with something in it near the victim's bed, "
                                        + "and a chest with room near the other's bed (both loaded, in the overworld)."));
                                return 0;
                            }
                            ctx.getSource().sendSuccess(() -> Component.literal("Done. " + who + " will take the blame."), false);
                            return 1;
                        }))))
                // Things only you see or hear: /faceless mind flicker|fake|names|steps|items|crows
                .then(Commands.literal("mind")
                        .then(mindCommand("flicker", com.faceless.network.MindPayload.FLICKER))
                        .then(forPlayer("see_sound", (ctx, p) -> send(p, com.faceless.network.MindPayload.HALLUCINATE, 0)))
                        .then(forPlayer("see_mob", (ctx, p) -> send(p, com.faceless.network.MindPayload.HALLUCINATE, 1)))
                        .then(forPlayer("see_ore", (ctx, p) -> send(p, com.faceless.network.MindPayload.HALLUCINATE, 2)))
                        .then(forPlayer("see_door", (ctx, p) -> send(p, com.faceless.network.MindPayload.HALLUCINATE, 3)))
                        .then(forPlayer("see_lights", (ctx, p) -> send(p, com.faceless.network.MindPayload.HALLUCINATE, 4)))
                        .then(Commands.literal("sanity").then(Commands.argument("value", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 100))
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    Sanity.set(p, p.getData(ModAttachments.HAUNT), com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "value"));
                                    return 1;
                                })))
                        .then(mindCommand("fake", com.faceless.network.MindPayload.FAKE_HIM))
                        .then(mindCommand("names", com.faceless.network.MindPayload.NAMES))
                        .then(mindCommand("steps", com.faceless.network.MindPayload.STEPS))
                        .then(mindCommand("items", com.faceless.network.MindPayload.ITEMS))
                        .then(mindCommand("reflection", com.faceless.network.MindPayload.REFLECTION))
                        .then(mindCommand("watersteps", com.faceless.network.MindPayload.WATER_STEPS))
                        // (stand at a well looking down it; up in a lookout looking out)
                        .then(forPlayer("wellsound", (ctx, p) -> send(p, com.faceless.network.MindPayload.WELL, 0)))
                        .then(forPlayer("wellface", (ctx, p) -> send(p, com.faceless.network.MindPayload.WELL, 1)))
                        .then(forPlayer("tower", (ctx, p) -> send(p, com.faceless.network.MindPayload.TOWER, 20 * 14)))
                        // run through on one of his trees, now, whatever he thinks of you
                        .then(forPlayer("impale", (ctx, p) -> com.faceless.haunt.Impaling.start(p) ? 1 : 0))
                        .then(forPlayer("impale_chest", (ctx, p) -> com.faceless.haunt.Impaling.start(p, com.faceless.death.ImpaleWay.CHEST) ? 1 : 0))
                        .then(forPlayer("impale_crown", (ctx, p) -> com.faceless.haunt.Impaling.start(p, com.faceless.death.ImpaleWay.CROWN) ? 1 : 0))
                        .then(forPlayer("impale_stake", (ctx, p) -> com.faceless.haunt.Impaling.start(p, com.faceless.death.ImpaleWay.STAKE) ? 1 : 0))
                        .then(forPlayer("impale_back", (ctx, p) -> com.faceless.haunt.Impaling.start(p, com.faceless.death.ImpaleWay.BACK) ? 1 : 0))
                        .then(forPlayer("impale_throat", (ctx, p) -> com.faceless.haunt.Impaling.start(p, com.faceless.death.ImpaleWay.THROAT) ? 1 : 0))
                        .then(forPlayer("stranger", (ctx, p) -> Strangers.appear(p, true) ? 1 : 0))
                        .then(forPlayer("crows", (ctx, p) -> Atmosphere.startle(p, p.serverLevel(), p.getRandom(),
                                p.position().add(p.getViewVector(1f).multiply(1, 0, 1).normalize().scale(10))) ? 1 : 0)))
                // Builds an old lookout tower or an old well a few blocks in front of you (if there's room, and for the well ground to dig)
                .then(Commands.literal("place")
                        .then(forPlayer("lookout", (ctx, p) -> placed(ctx, com.faceless.world.LookoutFeature.build(p.serverLevel(), ahead(p, 5), p.getRandom()))))
                        .then(forPlayer("well", (ctx, p) -> placed(ctx, com.faceless.world.WellFeature.build(p.serverLevel(), ahead(p, 3), p.getRandom()))))
                        .then(forPlayer("radioshack", (ctx, p) -> placed(ctx, com.faceless.world.RadioShackFeature.build(p.serverLevel(), ahead(p, 4), p.getRandom()))))
                        .then(forPlayer("proxymasked", (ctx, p) -> placeProxy(p, true)))
                        .then(forPlayer("proxymarked", (ctx, p) -> placeProxy(p, false)))
                        .then(forPlayer("proxycamp", (ctx, p) -> placed(ctx, com.faceless.world.ProxyCampFeature.build(p.serverLevel(), ahead(p, 12), p.getRandom())))))
                // Calls a player away in a friend's voice, now (needs voice chat, and a clip of someone who isn't near them).
                .then(forPlayer("voicelure", (ctx, p) -> {
                    if (com.faceless.voice.VoiceLures.start(p, now(p))) {
                        ctx.getSource().sendSuccess(() -> Component.literal("A friend's voice is calling " + p.getGameProfile().getName() + " away."), false);
                        return 1;
                    }
                    ctx.getSource().sendFailure(Component.literal("He has no voice to use: voice chat must be running, and someone who isn't "
                            + "within 64 blocks of them must have spoken in the last two hours."));
                    return 0;
                }))
                // Plays a dead man's tape for you as if you'd found the camcorder here (the tree it ends at: where you stand).
                .then(Commands.literal("tape").executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    com.faceless.network.Net.send(p, new com.faceless.network.FootagePayload(p.blockPosition().asLong(), p.getRandom().nextLong()));
                    return 1;
                }))
                .then(Commands.literal("undoending")
                        .executes(ctx -> undoEnding(ctx, java.util.List.of(ctx.getSource().getPlayerOrException())))
                        .then(Commands.argument("targets", net.minecraft.commands.arguments.EntityArgument.players())
                                .executes(ctx -> undoEnding(ctx,
                                        net.minecraft.commands.arguments.EntityArgument.getPlayers(ctx, "targets")))))
                // Pretend you said something over voice chat (tests his voice replies without a microphone).
                .then(Commands.literal("hear")
                        .then(Commands.argument("words", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
                                .executes(ctx -> {
                                    com.faceless.voice.VoiceHandler.hear(ctx.getSource().getPlayerOrException(),
                                            com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "words"));
                                    return 1;
                                })))
                // Pretend you made a noise this loud in the Dead Forest (-60 quiet .. 0 loudest).
                .then(Commands.literal("noise")
                        .then(Commands.argument("decibels", IntegerArgumentType.integer(-60, 0))
                                .executes(ctx -> {
                                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                                    HauntData d = p.getData(ModAttachments.HAUNT);
                                    if (!d.forest.active) {
                                        ctx.getSource().sendFailure(Component.literal("Only works in the Dead Forest."));
                                        return 0;
                                    }
                                    com.faceless.voice.VoiceHandler.forestNoise(p, d.forest, new com.faceless.voice.VoiceListener.Loudness(
                                            IntegerArgumentType.getInteger(ctx, "decibels"), false),
                                            p.getServer().overworld().getGameTime());
                                    return 1;
                                })))
                .then(Commands.literal("stage")
                        .then(Commands.argument("stage", IntegerArgumentType.integer(-1, 3))
                                .executes(HauntManager::cmdStage))));
        if (!net.neoforged.fml.loading.FMLEnvironment.production) {
            event.getDispatcher().register(Commands.literal("faceless").requires(src -> src.hasPermission(2))
                    .then(Commands.literal("dev")
                            .then(Commands.literal("dummy").executes(ctx -> com.faceless.DevTools.dummy(ctx.getSource().getPlayerOrException())))
                            .then(Commands.literal("heal").executes(ctx -> com.faceless.DevTools.heal(ctx.getSource().getPlayerOrException())))
                            // (run as a player: they do this, see haunt/PlayerGestures; they sprint on the spot or stop; their health's set)
                            .then(Commands.literal("gesture").then(Commands.argument("kind", IntegerArgumentType.integer(0, PlayerGestures.KINDS - 1))
                                    .executes(ctx -> com.faceless.DevTools.gesture(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "kind"), 0))
                                    .then(Commands.argument("ticks", IntegerArgumentType.integer(0, 6000)).executes(ctx ->
                                            com.faceless.DevTools.gesture(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "kind"),
                                                    IntegerArgumentType.getInteger(ctx, "ticks"))))))
                            .then(Commands.literal("sprint").then(Commands.argument("on", IntegerArgumentType.integer(0, 1)).executes(ctx -> {
                                ctx.getSource().getPlayerOrException().setSprinting(IntegerArgumentType.getInteger(ctx, "on") == 1);
                                return 1;
                            })))
                            // (the first page, up in front of you, without having to find it)
                            .then(Commands.literal("read").executes(ctx -> {
                                com.faceless.network.Net.send(ctx.getSource().getPlayerOrException(), new com.faceless.network.OpenPagePayload(0));
                                return 1;
                            }))
                            .then(Commands.literal("use").then(Commands.argument("on", IntegerArgumentType.integer(0, 1)).executes(ctx -> {
                                ServerPlayer who = ctx.getSource().getPlayerOrException();
                                if (IntegerArgumentType.getInteger(ctx, "on") == 1) who.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
                                else who.stopUsingItem();
                                return 1;
                            })))
                            // (how many jobs you've done for him: 150 and you're his favorite)
                            .then(Commands.literal("jobs").then(Commands.argument("done", IntegerArgumentType.integer(0, 99999)).executes(ctx -> {
                                ctx.getSource().getPlayerOrException().getData(ModAttachments.HAUNT).missionsDone = IntegerArgumentType.getInteger(ctx, "done");
                                return 1;
                            })))
                            .then(Commands.literal("health").then(Commands.argument("left", IntegerArgumentType.integer(1, 20)).executes(ctx -> {
                                ctx.getSource().getPlayerOrException().setHealth(IntegerArgumentType.getInteger(ctx, "left"));
                                return 1;
                            })))
                            // (run as a villager: they're frightened this way, of whoever's nearest, for this long)
                            .then(Commands.literal("mood").then(Commands.argument("mood", IntegerArgumentType.integer(0, 5))
                                    .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 600)).executes(ctx ->
                                            com.faceless.DevTools.mood(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "mood"),
                                                    IntegerArgumentType.getInteger(ctx, "seconds"), null))
                                            .then(Commands.argument("of", net.minecraft.commands.arguments.EntityArgument.entity()).executes(ctx ->
                                                    com.faceless.DevTools.mood(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "mood"),
                                                            IntegerArgumentType.getInteger(ctx, "seconds"),
                                                            net.minecraft.commands.arguments.EntityArgument.getEntity(ctx, "of")))))))));
        }
    }

    private static int cmdBackstab(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        if (!(net.minecraft.commands.arguments.EntityArgument.getEntity(ctx, "attacker") instanceof net.minecraft.world.entity.LivingEntity attacker)
                || !(attacker instanceof ServerPlayer || attacker instanceof net.minecraft.world.entity.npc.Villager)) {
            ctx.getSource().sendFailure(Component.literal("Only a player with the knife, or a villager, can do that."));
            return 0;
        }
        if (!(net.minecraft.commands.arguments.EntityArgument.getEntity(ctx, "victim") instanceof net.minecraft.world.entity.LivingEntity victim)) {
            ctx.getSource().sendFailure(Component.literal("That can't be stabbed."));
            return 0;
        }
        if (attacker instanceof ServerPlayer ap && !ap.getMainHandItem().is(com.faceless.registry.ModItems.KNIFE.get())) {
            ctx.getSource().sendFailure(Component.literal(ap.getGameProfile().getName() + " has to be holding the knife."));
            return 0;
        }
        String no = Backstab.start(attacker, victim, true);
        if (no != null) {
            ctx.getSource().sendFailure(Component.literal(no));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(attacker.getName().getString() + " is behind "
                + victim.getName().getString() + "."), true);
        return 1;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> endingArgs() {
        var root = Commands.literal("ending");
        for (Ending e : Ending.values()) {
            if (e == Ending.NONE) continue;
            root.then(Commands.literal(e.name().toLowerCase()).executes(ctx -> {
                ServerPlayer p = ctx.getSource().getPlayerOrException();
                if (e == Ending.SET_FREE) Endings.setFree(p, "someone");
                else Endings.play(p, e);
                return 1;
            }));
        }
        return root;
    }

    /** /faceless proxy on|off|offer|done|mission <type>: testing the proxy path. */
    /** A proxy command acting on one player: who ran it, or whoever is named after it. */
    private interface ProxyAction {
        int run(CommandContext<CommandSourceStack> ctx, ServerPlayer p) throws CommandSyntaxException;
    }

    /** /faceless house &lt;which&gt; | list | talk [kind] | out &lt;errand&gt; | take | free: put one of their houses up in front of you; who's in; have them say something, or go out; have this player knocked out and locked up in the nearest, or let go. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> houseArgs() {
        var node = Commands.literal("house").then(Commands.literal("list").executes(ctx -> {
            String all = Homes.describe(ctx.getSource().getServer());
            ctx.getSource().sendSuccess(() -> Component.literal(all), false);
            return 1;
        }));
        for (com.faceless.world.ProxyHouse h : com.faceless.world.ProxyHouse.values()) {
            node.then(forPlayer(h.key, (ctx, p) -> {
                var site = Homes.raise(p, h);
                ctx.getSource().sendSuccess(() -> Component.literal(site == null ? "There's no level, open ground for it in front of you." : "The " + h.key + " is in front of you."), true);
                return site == null ? 0 : 1;
            }));
        }
        var talk = forPlayer("talk", (ctx, p) -> {
            String said = Homes.nudge(p, null, null);
            ctx.getSource().sendSuccess(() -> Component.literal(said), false);
            return 1;
        });
        for (String kind : new String[]{"any", "supper", "you", "sent", "dead", "caught"}) {
            talk.then(forPlayer(kind, (ctx, p) -> {
                String said = Homes.nudge(p, null, kind);
                ctx.getSource().sendSuccess(() -> Component.literal(said), false);
                return 1;
            }));
        }
        var out = Commands.literal("out");
        for (String what : Homes.ERRANDS) {
            out.then(forPlayer(what, (ctx, p) -> {
                String said = Homes.nudge(p, what, null);
                ctx.getSource().sendSuccess(() -> Component.literal(said), false);
                return 1;
            }));
        }
        node.then(forPlayer("take", (ctx, p) -> {
            String said = Captured.takeNow(p);
            ctx.getSource().sendSuccess(() -> Component.literal(said), true);
            return 1;
        })).then(forPlayer("free", (ctx, p) -> {
            String said = Captured.letGo(p);
            ctx.getSource().sendSuccess(() -> Component.literal(said), true);
            return 1;
        }));
        return node.then(talk).then(out);
    }

    /** What he's planning (see HisMind). */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> planCommand() {
        var node = forPlayer("plan", (ctx, p) -> {
            ctx.getSource().sendSuccess(() -> Component.literal(HisMind.describe(p)), false);
            return 1;
        });
        for (Foretelling.Goal g : Foretelling.Goal.values()) {
            node.then(forPlayer(g.name().toLowerCase(java.util.Locale.ROOT), (ctx, p) -> {
                HauntData d = p.getData(ModAttachments.HAUNT);
                long now = p.getServer().overworld().getGameTime();
                d.breatherUntil = 0; // (he was asked to)
                if (!HisMind.start(p, d, g, Math.max(2, d.stage(now)), now)) {
                    ctx.getSource().sendFailure(Component.literal("There's nothing he can do toward that from here (or they're there already)."));
                    return 0;
                }
                ctx.getSource().sendSuccess(() -> Component.literal(HisMind.describe(p)), false);
                return 1;
            }));
        }
        return node;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> forPlayer(String name, ProxyAction action) {
        return Commands.literal(name)
                .executes(ctx -> action.run(ctx, ctx.getSource().getPlayerOrException()))
                .then(Commands.argument("player", net.minecraft.commands.arguments.EntityArgument.player())
                        .executes(ctx -> action.run(ctx, net.minecraft.commands.arguments.EntityArgument.getPlayer(ctx, "player"))));
    }

    /**
     * /faceless named list | reset | &lt;who&gt; [player]: the named ones (entity/NamedProxy). list: who's been met and who's
     * dead. reset: all of them back as if nobody had met one. A name: that one, a few steps in front of you, now.
     */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> namedArgs() {
        var node = Commands.literal("named")
                .then(Commands.literal("list").executes(ctx -> {
                    NamedProxies all = NamedProxies.get(ctx.getSource().getServer());
                    long now = ctx.getSource().getServer().overworld().getGameTime();
                    StringBuilder out = new StringBuilder();
                    for (com.faceless.entity.NamedProxy n : com.faceless.entity.NamedProxy.values()) {
                        int state = all.state(n);
                        out.append(out.length() == 0 ? "" : "\n").append(n.key).append(" (").append(n.name).append("): ")
                                .append(state == NamedProxies.DEAD ? "dead" + (all.killer(n).isEmpty() ? "" : ", killed by " + all.killer(n))
                                        : all.about(n, now) ? "about right now" : state == NamedProxies.MET ? "met, still alive" : "not met yet");
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal(out.toString()), false);
                    return 1;
                }))
                .then(Commands.literal("reset").executes(ctx -> {
                    NamedProxies.reset(ctx.getSource().getServer());
                    ctx.getSource().sendSuccess(() -> Component.literal("All the named ones are back, as if nobody had met any of them."), true);
                    return 1;
                }));
        node.then(bondArgs());
        // two of them, in front of you, and the first one turns on the second
        var fight = Commands.literal("quarrel");
        for (com.faceless.entity.NamedProxy a : com.faceless.entity.NamedProxy.values()) {
            var first = Commands.literal(a.key);
            for (com.faceless.entity.NamedProxy b : com.faceless.entity.NamedProxy.values()) {
                if (a != b) first.then(Commands.literal(b.key).executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    ctx.getSource().sendSuccess(() -> Component.literal(NamedProxies.quarrel(p, a, b, ahead(p, 8)) ? a.name + " and " + b.name + " are about to have words." : "There's no room for them here."), false);
                    return 1;
                }));
            }
            fight.then(first);
        }
        node.then(fight);
        for (com.faceless.entity.NamedProxy n : com.faceless.entity.NamedProxy.values()) {
            node.then(forPlayer(n.key, (ctx, p) -> {
                Component said = NamedProxies.summon(p, n, ahead(p, 6));
                ctx.getSource().sendSuccess(() -> said, false);
                return 1;
            }));
        }
        return node;
    }

    /** /faceless named bond ...: how they feel about you; and, for trying it out: set it, have one come and see you, have two argue over you, have him make you choose. */
    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> bondArgs() {
        var bond = Commands.literal("bond").executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            ctx.getSource().sendSuccess(() -> Component.literal(String.join("\n", Bonds.describe(p))), false);
            return 1;
        });
        bond.then(Commands.literal("reset").executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            Bonds.forgetAll(p);
            HauntData d = p.getData(ModAttachments.HAUNT);
            d.heart = 0;
            d.heartLove = d.heartAsked = d.heartRefused = d.young = false;
            ctx.getSource().sendSuccess(() -> Component.literal("Nobody feels anything for you any more."), false);
            return 1;
        }));
        var amount = com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 100);
        bond.then(Commands.literal("him").then(Commands.argument("trust", amount).executes(ctx -> {
            ServerPlayer p = ctx.getSource().getPlayerOrException();
            HauntData d = p.getData(ModAttachments.HAUNT);
            d.heart = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "trust");
            d.nextHeart = 1;
            d.heartRefused = false;
            ctx.getSource().sendSuccess(() -> Component.literal("Slender Man: " + d.heart), false);
            return 1;
        })));
        for (com.faceless.entity.NamedProxy n : com.faceless.entity.NamedProxy.values()) {
            var one = Commands.literal(n.key);
            one.then(Commands.argument("trust", amount).executes(ctx -> {
                ServerPlayer p = ctx.getSource().getPlayerOrException();
                Bonds.set(p, n, com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "trust"));
                ctx.getSource().sendSuccess(() -> Component.literal(String.join("\n", Bonds.describe(p))), false);
                return 1;
            }));
            one.then(Commands.literal("visit").executes(ctx -> {
                ServerPlayer p = ctx.getSource().getPlayerOrException();
                NamedProxies.clear(p.getServer(), n);
                boolean came = Bonds.visit(p, n, com.faceless.entity.Named.Why.VISIT) != null;
                ctx.getSource().sendSuccess(() -> Component.literal(came ? n.name + " is on the way to you." : n.name + " can't get to you here."), false);
                return 1;
            }));
            one.then(Commands.literal("choose").executes(ctx -> {
                Bonds.ultimatum(ctx.getSource().getPlayerOrException(), n);
                return 1;
            }));
            bond.then(one);
        }
        return bond;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> proxyArgs() {
        var mission = Commands.literal("mission");
        for (Proxy.Mission m : Proxy.Mission.values()) {
            if (m == Proxy.Mission.CUSTOM) continue; // (the admin panel, where you can write it)
            mission.then(forPlayer(m.name().toLowerCase(), (ctx, p) -> {
                HauntData d = p.getData(ModAttachments.HAUNT);
                if (!d.proxy) Proxy.become(p, d, now(p));
                Proxy.assign(p, d, now(p), m);
                return 1;
            }));
        }
        // Someone to do the job with: whoever he feels like, one of them by name, or nobody.
        var partner = Commands.literal("partner")
                .then(forPlayer("random", (ctx, p) -> partner(ctx, p, null)))
                .then(forPlayer("none", (ctx, p) -> {
                    Partners.over(p, p.getData(ModAttachments.HAUNT), false);
                    ctx.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " works alone."), false);
                    return 1;
                }));
        for (com.faceless.entity.NamedProxy n : com.faceless.entity.NamedProxy.values()) partner.then(forPlayer(n.key, (ctx, p) -> partner(ctx, p, n)));
        return Commands.literal("proxy")
                .then(partner)
                .then(forPlayer("on", (ctx, p) -> {
                    Proxy.become(p, p.getData(ModAttachments.HAUNT), now(p));
                    return 1;
                }))
                .then(forPlayer("off", (ctx, p) -> {
                    Proxy.release(p, p.getData(ModAttachments.HAUNT), now(p));
                    ctx.getSource().sendSuccess(() -> Component.literal(p.getGameProfile().getName() + " is no longer his proxy."), false);
                    return 1;
                }))
                .then(forPlayer("losttime", (ctx, p) -> {
                    Proxy.loseTime(p, p.getData(ModAttachments.HAUNT));
                    return 1;
                }))
                .then(forPlayer("missing", (ctx, p) -> {
                    int n = Posters.postMissing(p);
                    ctx.getSource().sendSuccess(() -> Component.literal("Put up " + n + " missing posters."), false);
                    return n;
                }))
                // The impossible one (admins only): sixty-four diamonds in a circle of his totems, in a day. Fail: the woods.
                .then(forPlayer("impossible", (ctx, p) -> {
                    HauntData d = p.getData(ModAttachments.HAUNT);
                    if (!d.proxy) Proxy.become(p, d, now(p));
                    Proxy.assign(p, d, now(p), Proxy.Mission.SACRIFICE);
                    return 1;
                }))
                .then(forPlayer("offer", (ctx, p) -> {
                    Proxy.offerMask(p, p.getData(ModAttachments.HAUNT));
                    return 1;
                }))
                .then(forPlayer("done", (ctx, p) -> {
                    HauntData d = p.getData(ModAttachments.HAUNT);
                    Proxy.Mission m = Proxy.Mission.byName(d.missionType);
                    if (m == null) {
                        ctx.getSource().sendFailure(Component.literal(p.getGameProfile().getName() + " has no mission right now."));
                        return 0;
                    }
                    Proxy.progress(p, d, m, d.missionGoal);
                    return 1;
                }))
                .then(mission);
    }

    /** Sends one of the named ones to do their job with them (a job, too, if they've none that suits). */
    private static int partner(CommandContext<CommandSourceStack> ctx, ServerPlayer p, @javax.annotation.Nullable com.faceless.entity.NamedProxy who) {
        HauntData d = p.getData(ModAttachments.HAUNT);
        if (!d.proxy) Proxy.become(p, d, now(p));
        if (!Partners.suits(Proxy.Mission.byName(d.missionType))) Proxy.assign(p, d, now(p), Proxy.Mission.MARK_TREES);
        Partners.over(p, d, false);
        if (who != null) NamedProxies.clear(p.getServer(), who);
        com.faceless.entity.NamedProxy sent = Partners.send(p, d, who);
        if (sent == null) {
            ctx.getSource().sendFailure(Component.literal(who == null ? "There's nobody left to send." : who.name + " is dead in this world. (/faceless named reset brings them all back.)"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal(sent.name + " is on the way to " + p.getGameProfile().getName() + "."), false);
        return 1;
    }

    private static long now(ServerPlayer p) {
        return p.getServer().overworld().getGameTime();
    }

    private static int undoEnding(CommandContext<CommandSourceStack> ctx, java.util.Collection<ServerPlayer> players) {
        int n = 0;
        for (ServerPlayer p : players) if (Endings.undo(p)) n++;
        int count = n;
        if (count == 0) ctx.getSource().sendFailure(Component.literal("Nobody there had an ending to undo."));
        else ctx.getSource().sendSuccess(() -> Component.literal("Undid " + count + " ending(s)."), true);
        return count;
    }

    private static int cmdSummon(CommandContext<CommandSourceStack> ctx, ServerPlayer player) {
        HauntData data = player.getData(ModAttachments.HAUNT);
        int stage = Math.max(1, data.stage(player.getServer().overworld().getGameTime()));
        if (spawnSighting(player, stage, true)) {
            ctx.getSource().sendSuccess(() -> Component.literal("He is here. Turn around."), false);
            return 1;
        }
        ctx.getSource().sendFailure(Component.literal("He couldn't find anywhere to stand. Try somewhere more open."));
        return 0;
    }

    private static int send(ServerPlayer p, int kind, int ticks) {
        com.faceless.network.Net.send(p, new com.faceless.network.MindPayload(kind, ticks));
        return 1;
    }

    private static net.minecraft.core.BlockPos ahead(ServerPlayer p, int far) {
        return net.minecraft.core.BlockPos.containing(p.position().add(p.getViewVector(1f).multiply(1, 0, 1).normalize().scale(far)));
    }

    /** One of his people, a few steps in front of you, masked or marked. */
    private static int placeProxy(ServerPlayer p, boolean masked) {
        var e = com.faceless.entity.ProxyEntity.make(p.serverLevel(), ahead(p, 3), null);
        if (e == null) return 0;
        e.dress(masked, p.getRandom().nextInt(64));
        e.setYRot(p.getYRot() + 180f);
        e.setYHeadRot(p.getYRot() + 180f);
        p.serverLevel().addFreshEntity(e);
        return 1;
    }

    private static int placed(CommandContext<CommandSourceStack> ctx, boolean ok) {
        ctx.getSource().sendSuccess(() -> Component.literal(ok ? "Built." : "No room there (it only builds into open air, on level ground; a well needs earth or stone to dig, with no cave beside it)."), false);
        return ok ? 1 : 0;
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> mindCommand(String name, int kind) {
        return forPlayer(name, (ctx, p) -> {
            Atmosphere.trick(p, kind, p.getRandom());
            return 1;
        });
    }

    private static int holdHim(CommandContext<CommandSourceStack> ctx, boolean hold) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        int n = 0;
        for (FacelessEntity f : p.serverLevel().getEntitiesOfClass(FacelessEntity.class, p.getBoundingBox().inflate(128))) {
            f.setFrozen(hold);
            n++;
        }
        int held = n;
        ctx.getSource().sendSuccess(() -> Component.literal(held == 0 ? "He isn't about." : hold ? "Held where he is." : "Let go."), false);
        return n;
    }

    private static int cmdWoods(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer p = ctx.getSource().getPlayerOrException();
        ServerLevel level = p.serverLevel();
        var found = level.findClosestBiome3d(b -> b.is(com.faceless.world.Woods.BIOME) || b.is(com.faceless.world.Woods.FROZEN), p.blockPosition(), 6400, 32, 64);
        if (found == null) {
            ctx.getSource().sendFailure(Component.literal("None of his woods within 6 km of here (they only grow in newly made forest and taiga)."));
            return 0;
        }
        BlockPos at = found.getFirst();
        level.getChunk(at); // (so there's ground to stand on)
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        p.teleportTo(level, at.getX() + 0.5, y, at.getZ() + 0.5, p.getYRot(), 0f);
        ctx.getSource().sendSuccess(() -> Component.literal("His woods. " + at.getX() + ", " + at.getZ() + "."), false);
        return 1;
    }

    private static int cmdScare(CommandContext<CommandSourceStack> ctx, ScareKind kind, ServerPlayer player) {
        // Asked for directly, a scare always happens if it possibly can (see Torment.trigger's forced mode).
        int stage = Math.max(2, player.getData(ModAttachments.HAUNT).stage(player.getServer().overworld().getGameTime()));
        if (Torment.trigger(player, kind, stage, true)) return 1;
        String why = switch (kind) {
            case GIFT -> "No bed of theirs he could find, or they're looking at it.";
            case STICKS -> "No open ground nearby for his stick figure (it's only ever built into empty air).";
            case FRIEND -> "Nowhere for them to stand nearby.";
            case WAVE, BECKON, CHILD -> hasActiveSighting(player) ? "He's busy with them right now (a hunt, a meeting, or worse)." : "Nowhere for him to stand nearby.";
            case MARK -> "No tree or wall nearby to draw his mark on.";
            default -> "Couldn't do '" + kind.name().toLowerCase() + "' here.";
        };
        ctx.getSource().sendFailure(Component.literal(why));
        return 0;
    }

    private static int cmdAffection(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        HauntData data = player.getData(ModAttachments.HAUNT);
        ctx.getSource().sendSuccess(() -> Component.literal("His regard: " + data.affection + " ("
                + Him.tier(player).name().toLowerCase() + ")" + (data.foughtHim > 0 ? " | fought him " + data.foughtHim + "x" : "")
                + " | jobs done " + data.missionsDone + "/" + Favorite.JOBS), false);
        return 1;
    }

    private static int cmdSetAffection(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        HauntData data = player.getData(ModAttachments.HAUNT);
        int value = IntegerArgumentType.getInteger(ctx, "value");
        Him.set(player, value);
        data.nextDialogue = 0;
        ctx.getSource().sendSuccess(() -> Component.literal("His regard set to " + data.affection + " ("
                + Him.Tier.of(data.affection).name().toLowerCase() + ")."), false);
        return 1;
    }

    private static int cmdForest(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        HauntData data = player.getData(ModAttachments.HAUNT);
        if (data.forest.active) {
            ctx.getSource().sendFailure(Component.literal("You're already in the Dead Forest. Use /faceless forest leave."));
            return 0;
        }
        if (!DeadForest.enter(player, data)) {
            ctx.getSource().sendFailure(Component.literal("The Dead Forest dimension didn't load. Check the game log."));
            return 0;
        }
        return 1;
    }

    private static int cmdForestLeave(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        HauntData data = player.getData(ModAttachments.HAUNT);
        if (!data.forest.active) {
            ctx.getSource().sendFailure(Component.literal("You're not in the Dead Forest."));
            return 0;
        }
        DeadForest.finish(player, data, true); // counts as an escape: items come back
        return 1;
    }

    private static int cmdForestExit(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        ForestState f = player.getData(ModAttachments.HAUNT).forest;
        if (!f.active) {
            ctx.getSource().sendFailure(Component.literal("You're not in the Dead Forest."));
            return 0;
        }
        DeadForest.forceExit(player, f);
        return 1;
    }

    // ---------------------------------------------------------------- forest rules

    /** In the Dead Forest you can't break or build your way out. */
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof Level level && DeadForest.isForest(level) && !event.getPlayer().isCreative()) {
            event.setCanceled(true);
        }
    }

    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof Level level && DeadForest.isForest(level)
                && !(event.getEntity() instanceof net.minecraft.world.entity.player.Player p && p.isCreative())) {
            event.setCanceled(true);
        }
    }

    /** (For the test commands.) Rain, the ground this wet, and every column near the player put right at once. */
    private static int soak(ServerPlayer p, float wetness, boolean storm) {
        ServerLevel lvl = p.serverLevel();
        lvl.setWeatherParameters(0, 20 * 600, true, storm);
        lvl.setRainLevel(1f);
        if (storm) lvl.setThunderLevel(1f);
        com.faceless.world.Puddles.setWetness(lvl, wetness);
        int made = 0;
        for (int dx = -32; dx <= 32; dx++) {
            for (int dz = -32; dz <= 32; dz++) if (com.faceless.world.Puddles.settle(lvl, p.getBlockX() + dx, p.getBlockZ() + dz)) made++;
        }
        return made;
    }

    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        NamedTalk.forget(event.getEntity().getUUID());
        com.faceless.ai.FacelessAI.forget(event.getEntity().getUUID());
        Bonds.forget(event.getEntity().getUUID());
        Scenes.forget(event.getEntity().getUUID());
        if (event.getEntity() instanceof ServerPlayer player) DeadForest.clearLight(player);
    }

    private static int cmdPage(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        HauntData data = player.getData(ModAttachments.HAUNT);
        if (data.pagesCollected >= PageManager.TOTAL) {
            ctx.getSource().sendFailure(Component.literal("All pages already taken."));
            return 0;
        }
        if (PageManager.placeNear(player, data, player.getServer().overworld().getGameTime())) {
            ctx.getSource().sendSuccess(() -> Component.literal(
                    "Page " + (data.pagesCollected + 1) + " is on a tree 16-40 blocks away. Listen for the whisper."), false);
            return 1;
        }
        ctx.getSource().sendFailure(Component.literal("No tree trunks nearby. Try a forest."));
        return 0;
    }

    private static int cmdPages(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        HauntData data = player.getData(ModAttachments.HAUNT);
        data.pagesCollected = IntegerArgumentType.getInteger(ctx, "count");
        ctx.getSource().sendSuccess(() -> Component.literal("Pages collected set to " + data.pagesCollected + "."), false);
        return 1;
    }

    private static int cmdStage(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        HauntData data = player.getData(ModAttachments.HAUNT);
        int stage = IntegerArgumentType.getInteger(ctx, "stage");
        data.stageOverride = stage;
        data.nextSighting = player.getServer().overworld().getGameTime() + 100;
        data.nextScare = player.getServer().overworld().getGameTime() + 600;
        ctx.getSource().sendSuccess(() -> Component.literal(stage < 0
                ? "Faceless stage now follows days survived."
                : "Faceless stage forced to " + stage + ". First sighting in ~5 seconds."), false);
        return 1;
    }

    private static int cmdInfo(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        long next = data.nextSighting < 0 ? -1 : Math.max(0, (data.nextSighting - now) / 20);
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                "Days haunted: %d | Stage: %d%s | Sightings: %d | Next attempt in: %ss | Pages: %d/8%s",
                data.daysHaunted(now), data.stage(now), data.stageOverride >= 0 ? " (forced)" : "",
                data.sightings, next < 0 ? "-" : String.valueOf(next), data.pagesCollected,
                data.hasPage ? String.format(" (waiting at %d %d %d)", data.pageX, data.pageY, data.pageZ) : "")
                + " | Ending: " + data.ending.name().toLowerCase()), false);
        return 1;
    }
}
