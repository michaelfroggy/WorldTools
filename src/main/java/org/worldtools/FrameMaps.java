package org.worldtools;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/** Client map pixels only. No player cursors, map trackers or source coordinates. */
final class FrameMaps {
    private final Map<Integer,CompoundTag> pixels = new HashMap<>();
    private final Set<Integer> missing = new HashSet<>();

    void copy(int id, MapItemSavedData map) {
        if (map == null) {
            if (!pixels.containsKey(id)) missing.add(id);
            return;
        }
        var data = new CompoundTag();
        data.putInt("xCenter",0);
        data.putInt("zCenter",0);
        data.putString("dimension","minecraft:overworld");
        data.putByte("scale",map.scale);
        data.putBoolean("locked",true);
        data.putBoolean("trackingPosition",false);
        data.putByteArray("colors",map.colors.clone());
        pixels.put(id,data);
        missing.remove(id);
    }

    void write(Path stage) throws IOException {
        if (pixels.isEmpty()) return;
        Path folder = Files.createDirectories(stage.resolve("data/minecraft/maps"));
        for (var entry : pixels.entrySet()) writeData(folder.resolve(entry.getKey()+".dat"),entry.getValue());
        var counter = new CompoundTag();
        counter.putInt("map",Math.max(0,Collections.max(pixels.keySet())));
        writeData(folder.resolve("last_id.dat"),counter);
    }

    private static void writeData(Path path, CompoundTag data) throws IOException {
        var root = NbtUtils.addCurrentDataVersion(new CompoundTag());
        root.put("data",data);
        NbtIo.writeCompressed(root,path);
    }

    String summary() { return "Framed maps saved " + pixels.size() + ", missing pixels " + missing.size(); }
}
