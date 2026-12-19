package org.worldtools;

import java.util.*;
import java.util.regex.Pattern;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.*;
import static org.worldtools.WorldWriter.SavedEntity;

/** Work on detached tags so frame fixes never change entities on the source server. */
final class EntityPolicy {
    private static final Pattern RANK = Pattern.compile(".*\\uF821.\\uF801\\s*[A-Za-z0-9_]{1,16}\\s*");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");
    final Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private final List<double[]> labels = new ArrayList<>();

    static boolean isFrame(CompoundTag tag) {
        String type = tag.getStringOr("id","");
        return type.equals("minecraft:item_frame") || type.equals("minecraft:glow_item_frame");
    }

    static void fixFrames(CompoundTag tag) {
        if (isFrame(tag)) tag.putBoolean("Fixed", true);
        for (Tag child : tag.getListOrEmpty("Passengers"))
            if (child instanceof CompoundTag passenger) fixFrames(passenger);
    }

    private static String text(Tag value) {
        if (value instanceof CompoundTag c) {
            StringBuilder s = new StringBuilder(c.getStringOr("text", c.getStringOr("", "")));
            for (Tag child : c.getListOrEmpty("extra")) s.append(text(child));
            return s.toString();
        }
        return value == null ? "" : value.asString().orElse("");
    }

    private boolean nameplate(CompoundTag tag) {
        String s = text(tag.get("text")).trim();
        if (RANK.matcher(s).matches()) return true;
        var matcher = NAME.matcher(s);
        while (matcher.find()) {
            if (names.contains(matcher.group()) && (s.equals(matcher.group()) || s.contains("\uf801"))) return true;
        }
        return false;
    }

    private static double[] position(CompoundTag tag) {
        var p = tag.getListOrEmpty("Pos");
        return new double[]{p.getDoubleOr(0,0),p.getDoubleOr(1,0),p.getDoubleOr(2,0)};
    }

    private boolean playerDecoration(CompoundTag tag) {
        String type = tag.getStringOr("id","");
        if (type.equals("minecraft:player")) return true;
        if (type.equals("minecraft:text_display")) {
            if (nameplate(tag)) return true;
            var p = position(tag);
            for (double[] l : labels) {
                if (Math.abs(p[0]-l[0])<0.05 && Math.abs(p[2]-l[2])<0.05 && Math.abs(p[1]-l[1])<0.65)
                    return true;
            }
        }
        if (type.equals("minecraft:item_display")) {
            var profile = tag.getCompoundOrEmpty("item").getCompoundOrEmpty("components")
                    .getCompoundOrEmpty("minecraft:profile");
            String name = profile.getStringOr("name", "");
            if (!name.isBlank() && !name.equals("origin_npc") && names.contains(name)) return true;
        }
        if (type.equals("minecraft:mannequin")) {
            String name = tag.getCompoundOrEmpty("profile").getStringOr("name","");
            if (!name.equals("origin_npc") && names.contains(name)) return true;
        }
        for (Tag child : tag.getListOrEmpty("Passengers"))
            if (child instanceof CompoundTag passenger && playerDecoration(passenger)) return true;
        return false;
    }

    static void collectIds(CompoundTag tag, Set<UUID> ids) {
        tag.getIntArray("UUID").filter(a -> a.length == 4).ifPresent(a -> ids.add(UUIDUtil.uuidFromIntArray(a)));
        for (Tag child : tag.getListOrEmpty("Passengers"))
            if (child instanceof CompoundTag passenger) collectIds(passenger, ids);
    }

    int clean(Map<UUID,SavedEntity> entities) {
        int before = entities.size();
        for (var entry : entities.values()) {
            var tag = entry.tag();
            fixFrames(tag);
            if (tag.getStringOr("id","").equals("minecraft:text_display") && nameplate(tag)) {
                labels.add(position(tag));
                var matcher = NAME.matcher(text(tag.get("text")));
                while (matcher.find()) names.add(matcher.group());
            }
        }
        entities.values().removeIf(e -> playerDecoration(e.tag()));
        return before - entities.size();
    }
}
