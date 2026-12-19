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
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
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
        section.setBlockState(5,1,6,Blocks.OAK_SAPLING.defaultBlockState().setValue(SaplingBlock.STAGE,1));
        section.setBlockState(6,1,6,Blocks.TRIPWIRE.defaultBlockState().setValue(TripWireBlock.NORTH,true));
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
        var entitiesIn = new LinkedHashMap<UUID,WorldWriter.SavedEntity>();
        entitiesIn.put(id,new WorldWriter.SavedEntity(pos,tag));
        var frame = TagParser.parseCompoundFully("""
                {id:"minecraft:glow_item_frame",UUID:[I;2,2,3,4],Pos:[-10.5d,67.5d,7.03125d],
                 block_pos:[I;-11,67,7],Facing:3b,ItemRotation:3b,Item:{id:"minecraft:emerald",count:1}}
                """);
        entitiesIn.put(UUIDUtil.uuidFromIntArray(new int[]{2,2,3,4}),new WorldWriter.SavedEntity(pos,frame));
        var mapFrame = TagParser.parseCompoundFully("""
                {id:"minecraft:item_frame",UUID:[I;4,2,3,4],Pos:[-12.5d,67.5d,7.03125d],
                 block_pos:[I;-13,67,7],Facing:3b,Item:{id:"minecraft:filled_map",count:1,
                 components:{"minecraft:map_id":65537}}}
                """);
        entitiesIn.put(UUIDUtil.uuidFromIntArray(new int[]{4,2,3,4}),new WorldWriter.SavedEntity(pos,mapFrame));
        var singer = UUIDUtil.uuidFromIntArray(new int[]{3,2,3,4});
        entitiesIn.put(singer,new WorldWriter.SavedEntity(pos,TagParser.parseCompoundFully("""
                {id:"minecraft:text_display",UUID:[I;3,2,3,4],Pos:[-10.5d,68d,7.5d],text:"♪ One ♪"}
                """)));
        var policy = new EntityPolicy();
        for (String s : List.of("\uf801\uf821ꐎ\uf801 TestBuilder", "ꑐ")) {
            var label = new CompoundTag();
            label.putString("id","minecraft:text_display");
            label.putString("text",s);
            label.put("Pos",TagParser.parseCompoundFully("{p:[-13d,69d,8d]}").getListOrEmpty("p"));
            entitiesIn.put(UUID.randomUUID(),new WorldWriter.SavedEntity(pos,label));
        }
        entitiesIn.put(UUID.randomUUID(),new WorldWriter.SavedEntity(pos,TagParser.parseCompoundFully("""
                {id:"minecraft:item_display",Passengers:[{id:"minecraft:item_display",
                   item:{components:{"minecraft:profile":{name:"TestBuilder"}}}}]}
                """)));
        var performance = new Performance();
        performance.duration = 40;
        performance.addLine(singer,0,StringTag.valueOf("♪ One ♪"));
        performance.addLine(singer,20,TagParser.parseCompoundFully("{text:'♪ Two ♪',color:'gold'}"));
        performance.sound(4,new Performance.Cue(Identifier.parse("minecraft:custom.block.note_block.jingle_bell"),
                SoundSource.RECORDS,-10,67,7,1,1,42,false));
        performance.sound(22,new Performance.Cue(Identifier.parse("minecraft:block.note_block.harp"),
                SoundSource.BLOCKS,-10,67,7,1,1,43,false));
        performance.sound(30,new Performance.Cue(Identifier.parse("minecraft:block.stone.step"),
                SoundSource.BLOCKS,-10,67,7,1,1,44,false));
        Path root;
        try (var writer = new WorldWriter(Path.of("fixtures"), spawn, 90)) {
            var map = net.minecraft.world.level.saveddata.maps.MapItemSavedData.createForClient((byte)0,true,Level.OVERWORLD);
            Arrays.fill(map.colors,(byte)42);
            writer.maps.copy(65537,map);
            map.colors[0]=0;
            writer.write(snapshot);
            require(!Files.exists(writer.destination), "Published unfinished world");
            root = writer.finish(entitiesIn, motion, performance, policy, "minecraft:overworld",0);
        }
        var cues = Performance.read(root.resolve("worldtools/performance.dat"));
        require(cues.duration == 40 && cues.lineCount == 2 && cues.soundCount == 2, "Performance timing/filter");
        require(entitiesIn.size()==4 && entitiesIn.containsKey(singer), "Player decorations leaked or singers removed");
        var mapData = NbtIo.readCompressed(root.resolve("data/minecraft/maps/65537.dat"),NbtAccounter.unlimitedHeap());
        require(mapData.getCompoundOrEmpty("data").getByteArray("colors").orElseThrow()[0]==42,"Map pixels changed");
        var plants = NbtIo.readCompressed(root.resolve("worldtools/plants.dat"),NbtAccounter.unlimitedHeap());
        require(plants.getLongArray("minecraft:oak_sapling").orElseThrow()[0] == BlockPos.asLong(-11,65,6)
                && plants.getLongArray("minecraft:tripwire").orElseThrow()[0] == BlockPos.asLong(-10,65,6), "Plant index");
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
            var savedFrame = entities.read(pos).getListOrEmpty("Entities").getCompoundOrEmpty(1);
            require(savedFrame.getBooleanOr("Fixed",false) && savedFrame.getIntOr("ItemRotation",0)==3
                    && savedFrame.getCompoundOrEmpty("Item").getStringOr("id","").equals("minecraft:emerald"),"Unsupported frame");
        }
        var data = NbtIo.readCompressed(root.resolve("level.dat"), NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("Data");
        require(NbtUtils.getDataVersion(data)==5023, "Unexpected save version");
        require(Arrays.equals(data.getCompoundOrEmpty("spawn").getIntArray("pos").orElseThrow(),new int[]{-8,65,8}), "Spawn");
        Files.writeString(Path.of("latest-fixture.txt"), root.toAbsolutePath().toString());
        System.out.println("WorldTools round trip passed at " + root);
    }
}
