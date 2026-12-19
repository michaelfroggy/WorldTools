package org.worldtools;

import com.google.gson.Gson;
import com.mojang.math.Transformation;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import net.minecraft.core.Rotations;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.decoration.ArmorStand;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.worldtools.mixin.DisplayAccess;

final class Motion {
    static final int MAX_FRAMES = 420_000;
    static final int WINDOW = 20 * 90;
    private final Map<UUID, Track> tracks = new LinkedHashMap<>();
    private int count;
    boolean limited;

    // Quaternion order xyzw. Armor stand parts use Minecraft degrees, XYZ.
    record Frame(int tick, double x, double y, double z, float yaw, float pitch, float[] pose) {
        boolean samePose(Frame other) {
            return x == other.x && y == other.y && z == other.z && yaw == other.yaw &&
                    pitch == other.pitch && Arrays.equals(pose, other.pose);
        }

        static Frame sample(int tick, Entity e) {
            float[] pose;
            if (e instanceof Display d && d.renderState() != null) {
                var t = d.renderState().transformation().get(d.calculateInterpolationProgress(1f));
                var p = t.translation();
                var s = t.scale();
                var l = t.leftRotation();
                var r = t.rightRotation();
                pose = new float[]{p.x(),p.y(),p.z(), l.x(),l.y(),l.z(),l.w(), s.x(),s.y(),s.z(),
                        r.x(),r.y(),r.z(),r.w()};
            } else if (e instanceof ArmorStand a) {
                pose = new float[18];
                int i = 0;
                for (var part : List.of(a.getHeadPose(),a.getBodyPose(),a.getLeftArmPose(),
                        a.getRightArmPose(),a.getLeftLegPose(),a.getRightLegPose())) {
                    pose[i++] = part.x();
                    pose[i++] = part.y();
                    pose[i++] = part.z();
                }
            } else return null;
            return new Frame(tick, e.getX(), e.getY(), e.getZ(), e.getYRot(), e.getXRot(), pose);
        }

        private Rotations part(int i) { return new Rotations(pose[i], pose[i+1], pose[i+2]); }

        void apply(Entity e) {
            if (e instanceof Display d && pose.length == 14) {
                var target = (DisplayAccess) d;
                target.worldtools$duration(0);
                target.worldtools$transform(new Transformation(new Vector3f(pose[0],pose[1],pose[2]),
                        new Quaternionf(pose[3],pose[4],pose[5],pose[6]), new Vector3f(pose[7],pose[8],pose[9]),
                        new Quaternionf(pose[10],pose[11],pose[12],pose[13])));
            } else if (e instanceof ArmorStand a && pose.length == 18) {
                a.setHeadPose(part(0));
                a.setBodyPose(part(3));
                a.setLeftArmPose(part(6));
                a.setRightArmPose(part(9));
                a.setLeftLegPose(part(12));
                a.setRightLegPose(part(15));
            } else return;
            if (!e.isPassenger()) e.setPos(x,y,z);
            e.setYRot(yaw);
            e.setXRot(pitch);
        }
    }

    static final class Track {
        String type;
        List<Frame> frames = new ArrayList<>();
        int end;
        Track(String type) { this.type = type; }

        Frame at(int time) {
            int first = frames.getFirst().tick;
            int tick = first + java.lang.Math.floorMod(time - first, end - first + 1);
            int low = 0, high = frames.size();
            while (low + 1 < high) {
                int middle = (low + high) >>> 1;
                if (frames.get(middle).tick <= tick) low = middle;
                else high = middle;
            }
            return frames.get(low);
        }
    }

    void sample(Entity entity, int tick) {
        if (!(entity instanceof Display || entity instanceof ArmorStand)) return;
        var existing = tracks.get(entity.getUUID());
        if (existing != null && tick - existing.frames.getFirst().tick >= WINDOW) return;
        var frame = Frame.sample(tick, entity);
        if (frame != null) add(entity.getUUID(), BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(), frame);
    }

    void add(UUID id, String type, Frame frame) {
        if (count > MAX_FRAMES / 2 && frame.tick % 2 != 0 && tracks.containsKey(id)) return;
        if (count >= MAX_FRAMES) {
            limited = true;
            return;
        }
        Track track = tracks.computeIfAbsent(id, ignored -> new Track(type));
        track.end = frame.tick;
        if (track.frames.isEmpty() || !track.frames.getLast().samePose(frame)) {
            track.frames.add(frame);
            count++;
        }
    }

    record Clip(int version, int fps, Map<UUID, Track> tracks) {}

    void retain(Set<UUID> saved) {
        tracks.keySet().retainAll(saved);
    }

    void write(Path extras) throws IOException {
        tracks.values().removeIf(track -> track.frames.size() < 2);
        try (var out = Files.newBufferedWriter(extras.resolve("motion.json"))) {
            new Gson().toJson(new Clip(1, 20, tracks), out);
        }
    }

    static Clip read(Path path) throws IOException {
        if (Files.size(path) > 192 * 1024 * 1024) throw new IOException("Motion file exceeds 192 MiB");
        try (var in = Files.newBufferedReader(path)) {
            Clip clip = new Gson().fromJson(in, Clip.class);
            if (clip.version != 1 || clip.fps != 20) throw new IOException("Unsupported motion version");
            int total = 0;
            for (Track track : clip.tracks.values()) {
                int prev = -1;
                for (Frame f : track.frames) {
                    if (++total > MAX_FRAMES || f.tick <= prev || f.tick > track.end ||
                            !Double.isFinite(f.x + f.y + f.z) || !Float.isFinite(f.yaw + f.pitch) ||
                            (f.pose.length != 14 && f.pose.length != 18))
                        throw new IOException("Invalid motion frame");
                    for (float part : f.pose) if (!Float.isFinite(part)) throw new IOException("Invalid pose");
                    prev = f.tick;
                }
                if (track.frames.isEmpty() || track.end - track.frames.getFirst().tick >= WINDOW)
                    throw new IOException("Invalid motion duration");
            }
            return clip;
        }
    }
}
