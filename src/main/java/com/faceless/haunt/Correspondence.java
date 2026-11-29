package com.faceless.haunt;

import com.faceless.ai.FacelessAI;
import com.faceless.ai.FacelessAI.Channel;
import com.faceless.ai.FallbackReplies;
import com.faceless.config.FacelessConfig;
import com.faceless.entity.FacelessEntity;
import com.faceless.registry.ModAttachments;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * He writes back. Signs near his shrine get a sign in reply, letters (books) left in the barrel get a
 * letter back, and once he's curious about you he listens to what you say in chat.
 *
 * Everything he's told goes through {@link FacelessAI}, which uses the Groq key if there is one and
 * his hand-written lines if not. Real distress always gets the gentle out-of-character answer.
 */
public final class Correspondence {
    private Correspondence() {}

    public static final int SIGN_RADIUS = 8;

    // ================================================================ delayed replies

    private record Delayed(long due, UUID player, Consumer<ServerPlayer> action) {}

    private static final List<Delayed> DELAYED = new ArrayList<>();

    /**
     * Run {@code action} on the server thread {@code ticks} from now, if the player is still online.
     * It gets the player as they are then (dying or relogging makes a new player object).
     */
    public static void later(ServerPlayer player, int ticks, Consumer<ServerPlayer> action) {
        DELAYED.add(new Delayed(player.getServer().getTickCount() + ticks, player.getUUID(), action));
    }

    /** Wraps a reply callback so it runs with the player as they are when the reply arrives. */
    public static Consumer<FacelessAI.Reply> forPlayer(ServerPlayer player, BiConsumer<ServerPlayer, FacelessAI.Reply> then) {
        MinecraftServer server = player.getServer();
        UUID id = player.getUUID();
        return reply -> {
            ServerPlayer now = server.getPlayerList().getPlayer(id);
            if (now != null) then.accept(now, reply);
        };
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        if (DELAYED.isEmpty()) return;
        MinecraftServer server = event.getServer();
        long now = server.getTickCount();
        List<Delayed> ready = new ArrayList<>();
        for (Iterator<Delayed> it = DELAYED.iterator(); it.hasNext(); ) {
            Delayed d = it.next();
            if (now < d.due()) continue;
            it.remove();
            ready.add(d);
        }
        for (Delayed d : ready) {
            ServerPlayer player = server.getPlayerList().getPlayer(d.player());
            if (player != null) d.action().accept(player);
        }
    }

