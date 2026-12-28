package com.faceless.registry;

import com.faceless.Faceless;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Some sounds are synthesized by tools/GenSounds.java. His static, the drone, the sting, the knock, things in your hands, heartbeat, teleport, music_box, hum, the tendril sounds, footsteps and twigs are
 * public-domain (CC0) recordings from OpenGameArt, trimmed and mixed (credits in the README).
 *
 * <p>Only the music is streamed (sounds.json): there are eight places for streamed sounds in all, and a night's crickets and wind took
 * every one of them, so that anything else (the drone before a scare) was never heard.
 */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(Registries.SOUND_EVENT, Faceless.MODID);

    public static final DeferredHolder<SoundEvent, SoundEvent> STATIC_LOOP = register("static_loop");
    public static final DeferredHolder<SoundEvent, SoundEvent> DRONE = register("drone");
    public static final DeferredHolder<SoundEvent, SoundEvent> SIGHTING_STING = register("sighting_sting");
    public static final DeferredHolder<SoundEvent, SoundEvent> JUMPSCARE = register("jumpscare");
    public static final DeferredHolder<SoundEvent, SoundEvent> WHISPER = register("whisper");
    public static final DeferredHolder<SoundEvent, SoundEvent> BREATH = register("breath");
    public static final DeferredHolder<SoundEvent, SoundEvent> KNOCK = register("knock");
    public static final DeferredHolder<SoundEvent, SoundEvent> HEARTBEAT = register("heartbeat");
    public static final DeferredHolder<SoundEvent, SoundEvent> TEAR = register("tear");
    public static final DeferredHolder<SoundEvent, SoundEvent> TELEPORT = register("teleport");
    public static final DeferredHolder<SoundEvent, SoundEvent> MUSIC_BOX = register("music_box");
    public static final DeferredHolder<SoundEvent, SoundEvent> HUM = register("hum");
    public static final DeferredHolder<SoundEvent, SoundEvent> TENDRILS = register("tendrils");
    public static final DeferredHolder<SoundEvent, SoundEvent> TENDRIL_LASH = register("tendril_lash");
    public static final DeferredHolder<SoundEvent, SoundEvent> FOOTSTEP = register("footstep");
    public static final DeferredHolder<SoundEvent, SoundEvent> TWIG = register("twig");
    public static final DeferredHolder<SoundEvent, SoundEvent> CROW = register("crow");
    /** An owl in the trees at night, and wolves howling far off (see client/NightCalls). */
    public static final DeferredHolder<SoundEvent, SoundEvent> OWL = register("owl");
    public static final DeferredHolder<SoundEvent, SoundEvent> HOWL = register("howl");
    /** The impaling (haunt/Impaling): something dragged in the dark, and the branch going through. */
    public static final DeferredHolder<SoundEvent, SoundEvent> IMPALE_DRAG = register("impale_drag");
    public static final DeferredHolder<SoundEvent, SoundEvent> IMPALE_STAB = register("impale_stab");
    /** The night chorus (see client/NightCalls): crickets all night, one close by, frogs, a poorwill. */
    public static final DeferredHolder<SoundEvent, SoundEvent> NIGHT_CRICKETS = register("night_crickets");
    public static final DeferredHolder<SoundEvent, SoundEvent> CRICKET = register("cricket");
    /** A patch of crickets somewhere in the grass round you: a loop that sits in one place. */
    public static final DeferredHolder<SoundEvent, SoundEvent> CRICKET_PATCH = register("cricket_patch");
    public static final DeferredHolder<SoundEvent, SoundEvent> FROG = register("frog");
    public static final DeferredHolder<SoundEvent, SoundEvent> POORWILL = register("poorwill");
    public static final DeferredHolder<SoundEvent, SoundEvent> WIND = register("wind");
    /** Your own breathing, in the dark: calm, out of breath, frightened (see client/PlayerBreath). */
    public static final DeferredHolder<SoundEvent, SoundEvent> BREATH_CALM = register("breath.calm");
    public static final DeferredHolder<SoundEvent, SoundEvent> BREATH_FAST = register("breath.fast");
    public static final DeferredHolder<SoundEvent, SoundEvent> BREATH_SCARED = register("breath.scared");
    /** Thunder, by how far off the lightning was: a crack and a boom, a boom that rolls, a long low rumble (see client/Thunder). */
    public static final DeferredHolder<SoundEvent, SoundEvent> THUNDER_CLOSE = register("thunder.close");
    public static final DeferredHolder<SoundEvent, SoundEvent> THUNDER_MID = register("thunder.mid");
    public static final DeferredHolder<SoundEvent, SoundEvent> THUNDER_FAR = register("thunder.far");
    public static final DeferredHolder<SoundEvent, SoundEvent> STEP_GRASS = register("step.grass");
    public static final DeferredHolder<SoundEvent, SoundEvent> STEP_GRAVEL = register("step.gravel");
    public static final DeferredHolder<SoundEvent, SoundEvent> STEP_WOOD = register("step.wood");
    public static final DeferredHolder<SoundEvent, SoundEvent> STEP_STONE = register("step.stone");
    public static final DeferredHolder<SoundEvent, SoundEvent> STEP_WET = register("step.wet");
    /** The wind in his woods (the biome plays it, on a loop, while you're in there). */
    public static final DeferredHolder<SoundEvent, SoundEvent> WOODS_AMBIENCE = register("woods_ambience");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLOOR_CREAK = register("floor_creak");
    public static final DeferredHolder<SoundEvent, SoundEvent> TV_STATIC = register("tv_static");
    public static final DeferredHolder<SoundEvent, SoundEvent> COUGH = register("cough");
    public static final DeferredHolder<SoundEvent, SoundEvent> EAR_RINGING = register("ear_ringing");
    /** The same as the sting without the breath before it: for when it has to land on the moment. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SIGHTING_HIT = register("sighting_hit");
    /** Things in your hands (tools/import_better_sounds.py). */
    public static final DeferredHolder<SoundEvent, SoundEvent> KNIFE_SWING = register("knife_swing");
    public static final DeferredHolder<SoundEvent, SoundEvent> KNIFE_HIT = register("knife_hit");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLASHLIGHT_ON = register("flashlight_on");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLASHLIGHT_OFF = register("flashlight_off");
    public static final DeferredHolder<SoundEvent, SoundEvent> PAGE_TEAR = register("page_tear");
    public static final DeferredHolder<SoundEvent, SoundEvent> CAMCORDER = register("camcorder");
    public static final DeferredHolder<SoundEvent, SoundEvent> RADIO_KEY = register("radio_key");
    public static final DeferredHolder<SoundEvent, SoundEvent> AXE_CHOP = register("axe_chop");
    /** Who it is, before you see them: Ticci-Toby, Clockwork (client/Following), Firebrand, Laughing Jack (entity/Named). */
    public static final DeferredHolder<SoundEvent, SoundEvent> NECK_CRACK = register("neck_crack");
    public static final DeferredHolder<SoundEvent, SoundEvent> TICKING = register("ticking");
    public static final DeferredHolder<SoundEvent, SoundEvent> LIGHTER = register("lighter");
    public static final DeferredHolder<SoundEvent, SoundEvent> JACK_LAUGH = register("jack_laugh");
    /** The named ones at supper, as you hear it from outside the house (haunt/Homes). */
    public static final DeferredHolder<SoundEvent, SoundEvent> SUPPER = register("supper");
    /** Somebody over your shoulder, put down, on and off the hook, hanged from a branch (death/Carrying). */
    public static final DeferredHolder<SoundEvent, SoundEvent> BODY_LIFT = register("body_lift");
    public static final DeferredHolder<SoundEvent, SoundEvent> BODY_DROP = register("body_drop");
    public static final DeferredHolder<SoundEvent, SoundEvent> BODY_HOOK = register("body_hook");
    public static final DeferredHolder<SoundEvent, SoundEvent> BODY_UNHOOK = register("body_unhook");
    public static final DeferredHolder<SoundEvent, SoundEvent> BODY_HANG = register("body_hang");
    /** More things in your hands, and theirs. (FLARE_BURN is a loop: client/Following.) */
    public static final DeferredHolder<SoundEvent, SoundEvent> MASK_ON = register("mask_on");
    public static final DeferredHolder<SoundEvent, SoundEvent> MASK_OFF = register("mask_off");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLARE_LIGHT = register("flare_light");
    public static final DeferredHolder<SoundEvent, SoundEvent> FLARE_BURN = register("flare_burn");
    public static final DeferredHolder<SoundEvent, SoundEvent> HAMMER = register("hammer");
    public static final DeferredHolder<SoundEvent, SoundEvent> SHARPEN = register("sharpen");
    /** More of who it is before you see them (entity/Named). */
    public static final DeferredHolder<SoundEvent, SoundEvent> MASKY_PIPE = register("masky_pipe");
    public static final DeferredHolder<SoundEvent, SoundEvent> DEADHEAD_CHAIN = register("deadhead_chain");
    public static final DeferredHolder<SoundEvent, SoundEvent> ANN_SHEARS = register("ann_shears");
    public static final DeferredHolder<SoundEvent, SoundEvent> JUDGE_SWORD = register("judge_sword");
    public static final DeferredHolder<SoundEvent, SoundEvent> PERSOLUS_STICK = register("persolus_stick");
    public static final DeferredHolder<SoundEvent, SoundEvent> PUPPETEER_STRINGS = register("puppeteer_strings");
    public static final DeferredHolder<SoundEvent, SoundEvent> CURSOR_GLITCH = register("cursor_glitch");
    public static final DeferredHolder<SoundEvent, SoundEvent> OBSERVER_CAMERA = register("observer_camera");
    public static final DeferredHolder<SoundEvent, SoundEvent> JEFF_LAUGH = register("jeff_laugh");
    public static final DeferredHolder<SoundEvent, SoundEvent> NINA_GIGGLE = register("nina_giggle");
    public static final DeferredHolder<SoundEvent, SoundEvent> JACK_BREATH = register("jack_breath");
    public static final DeferredHolder<SoundEvent, SoundEvent> XVIRUS_COUGH = register("xvirus_cough");
    /** Odd ambient music for night and the woods, and the Dead Forest's own track (CC0, OpenGameArt). */
    public static final DeferredHolder<SoundEvent, SoundEvent> AMBIENT_MUSIC = register("music.ambient");
    public static final DeferredHolder<SoundEvent, SoundEvent> FOREST_MUSIC = register("music.dead_forest");

    private static DeferredHolder<SoundEvent, SoundEvent> register(String name) {
        return SOUNDS.register(name, () -> SoundEvent.createVariableRangeEvent(Faceless.id(name)));
    }

    private ModSounds() {}
}
