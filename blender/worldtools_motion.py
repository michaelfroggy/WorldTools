"""Import a WorldTools capture after Sparkle. All coordinates are in block units."""
bl_info = {
    "name": "WorldTools Motion",
    "author": "WorldTools contributors",
    "version": (0, 1, 0),
    "blender": (4, 5, 0),
    "category": "Import-Export",
}

import json
from math import radians
from pathlib import Path

import bpy
from bpy_extras.io_utils import ImportHelper
from mathutils import Euler, Quaternion, Vector

PARTS = ("Head", "Body", "Left arm", "Right arm", "Left leg", "Right leg")
BASIS = Quaternion((1, 0, 0), radians(90))


def empty(collection, name, parent=None):
    obj = bpy.data.objects.new(name, None)
    collection.objects.link(obj)
    obj.empty_display_type = 'PLAIN_AXES'
    obj.empty_display_size = 0.25
    obj.rotation_mode = 'QUATERNION'
    obj.parent = parent
    return obj


def rotation(values):
    x, y, z, w = values
    return Quaternion((w, x, y, z)).normalized()


def key(obj, frame, q, pos=None, scale=None):
    if obj.rotation_quaternion.dot(q) < 0:
        q.negate()
    obj.rotation_quaternion = q
    obj.keyframe_insert(data_path="rotation_quaternion", frame=frame)
    if pos is not None:
        obj.location = pos
        obj.keyframe_insert(data_path="location", frame=frame)
    if scale is not None:
        obj.scale = scale
        obj.keyframe_insert(data_path="scale", frame=frame)


def insert_track(collection, uid, track, origin, rate, first):
    root = empty(collection, track["type"].split(":")[-1] + " " + uid[:8])
    root["worldtools_uuid"] = uid
    armor = track["type"] == "minecraft:armor_stand"
    if armor:
        parts = [empty(collection, name, root) for name in PARTS]
    else:
        left = empty(collection, "Translation and scale", root)
        right = empty(collection, "Display " + uid[:8], left)

    frames = track["frames"]
    for i, frame in enumerate(frames):
        start = frame["tick"]
        end = frames[i + 1]["tick"] - 1 if i + 1 < len(frames) else track["end"]
        p = frame["pose"]
        pos = Vector((frame["x"] - 0.5, frame["y"], frame["z"] - 0.5)) - origin
        q = Quaternion((0, 1, 0), radians(-frame["yaw"])) @ Quaternion((1, 0, 0), radians(frame["pitch"]))
        # Hold an unchanged pose until the tick immediately before the next sample.
        for tick in sorted({start, end}):
            at = first + tick * rate
            key(root, at, BASIS @ q, BASIS @ pos)
            if armor:
                for j, part in enumerate(parts):
                    angles = tuple(radians(v) for v in p[j*3:j*3+3])
                    key(part, at, Euler(angles, 'XYZ').to_quaternion())
            else:
                # Separate nodes retain the right rotation after nonuniform scale.
                key(left, at, rotation(p[3:7]), p[:3], p[7:10])
                key(right, at, rotation(p[10:14]))
    return root if armor else right


def load_motion(context, path, origin=(0, 0, 0), bind=False):
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    if data["version"] != 1 or data["fps"] != 20:
        raise ValueError("Expected WorldTools motion version 1 at 20 ticks per second")
    tracks = data["tracks"]
    if not tracks:
        raise ValueError("No changing display or armor stand poses were recorded")
    scene = context.scene
    selected = list(context.selected_objects) if bind else []
    if bind and not selected:
        raise ValueError("Select a mesh for each display you want to animate")
    rate = scene.render.fps / scene.render.fps_base / data["fps"]
    first = scene.frame_start
    collection = bpy.data.collections.new("WorldTools motion")
    scene.collection.children.link(collection)
    nodes = [insert_track(collection, uid, track, Vector(origin), rate, first)
             for uid, track in tracks.items()]
    scene.frame_end = max(scene.frame_end, first + round(max(t["end"] for t in tracks.values()) * rate))
    scene.frame_set(first)
    context.view_layer.update()
    linked = 0
    for obj in selected:
        if obj.type != 'MESH' or obj.animation_data:
            continue
        center = obj.matrix_world @ (sum((Vector(v) for v in obj.bound_box), Vector()) / 8)
        nearby = sorted(((node.matrix_world.translation - center).length, index)
                        for index, node in enumerate(nodes) if node.name.startswith("Display "))
        if not nearby or nearby[0][0] > 1.5:
            continue
        if len(nearby) > 1 and nearby[1][0] - nearby[0][0] < 0.1:
            continue
        parent = nodes[nearby[0][1]]
        world = obj.matrix_world.copy()
        obj.parent = parent
        obj.matrix_parent_inverse = parent.matrix_world.inverted_safe()
        obj.matrix_world = world
        linked += 1
    return len(nodes), linked


class ImportMotion(bpy.types.Operator, ImportHelper):
    bl_idname = "import_scene.worldtools_motion"
    bl_label = "WorldTools Motion"
    bl_options = {'REGISTER', 'UNDO'}
    filename_ext = ".json"
    filter_glob: bpy.props.StringProperty(default="motion.json", options={'HIDDEN'})
    origin: bpy.props.FloatVectorProperty(name="Sparkle origin (XYZ)", size=3)
    bind: bpy.props.BoolProperty(name="Attach selected display meshes", default=False,
        description="Only select isolated display geometry. Nearby selected meshes will be reparented")

    def execute(self, context):
        try:
            tracks, linked = load_motion(context, self.filepath, self.origin, self.bind)
        except (OSError, ValueError, TypeError, KeyError, IndexError) as error:
            self.report({'ERROR'}, str(error))
            return {'CANCELLED'}
        self.report({'INFO'}, f"Imported {tracks} motion tracks and attached {linked} meshes")
        return {'FINISHED'}


def menu(self, context):
    self.layout.operator(ImportMotion.bl_idname, text="WorldTools Motion (motion.json)")


def register():
    bpy.utils.register_class(ImportMotion)
    bpy.types.TOPBAR_MT_file_import.append(menu)


def unregister():
    bpy.types.TOPBAR_MT_file_import.remove(menu)
    bpy.utils.unregister_class(ImportMotion)


if __name__ == "__main__":
    register()