    /** A closed world takes its unsent replies with it. */
    public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
        DELAYED.clear();
        com.faceless.voice.VoiceHandler.LISTENER.clear();
        com.faceless.voice.VoiceHandler.forgetAllClips();
    }

    // ================================================================ shared

    /** What he decided to do about what you said (a step behind you, a knock...), a moment after he says it. */
    public static void act(ServerPlayer player, FacelessAI.Reply reply) {
        String action = reply.action();
        if (action == null || action.isBlank() || action.equalsIgnoreCase("none")) return;
        later(player, 30 + player.getRandom().nextInt(50), q -> TalkActions.run(q, action));
    }

    // ================================================================ the slow burn

    /**
     * He says nothing at all, in chat or out loud, until he has shown himself to you: your first real
     * sighting, at his own slow pace (or an admin moved your story on). His proxies he has already chosen.
     */
    public static boolean hasShownHimself(HauntData d, long now) {
        return d.proxy || d.stageOverride >= 1 || (d.sightings > 0 && d.stage(now) >= 1);
    }

    private static final java.util.Map<UUID, Long> NAME_REACTION = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Before he has shown himself, saying his name gets no answer. Only, very rarely (once a day at most),
     * a knock somewhere close, or a step behind you. Newcomers' quiet days: nothing at all.
     */
    public static void heardHisName(ServerPlayer player, HauntData data, long now) {
        if (data.stageOverride < 0 && now - data.firstTick < FacelessConfig.quietDays() * HauntData.DAY) return;
        if (player.level().dimension() != Level.OVERWORLD || data.forest.active || data.ending.stopsHaunting()) return;
        Long next = NAME_REACTION.get(player.getUUID());
        if (next != null && now < next) return;
        if (player.getRandom().nextFloat() >= 0.08f) return;
        NAME_REACTION.put(player.getUUID(), now + HauntData.DAY);
        String action = player.getRandom().nextBoolean() ? "knock" : "footsteps";
        later(player, 60 + player.getRandom().nextInt(120), q -> TalkActions.run(q, action));
    }

    /** How likely he is to answer someone he doesn't know (when they say his name): more, the bolder he gets. */
    public static float strangerChance(int stage) {
        return stage <= 1 ? 0.12f : stage == 2 ? 0.2f : 0.3f;
    }

    /** How long he stays quiet after answering: strangers get a few lines a day; the ones he loves, much more. */
    public static long replyGap(ServerPlayer player) {
        Romance.Tier tier = Romance.tier(player);
        if (tier.ordinal() < Romance.Tier.CURIOUS.ordinal()) return HauntData.DAY / 4;
        return tier == Romance.Tier.CURIOUS ? 20 * 60 : 20 * 20;
    }

    /** Someone he doesn't know yet, or doesn't like: they get one short, cold line, never a conversation. */
    public static boolean stranger(ServerPlayer player) {
        return Romance.tier(player).ordinal() < Romance.Tier.CURIOUS.ordinal();
    }

    /** The gentle out-of-character message: plain white text, clearly not him. */
    public static void sendGentle(ServerPlayer player) {
        player.sendSystemMessage(Component.literal(FallbackReplies.GENTLE).withStyle(ChatFormatting.WHITE));
    }

    /** Affection from what was written. A friend writing at your shrine counts for you (matchmaker). */
    public static void applyAffection(ServerPlayer owner, String author, int delta, String what) {
        if (delta == 0) return;
        boolean friend = !author.equalsIgnoreCase(owner.getGameProfile().getName());
        if (friend && delta > 0) {
            // Remember who helped: the matchmaker ending.
            ServerPlayer f = owner.getServer().getPlayerList().getPlayerByName(author);
            if (f != null) owner.getData(ModAttachments.HAUNT).friendCredit.merge(f.getUUID(), delta, Integer::sum);
        }
        String feedback;
        if (friend) {
            feedback = delta > 0 ? "he liked what " + author + " " + what + " about you."
                    : "he didn't like what " + author + " " + what + ".";
        } else {
            feedback = delta > 0 ? "he liked what you " + what + "." : "he didn't like what you " + what + ".";
        }
        Romance.add(owner, delta, feedback);
    }

    // ================================================================ signs

    /** Reads every sign within {@link #SIGN_RADIUS} blocks of this player's shrine. Called every second. */
    public static void scanSigns(ServerPlayer player, HauntData data, long now) {
        if (!data.hasShrine || now < data.nextSignScan) return;
        data.nextSignScan = now + 100; // every 5 s
        ServerLevel level = player.serverLevel();
        BlockPos shrine = new BlockPos(data.shrineX, data.shrineY, data.shrineZ);
        if (!level.isLoaded(shrine) || player.blockPosition().distSqr(shrine) > 96 * 96) return;

        for (SignBlockEntity sign : signsNear(level, shrine, SIGN_RADIUS)) {
            String text = signText(sign);
            if (text.isEmpty()) continue;
            String key = signKey(sign.getBlockPos(), text);
            if (data.answeredSigns.contains(key)) continue;
            data.markSignAnswered(key);
            answerSign(player, sign.getBlockPos(), text, authorNear(player, sign.getBlockPos()));
            return; // one at a time: he takes his time
        }
    }

    public static List<SignBlockEntity> signsNear(ServerLevel level, BlockPos center, int radius) {
        List<SignBlockEntity> signs = new ArrayList<>();
        for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++) {
            for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof SignBlockEntity sign && !sign.isRemoved()
                            && sign.getBlockPos().distSqr(center) <= radius * radius) {
                        signs.add(sign);
                    }
                }
            }
        }
        return signs;
    }

    /** Everything written on a sign, front then back, as one line. */
    public static String signText(SignBlockEntity sign) {
        StringBuilder sb = new StringBuilder();
        for (SignText side : new SignText[] {sign.getFrontText(), sign.getBackText()}) {
            for (Component line : side.getMessages(false)) {
                String s = line.getString().trim();
                if (!s.isEmpty()) sb.append(sb.isEmpty() ? "" : " ").append(s);
            }
        }
        return sb.toString();
    }

    public static String signKey(BlockPos pos, String text) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ() + "#" + Integer.toHexString(text.hashCode());
    }

    /** Whoever is standing closest to the sign wrote it; if nobody is, the shrine's owner did. */
    private static String authorNear(ServerPlayer owner, BlockPos pos) {
        ServerPlayer nearest = null;
        double best = 10 * 10;
        for (ServerPlayer p : owner.serverLevel().players()) {
            double d = p.distanceToSqr(Vec3.atCenterOf(pos));
            if (!p.isSpectator() && d < best) {
                best = d;
                nearest = p;
            }
        }
        return (nearest != null ? nearest : owner).getGameProfile().getName();
    }

    private static void answerSign(ServerPlayer player, BlockPos signPos, String text, String author) {
        com.faceless.ai.Events.note(player, "letter", "they left you a sign at your shrine");
        FacelessAI.respond(player, author, Channel.SIGN, text, forPlayer(player, (p, reply) -> {
            if (reply.text().equals(FallbackReplies.GENTLE)) {
                sendGentle(p);
                return;
            }
            applyAffection(p, author, reply.affectionDelta(), "wrote");
            // He writes when you're not watching: give it a few seconds.
            later(p, 60 + p.getRandom().nextInt(100), q -> deliverSign(q, signPos, reply.text()));
        }));
    }

    /** Places his reply sign beside theirs, or, if there's no room or you're watching, nails it to a tree instead. */
    private static void deliverSign(ServerPlayer player, BlockPos near, String text) {
        if (player.level().dimension() != Level.OVERWORLD) {
            Romance.whisper(player, text); // you left before he could write it down
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos spot = findSignSpot(level, near, player);
        if (spot == null) {
            if (!PageManager.leaveNote(player, text)) Romance.whisper(player, text);
            else Romance.whisper(player, "no room by your sign. i left it on a tree.");
            return;
        }
        // Writing turned toward you (the same way a sign faces you when you place it yourself).
        double dx = player.getX() - (spot.getX() + 0.5), dz = player.getZ() - (spot.getZ() + 0.5);
        float yawSignToPlayer = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
        BlockState state = Blocks.DARK_OAK_SIGN.defaultBlockState()
                .setValue(StandingSignBlock.ROTATION, RotationSegment.convertToSegment(yawSignToPlayer));
        if (!state.canSurvive(level, spot)) {
            if (!PageManager.leaveNote(player, text)) Romance.whisper(player, text);
            return;
        }
        level.setBlock(spot, state, Block.UPDATE_ALL);
        if (level.getBlockEntity(spot) instanceof SignBlockEntity sign) {
            SignText signText = new SignText().setColor(DyeColor.RED);
            List<String> lines = wrap(text, 15, 4);
            for (int i = 0; i < lines.size(); i++) signText = signText.setMessage(i, Component.literal(lines.get(i)));
            sign.setText(signText, true);
            sign.setWaxed(true);
            // His own sign is never answered.
            player.getData(ModAttachments.HAUNT).markSignAnswered(signKey(spot, signText(sign)));
        }
        level.sendParticles(ParticleTypes.SMOKE, spot.getX() + 0.5, spot.getY() + 0.8, spot.getZ() + 0.5, 8, 0.2, 0.3, 0.2, 0.01);
    }

    /** A block of pure air on solid ground next to their sign, out of your sight. Never replaces anything. */
    @Nullable
    private static BlockPos findSignSpot(ServerLevel level, BlockPos near, ServerPlayer viewer) {
        for (int r = 1; r <= 3; r++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -r; dx <= r; dx++) {
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        BlockPos p = near.offset(dx, dy, dz);
                        if (!level.isLoaded(p) || !level.getBlockState(p).isAir()) continue;
                        if (!level.getBlockState(p.above()).isAir()) continue;
                        if (!level.getBlockState(p.below()).isSolid()) continue;
                        if (Torment.isInView(viewer, Vec3.atCenterOf(p))) continue;
                        return p;
                    }
                }
            }
        }
        return null;
    }

    /** Word-wraps {@code text} into at most {@code maxLines} lines of {@code width} characters. */
    public static List<String> wrap(String text, int width, int maxLines) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            while (word.length() > width) { // a word too long for one line
                if (!line.isEmpty()) { lines.add(line.toString()); line.setLength(0); }
                lines.add(word.substring(0, width));
                word = word.substring(width);
            }
            if (line.isEmpty()) line.append(word);
            else if (line.length() + 1 + word.length() <= width) line.append(' ').append(word);
            else { lines.add(line.toString()); line.setLength(0); line.append(word); }
        }
        if (!line.isEmpty()) lines.add(line.toString());
        if (lines.size() > maxLines) {
            lines = new ArrayList<>(lines.subList(0, maxLines));
            String last = lines.get(maxLines - 1);
            lines.set(maxLines - 1, (last.length() >= width ? last.substring(0, width - 1) : last) + "…");
        }
        return lines;
    }

    // ================================================================ books in the shrine

    public static boolean isLetter(ItemStack stack) {
        return stack.is(Items.WRITABLE_BOOK) || stack.is(Items.WRITTEN_BOOK);
    }

    /** All the writing in a book and quill or a signed book. Empty if it's blank. */
    public static String bookText(ItemStack stack) {
        WritableBookContent writable = stack.get(DataComponents.WRITABLE_BOOK_CONTENT);
        if (writable != null) {
            return writable.getPages(false).map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.joining("\n\n"));
        }
        WrittenBookContent written = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (written != null) {
            return written.getPages(false).stream().map(c -> c.getString().trim()).filter(s -> !s.isEmpty())
                    .collect(Collectors.joining("\n\n"));
        }
        return "";
    }

    /** Who signed a book, if it was signed by someone on the server; else the shrine's owner. */
    private static String bookAuthor(ServerPlayer owner, ItemStack stack) {
        WrittenBookContent written = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (written != null && owner.getServer().getPlayerList().getPlayerByName(written.author()) != null) {
            return written.author();
        }
        return owner.getGameProfile().getName();
    }

    /** A letter was found in the barrel (and already taken out). He reads it and writes back. */
    static void answerBook(ServerPlayer player, ItemStack book, String text) {
        String author = bookAuthor(player, book);
        com.faceless.ai.Events.note(player, "letter", "they wrote you a letter");
        FacelessAI.respond(player, author, Channel.BOOK, text, forPlayer(player, (p, reply) -> {
            if (reply.text().equals(FallbackReplies.GENTLE)) {
                sendGentle(p);
                return;
            }
            applyAffection(p, author, reply.affectionDelta(), "wrote");
            ItemStack letter = Romance.loveLetter(p.getGameProfile().getName(), reply.text());
            HauntData data = p.getData(ModAttachments.HAUNT);
            boolean home = p.level().dimension() == Level.OVERWORLD;
            Container barrel = data.hasShrine && home ? Romance.shrineBarrel(p, data) : null;
            if (barrel != null) {
                for (int i = 0; i < barrel.getContainerSize(); i++) {
                    if (barrel.getItem(i).isEmpty()) {
                        barrel.setItem(i, letter);
                        barrel.setChanged();
                        Romance.musicBox(p, Vec3.atCenterOf(new BlockPos(data.shrineX, data.shrineY, data.shrineZ)));
                        return;
                    }
                }
            }
            // Barrel full or gone: it's on the stump instead.
            BlockPos stump = new BlockPos(data.shrineX, data.shrineY, data.shrineZ);
            ServerLevel overworld = p.getServer().overworld();
            if (!data.hasShrine || !overworld.isLoaded(stump)) {
                if (!p.getInventory().add(letter)) p.drop(letter, false); // no shrine: he slips it into your pocket
                return;
            }
            ItemEntity item = new ItemEntity(overworld, stump.getX() + 0.5, stump.getY() + 1.2, stump.getZ() + 0.5, letter);
            item.setDeltaMovement(Vec3.ZERO);
            item.setUnlimitedLifetime();
            overworld.addFreshEntity(item);
            Romance.musicBox(p, Vec3.atCenterOf(stump));
        }));
    }

    // ================================================================ chat

    private static final String[] MENTIONS = {"faceless", "slender", "tall man", "no face", "man in the woods",
            "are you there", "are you watching", "is someone there", "is anyone there", "stalker", "who's there", "whos there"};

    private static final java.util.Map<java.util.UUID, Long> CUSS_COOLDOWN = new java.util.concurrent.ConcurrentHashMap<>();

    public static boolean mentionsHim(String message) {
        String m = message.toLowerCase(Locale.ROOT);
        for (String k : MENTIONS) if (m.contains(k)) return true;
        return false;
    }

    /** True if he would hear this: you mentioned him, he's close by, or he whispered to you in the last minute. */
    public static boolean listening(ServerPlayer player, HauntData data, String message, long now) {
        if (mentionsHim(message)) return true;
        if (now - data.lastWhisper <= 20 * 60) return true;
        return !player.serverLevel().getEntitiesOfClass(FacelessEntity.class, player.getBoundingBox().inflate(48),
                f -> f.isVictim(player)).isEmpty();
    }

    /** How long after he speaks that what you type goes only to him (30 seconds). */
    public static final long CONVERSATION = 20 * 30;

    /** He just spoke to you: for a little while, what you type is for him alone. */
    public static void openConversation(ServerPlayer player, HauntData data, long now) {
        data.conversationUntil = now + CONVERSATION;
    }

    public static boolean inConversation(ServerPlayer player) {
        return player.getServer().overworld().getGameTime() < player.getData(ModAttachments.HAUNT).conversationUntil;
    }

    public static void onChat(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        String message = event.getRawText();
        if (!FacelessConfig.SPEC.isLoaded() || !FacelessConfig.LISTEN_TO_CHAT.get()) return;
        MinecraftServer server = player.getServer();
        if (server == null) return;
        if (inConversation(player)) {
            // Talking to him: nobody else sees it. You see your own words, like any chat message.
            event.setCanceled(true);
            player.sendSystemMessage(Component.translatable("chat.type.text", player.getDisplayName(), Component.literal(message)));
            server.execute(() -> handleConversation(player, message));
            return;
        }
        // Chat can arrive off the main thread; do the real work on it.
        server.execute(() -> handleChat(player, message));
    }

    /** A reply you typed to him, privately: he always answers, a moment later, and keeps listening. */
    private static void handleConversation(ServerPlayer player, String message) {
        if (player.isRemoved()) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        long now = player.getServer().overworld().getGameTime();
        if (FallbackReplies.isDistress(message)) {
            later(player, 40, Correspondence::sendGentle);
            return;
        }
        openConversation(player, data, now); // he's still listening
        String name = player.getGameProfile().getName();
        FacelessAI.respond(player, name, stranger(player) ? Channel.TERSE : Channel.CHAT, message, forPlayer(player, (p, reply) -> {
            if (reply.text().equals(FallbackReplies.GENTLE)) {
                sendGentle(p);
                return;
            }
            boolean farewell = FallbackReplies.isFarewell(message);
            // He takes a moment, longer for longer answers, as if he's choosing every word.
            int delay = Math.min(110, 25 + reply.text().length() / 2 + p.getRandom().nextInt(30));
            later(p, delay, q -> {
                applyAffection(q, name, reply.affectionDelta(), "said");
                Romance.whisper(q, reply.text());
                act(q, reply);
                HauntData qd = q.getData(ModAttachments.HAUNT);
                if (farewell || "leave".equals(reply.action())) qd.conversationUntil = 0; // goodbye: chat goes back to normal
                else openConversation(q, qd, q.getServer().overworld().getGameTime());
            });
        }));
    }

    private static void handleChat(ServerPlayer player, String message) {
        if (player.isRemoved()) return;
        HauntData data = player.getData(ModAttachments.HAUNT);
        if (data.forest.active) return; // the Dead Forest is not the place for talking
        long now = player.getServer().overworld().getGameTime();

        // Someone in real distress always gets the gentle answer, whatever he feels about them.
        if (FallbackReplies.isDistress(message)) {
            later(player, 40, Correspondence::sendGentle);
            return;
        }
        // Talking about him in public chat tells everyone: he'd rather you kept him secret.
        if (mentionsHim(message)) Trust.told(player);
        // Swearing at him in public chat: he hears it, whoever you are and however he feels about you.
        boolean punished = false;
        if (mentionsHim(message) && FallbackReplies.cusses(message) && player.level().dimension() == Level.OVERWORLD) {
            Long until = CUSS_COOLDOWN.get(player.getUUID());
            if (until == null || now >= until) {
                CUSS_COOLDOWN.put(player.getUUID(), now + 20 * 30);
                Romance.add(player, -4, "he heard you swear at him.");
                punished = true;
            }
        }
        final boolean alreadyPunished = punished;
        if (player.level().dimension() != Level.OVERWORLD) return;
        // The slow burn: until he has shown himself, no words at all.
        if (!hasShownHimself(data, now)) {
            if (mentionsHim(message)) heardHisName(player, data, now);
            return;
        }
        if (!listening(player, data, message, now)) return;
        if (now < data.nextChatReply) return;
        // Someone he doesn't know (or doesn't like) has to say his name, and even then mostly gets silence:
        // now and then one cold line. He answers the ones he cares about far more.
        boolean stranger = stranger(player);
        float chance = stranger ? (mentionsHim(message) ? strangerChance(data.stage(now)) : 0f)
                : Romance.tier(player) == Romance.Tier.CURIOUS ? 0.5f : 0.85f;
        if (player.getRandom().nextFloat() >= chance) {
            data.nextChatReply = now + 20 * 8; // he heard you. he doesn't answer.
            return;
        }
        data.nextChatReply = now + replyGap(player);

        String name = player.getGameProfile().getName();
        // Once he's fond of you, now and then he writes his answer on a page instead of saying it.
        boolean page = Romance.tier(player).ordinal() >= Romance.Tier.FOND.ordinal() && player.getRandom().nextInt(4) == 0;
        Channel channel = page ? Channel.PAGE : stranger ? Channel.TERSE : Channel.CHAT;
        FacelessAI.respond(player, name, channel, message, forPlayer(player, (p, reply) -> {
            if (reply.text().equals(FallbackReplies.GENTLE)) {
                sendGentle(p);
                return;
            }
            int delay = 40 + p.getRandom().nextInt(61); // 2-5 seconds: he's thinking
            later(p, delay, q -> {
                applyAffection(q, name, alreadyPunished ? Math.max(0, reply.affectionDelta()) : reply.affectionDelta(), "said");
                if (page && PageManager.leaveNote(q, reply.text())) {
                    Romance.whisper(q, "i wrote you an answer. it's on a tree near you.");
                } else {
                    Romance.whisper(q, reply.text());
                    act(q, reply);
                }
            });
        }));
    }
}
