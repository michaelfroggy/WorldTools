package org.worldtools;

import com.mojang.serialization.Lifecycle;
import java.nio.file.*;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.*;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.chunk.storage.SerializableChunkData;

public class RoundTrip {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var registry = new MappedRegistry<Biome>(Registries.BIOME, Lifecycle.stable());
        var biomes = VanillaRegistries.createWorldLookup().lookupOrThrow(Registries.BIOME);
        registry.register(Biomes.PLAINS, biomes.getOrThrow(Biomes.PLAINS).value(), RegistrationInfo.BUILT_IN);
        registry.freeze();
        var factory = PalettedContainerFactory.create(new RegistryAccess.ImmutableRegistryAccess(List.of(registry)));
        var pos = new ChunkPos(-1, 0);
        var spawn = new BlockPos(-8, 65, 8);
        var section = new LevelChunkSection(factory);
        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++)
            section.setBlockState(x, 0, z, Blocks.STONE.defaultBlockState());
        var note = Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.NOTE, 23)
                .setValue(NoteBlock.POWERED, true).setValue(NoteBlock.INSTRUMENT, NoteBlockInstrument.BELL);
        section.setBlockState(4, 1, 6, note);
        var snapshot = ChunkSnapshot.snapshot(factory, pos, 4, new LevelChunkSection[]{section}, List.of(), 42);
        section.setBlockState(4, 1, 6, Blocks.AIR.defaultBlockState());

        UUID id = UUID.fromString("00000001-0000-0002-0000-000300000004");
        var tag = TagParser.parseCompoundFully("""
                {id:"minecraft:item_display",UUID:[I;1,2,3,4],Pos:[-9.5d,66.0d,7.5d],Rotation:[0f,0f],
                 item:{id:"minecraft:diamond",count:1,components:{"minecraft:item_model":"minecraft:diamond"}},
                 transformation:{translation:[0f,0f,0f],left_rotation:[0f,0f,0f,1f],
                 scale:[1f,1f,1f],right_rotation:[0f,0f,0f,1f]}}
                """);
        var motion = new Motion();
        for (int i=0; i<20; i++) {
            float y = i < 10 ? 0 : 1;
            motion.add(id, "minecraft:item_display", new Motion.Frame(i, -9.5,66,7.5,0,0,
                    new float[]{0,y,0,0,0,0,1,1,1,1,0,0,0,1}));
        }
        Path root;
        try (var writer = new WorldWriter(Path.of("fixtures"), spawn, 90)) {
            writer.write(snapshot);
            require(!Files.exists(writer.destination), "Published unfinished world");
            root = writer.finish(Map.of(id, new WorldWriter.SavedEntity(pos,tag)), motion, "minecraft:overworld",0);
        }
        var track = Motion.read(root.resolve("worldtools/motion.json")).tracks().get(id);
        var index = Files.readAllBytes(root.resolve("worldtools/note-blocks.bin"));
        require(index.length == 8 && java.nio.ByteBuffer.wrap(index).getLong() ==
                BlockPos.asLong(-12,65,6), "Wrong note block model index");
        require(track.frames.size()==2 && track.at(9).pose()[1]==0 && track.at(19).pose()[1]==1
                && track.at(20).pose()[1]==0, "Motion timing");
        try (var blocks = WorldWriter.storage(root,"region"); var entities = WorldWriter.storage(root,"entities")) {
            var raw = blocks.read(pos);
            var parsed = SerializableChunkData.parse(LevelHeightAccessor.create(-64,384),factory,raw);
            require(parsed.chunkPos().equals(pos), "Wrong coordinates");
            require(parsed.sectionData().stream().anyMatch(s -> s.y()==4 &&
                    s.chunkSection().getBlockState(4,1,6).equals(note)), "Note state changed");
            require(entities.read(pos).getListOrEmpty("Entities").getFirst().equals(tag), "Display data changed");
        }
        var data = NbtIo.readCompressed(root.resolve("level.dat"), NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("Data");
        require(NbtUtils.getDataVersion(data)==5023, "Unexpected save version");
        require(Arrays.equals(data.getCompoundOrEmpty("spawn").getIntArray("pos").orElseThrow(),new int[]{-8,65,8}), "Spawn");
        Files.writeString(Path.of("latest-fixture.txt"), root.toAbsolutePath().toString());
        System.out.println("WorldTools round trip passed at " + root);
    }
}
