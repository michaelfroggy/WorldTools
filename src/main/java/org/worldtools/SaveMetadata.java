package org.worldtools;

import java.io.IOException;
import java.nio.file.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;

final class SaveMetadata {
    // 26.3 stores generator settings and game rules outside level.dat.
    private static final String GENERATOR = """
        {seed:0L,generate_structures:0b,bonus_chest:0b,dimensions:{
          "minecraft:overworld":{type:"minecraft:overworld",generator:{type:"minecraft:flat",
            settings:{biome:"minecraft:plains",features:0b,lakes:0b,layers:[{block:"minecraft:air",height:1}]}}},
          "minecraft:the_nether":{type:"minecraft:the_nether",generator:{type:"minecraft:noise",
            settings:"minecraft:nether",biome_source:{type:"minecraft:multi_noise",preset:"minecraft:nether"}}},
          "minecraft:the_end":{type:"minecraft:the_end",generator:{type:"minecraft:noise",
            settings:"minecraft:end",biome_source:{type:"minecraft:the_end"}}}
        }}
        """;

    static void write(Path folder, String name, BlockPos start, float yaw) throws IOException {
        Path data = Files.createDirectories(folder.resolve("data/minecraft"));
        savedData(data.resolve("world_gen_settings.dat"), GENERATOR);
        savedData(data.resolve("game_rules.dat"), """
            {"minecraft:spawn_mobs":0b,"minecraft:random_tick_speed":0,"minecraft:respawn_radius":0,
             "minecraft:advance_weather":0b,"minecraft:command_blocks_work":0b,
             "minecraft:fire_spread_radius_around_player":0}
            """);
        var version = SharedConstants.getCurrentVersion();
        var info = new CompoundTag();
        info.putInt("Id", version.dataVersion().version());
        info.putString("Name", version.name());
        info.putString("Series", version.dataVersion().series());
        info.putBoolean("Snapshot", !version.stable());
        var level = NbtUtils.addCurrentDataVersion(new CompoundTag());
        level.put("Version", info);
        level.putInt("version", 19133);
        level.putString("LevelName", name);
        level.putLong("LastPlayed", System.currentTimeMillis());
        level.putBoolean("allowCommands", true);
        level.putBoolean("initialized", true);
        level.putInt("GameType", 1);
        var spawn = new CompoundTag();
        spawn.putString("dimension", "minecraft:overworld");
        spawn.putIntArray("pos", new int[]{start.getX(),start.getY(),start.getZ()});
        spawn.putFloat("yaw", yaw);
        spawn.putFloat("pitch", 0);
        level.put("spawn", spawn);
        var root = new CompoundTag();
        root.put("Data", level);
        NbtIo.writeCompressed(root, folder.resolve("level.dat"));
    }

    private static void savedData(Path file, String snbt) throws IOException {
        var root = NbtUtils.addCurrentDataVersion(new CompoundTag());
        try {
            root.put("data", TagParser.parseCompoundFully(snbt));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new IOException(e);
        }
        NbtIo.writeCompressed(root, file);
    }
}
