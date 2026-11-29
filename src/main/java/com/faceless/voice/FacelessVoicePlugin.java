package com.faceless.voice;

import com.faceless.Faceless;
import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.PlayerDisconnectedEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The bridge to Simple Voice Chat. Simple Voice Chat finds and loads this class itself, and only
 * when it's installed; nothing else in the mod refers to it. It just decodes what each player says
 * and hands plain audio to {@link VoiceListener}.
 */
@ForgeVoicechatPlugin
public class FacelessVoicePlugin implements VoicechatPlugin {
    private final Map<UUID, OpusDecoder> decoders = new ConcurrentHashMap<>();

    @Override
    public String getPluginId() {
        return Faceless.MODID;
    }

    @Override
    public void initialize(VoicechatApi api) {
        VoiceHandler.voiceChatPresent = true;
        Faceless.LOGGER.debug("Voice chat plugin ready.");
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, this::onMicrophone);
        registration.registerEvent(de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent.class, event -> {
            de.maxhenkel.voicechat.api.VoicechatServerApi api = event.getVoicechat();
            // Echoes: a few seconds of audio at one spot in the world, heard by one player only.
            VoiceHandler.echoSink = (listener, at, pcm) -> {
                try {
                    var channel = api.createLocationalAudioChannel(UUID.randomUUID(),
                            api.fromServerLevel(listener.serverLevel()), api.createPosition(at.x, at.y, at.z));
                    if (channel == null) return;
                    channel.setDistance(48f);
                    channel.setFilter(p -> p.getUuid().equals(listener.getUUID()));
                    api.createAudioPlayer(channel, api.createEncoder(), pcm).startPlaying();
                } catch (Throwable t) {
                    Faceless.LOGGER.debug("Voice echo skipped ({})", t.toString());
                }
            };
        });
        registration.registerEvent(de.maxhenkel.voicechat.api.events.VoicechatServerStoppedEvent.class, event -> {
            VoiceHandler.echoSink = null;
            VoiceHandler.forgetAllClips();
        });
        registration.registerEvent(PlayerDisconnectedEvent.class, event -> {
            OpusDecoder decoder = decoders.remove(event.getPlayerUuid());
            if (decoder != null) decoder.close();
            VoiceHandler.LISTENER.forget(event.getPlayerUuid());
            // (their clips are kept: a friend who's logged off is the best voice to use. They go when they're two hours old.)
        });
    }

    private void onMicrophone(MicrophonePacketEvent event) {
        try {
            VoicechatConnection sender = event.getSenderConnection();
            if (sender == null) return;
            UUID id = sender.getPlayer().getUuid();
            byte[] opus = event.getPacket().getOpusEncodedData();
            if (opus == null || opus.length == 0) {
                // An empty packet means they stopped talking.
                OpusDecoder decoder = decoders.get(id);
                if (decoder != null) decoder.resetState();
                return;
            }
            OpusDecoder decoder = decoders.computeIfAbsent(id, k -> event.getVoicechat().createDecoder());
            short[] pcm = decoder.decode(opus);
            if (pcm != null && pcm.length > 0) {
                VoiceHandler.LISTENER.onAudio(id, pcm, event.getPacket().isWhispering(), System.currentTimeMillis());
            }
        } catch (Throwable t) {
            // Never let a bad packet break anyone's voice chat.
            Faceless.LOGGER.debug("Faceless voice: skipped a packet ({})", t.toString());
        }
    }
}
