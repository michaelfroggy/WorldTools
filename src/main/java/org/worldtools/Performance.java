package org.worldtools;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.*;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.Display;
import org.worldtools.mixin.TextAccess;

/** Timed resource references and rich text. Never records microphone or system audio. */
final class Performance {
    static final String FILE = "performance.dat";
    static final int MAX_CUES = 100_000;
    static final int MAX_LINES = 24_000;
    private final Map<UUID, NavigableMap<Integer,Tag>> lines = new LinkedHashMap<>();
    private final Map<UUID,UUID> aliases = new HashMap<>();
    private final Map<List<Double>,UUID> singers = new HashMap<>();
    private final Map<UUID,Component> last = new HashMap<>();
    private final Set<UUID> visible = new HashSet<>();
    private final Map<Integer,List<Cue>> sounds = new TreeMap<>();
    private final Map<String,Cue> playing = new HashMap<>();
    int duration = 1;
    int soundCount, lineCount;
    boolean limited;

    static boolean musical(String value) {
        return value.indexOf('♪') >= 0 || value.indexOf('♫') >= 0 || value.indexOf('♬') >= 0
                || value.indexOf('♩') >= 0;
    }

    void sample(Display.TextDisplay display, int tick) {
        Component component = ((TextAccess)display).worldtools$text();
        UUID id = display.getUUID();
        if (!aliases.containsKey(id) && !musical(component.getString())) return;
        // A plugin may respawn a new text entity on every word at a fixed microphone.
        UUID anchor = aliases.computeIfAbsent(id, ignored -> display.isPassenger() ? id :
                singers.computeIfAbsent(List.of(display.getX(),display.getY(),display.getZ()), p -> id));
        visible.add(anchor);
        if (component.equals(last.get(anchor))) return;
        var ops = display.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        addLine(anchor,tick,ComponentSerialization.CODEC.encodeStart(ops, component).getOrThrow());
        last.put(anchor,component.copy());
    }

    void endTick(int tick) {
        duration = Math.max(duration,tick+1);
        last.keySet().removeIf(id -> {
            if (visible.contains(id)) return false;
            addLine(id,tick,StringTag.valueOf(""));
            return true;
        });
        visible.clear();
    }

    void addLine(UUID id, int tick, Tag value) {
        if (lineCount >= MAX_LINES) { limited = true; return; }
        var track = lines.computeIfAbsent(id, k -> new TreeMap<>());
        if (track.put(tick,value) == null) lineCount++;
    }

    record Cue(Identifier name, SoundSource source, double x, double y, double z,
               float volume, float pitch, long seed, boolean stop) {
        String key() { return name + "/" + source.name(); }

        CompoundTag encode(int tick) {
            var t = new CompoundTag();
            t.putInt("tick",tick);
            t.putString("sound",name.toString());
            t.putString("source",source.name());
            t.putDouble("x",x); t.putDouble("y",y); t.putDouble("z",z);
            t.putFloat("volume",volume); t.putFloat("pitch",pitch);
            t.putLong("seed",seed);
            t.putBoolean("stop",stop);
            return t;
        }

        static Cue decode(CompoundTag t) {
            return new Cue(Identifier.parse(t.getStringOr("sound","")), SoundSource.valueOf(t.getStringOr("source","")),
                    t.getDoubleOr("x",0), t.getDoubleOr("y",0), t.getDoubleOr("z",0),
                    t.getFloatOr("volume",1),t.getFloatOr("pitch",1),t.getLongOr("seed",0),t.getBooleanOr("stop",false));
        }

        void play(ServerLevel level) {
            if (stop) {
                var packet = new ClientboundStopSoundPacket(name,source);
                for (var player : level.players()) player.connection.send(packet);
            } else {
                level.playSeededSound(null,x,y,z,SoundEvent.createVariableRangeEvent(name),source,volume,pitch,seed);
            }
        }
    }

    void sound(int tick, Cue cue) {
        if (soundCount >= MAX_CUES) { limited = true; return; }
        if (!Double.isFinite(cue.x + cue.y + cue.z) || !Float.isFinite(cue.volume + cue.pitch)
                || cue.volume < 0 || cue.volume > 1024 || cue.pitch < 0 || cue.pitch > 16) return;
        String path = cue.name.getPath();
        if (cue.name.getNamespace().equals("minecraft") && !path.startsWith("custom.")
                && !path.startsWith("block.note_block.") && !path.startsWith("music.")
                && !path.startsWith("music_disc.") && !path.startsWith("originrealms.")
                && cue.source != SoundSource.RECORDS && cue.source != SoundSource.MUSIC) return;
        if (cue.stop) playing.remove(cue.key());
        else playing.put(cue.key(),cue);
        sounds.computeIfAbsent(tick,k -> new ArrayList<>()).add(cue);
        duration = Math.max(duration,tick+1);
        soundCount++;
    }

    void stop(int tick, Identifier name, SoundSource source) {
        for (var cue : List.copyOf(playing.values())) {
            if ((name == null || name.equals(cue.name)) && (source == null || source == cue.source))
                sound(tick, new Cue(cue.name,cue.source,0,0,0,0,1,0,true));
        }
    }

    void consolidate(Map<UUID,WorldWriter.SavedEntity> entities) {
        aliases.forEach((id,anchor) -> {
            if (!id.equals(anchor) && entities.containsKey(anchor) && lines.containsKey(anchor))
                entities.remove(id);
        });
    }

    void write(Path folder, Set<UUID> saved) throws IOException {
        if (lines.isEmpty() && sounds.isEmpty()) return;
        var root = new CompoundTag();
        root.putInt("duration",duration);
        var lyrics = new ListTag();
        lines.forEach((id,track) -> {
            if (!saved.contains(id)) return;
            track.forEach((tick,value) -> {
                var t = new CompoundTag();
                t.putIntArray("id",UUIDUtil.uuidToIntArray(id));
                t.putInt("tick",tick);
                t.put("text",value);
                lyrics.add(t);
            });
        });
        var events = new ListTag();
        sounds.forEach((tick,cues) -> cues.forEach(c -> events.add(c.encode(tick))));
        root.put("lyrics",lyrics);
        root.put("sounds",events);
        NbtIo.writeCompressed(root,folder.resolve(FILE));
    }

    static Performance read(Path file) throws IOException {
        var p = new Performance();
        var root = NbtIo.readCompressed(file,NbtAccounter.create(64L*1024*1024));
        p.duration = root.getIntOr("duration",0);
        if (p.duration <= 0) throw new IOException("Invalid performance duration");
        for (var value : root.getListOrEmpty("lyrics")) {
            if (value instanceof CompoundTag t && t.get("text") != null)
                p.addLine(UUIDUtil.uuidFromIntArray(t.getIntArray("id").orElseThrow()),
                        t.getIntOr("tick",0),t.get("text"));
        }
        for (var value : root.getListOrEmpty("sounds")) {
            if (!(value instanceof CompoundTag t)) continue;
            int tick = t.getIntOr("tick",0);
            if (tick < 0 || tick >= p.duration) throw new IOException("Invalid sound time");
            p.sound(tick,Cue.decode(t));
        }
        return p;
    }

    private final Map<UUID,Tag> applied = new HashMap<>();

    void replay(ServerLevel level, int tick) {
        int at = Math.floorMod(tick,duration);
        for (var cue : sounds.getOrDefault(at,List.of())) cue.play(level);
        lines.forEach((id,track) -> {
            if (!(level.getEntity(id) instanceof Display.TextDisplay display)) {
                applied.remove(id);
                return;
            }
            var frame = track.floorEntry(at);
            Tag value = frame == null ? StringTag.valueOf("") : frame.getValue();
            if (value == applied.put(id,value)) return;
            var ops = level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            ComponentSerialization.CODEC.parse(ops,value).result().ifPresent(((TextAccess)display)::worldtools$text);
        });
    }
}
