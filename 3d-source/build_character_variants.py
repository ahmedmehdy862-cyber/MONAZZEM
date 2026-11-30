# MONAZZEM 3D Companion — Phase 5 (v36) variant derivations (Blender 4.0.2, headless)
#
# Derives 3 robot forms from 3d-source/MONAZZEM_Character.blend — the SAME rig,
# SAME 5 animations (IDLE/GREETING/ENCOURAGEMENT/ACHIEVEMENT/THINKING) and SAME
# 10 shape keys as the original. No external assets, no downloads, no copied
# character: every vertex and every added part is built in-house from
# primitives, exactly like the original (see
# app/src/main/assets/companion/documentation/MONAZZEM_3D_Production_Report.md).
#
# How each silhouette differs (measured, not tinted):
# - Compact Bot (MONAZZEM_Companion_Compact.glb): whole character squashed
#   vertically (Z x0.75) and widened slightly (X/Y x1.08) — short, stocky,
#   ~1.31 m tall vs the original 1.75 m. Same rig, same animations.
# - Orbital Bot (MONAZZEM_Companion_Orbital.glb): wider + shorter body
#   (X/Y x1.18, Z x0.82), floated +0.25 m, head enlarged x1.18 about its
#   centre, plus a Teal orbital ring (torus) joined to the chest — a round,
#   floating silhouette with a literal orbit ring.
# - Assistant Droid (MONAZZEM_Companion_Droid.glb): original proportions,
#   plus in-house detail parts joined into the skinned mesh (antenna + tip,
#   ear discs, shoulder pads, chest panel, backpack) — visibly more detailed.
#
# Technical notes (why this is safe):
# - Shape keys store ABSOLUTE vertex positions per key, so a proportion
#   transform must be applied to EVERY key block, not just Basis — otherwise
#   the morph deltas explode. transform_mesh() does exactly that.
# - Bones are edited in Edit Mode from snapshotted head/tail values, so a
#   joint shared by a connected parent/child pair is transformed once.
# - Added parts are joined into the single skinned Body mesh with a vertex
#   group named after their bone (same technique as the original build), so
#   they deform with the rig and export inside the one skin — no bone
#   parenting, no extra nodes to break the exporter.
# - Export settings are byte-for-byte the original build's (glTF 2.0, GLB,
#   NLA strips, force sampling, morph + skins, Y-up, apply).
# - Static renders are 512x512 EEVEE, transparent — the fallback PNG is
#   displayed at most at 512 px in the app, so 1024 would only cost size.
#
# Usage:
#   blender --background --python 3d-source/build_character_variants.py
# Outputs (next to the original GLB / fallback PNG, originals untouched):
#   app/src/main/assets/companion/model/MONAZZEM_Companion_{Compact,Orbital,Droid}.glb
#   app/src/main/assets/companion/fallback/companion_{compact,orbital,droid}.png
import bpy
import math
import os
from mathutils import Vector

REPO = "/home/hatch/workspace/github/MONAZZEM-assistant"
SRC = os.path.join(REPO, "3d-source/MONAZZEM_Character.blend")
MODEL_OUT = os.path.join(REPO, "app/src/main/assets/companion/model")
FALLBACK_OUT = os.path.join(REPO, "app/src/main/assets/companion/fallback")


def mat(name):
    return bpy.data.materials[name]


def bake_transforms(obj):
    """Bake location+rotation+scale into mesh data (safe before join)."""
    bpy.ops.object.select_all(action="DESELECT")
    obj.select_set(True)
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)


def transform_mesh(body, fn, extra=None, extra_indices=None):
    """Apply fn to EVERY shape-key block (see header: keys are absolute)."""
    mesh = body.data
    keys = mesh.shape_keys.key_blocks if mesh.shape_keys else []
    for kb in keys:
        for i in range(len(mesh.vertices)):
            co = fn(Vector(kb.data[i].co))
            if extra is not None and extra_indices is not None and i in extra_indices:
                co = extra(co)
            kb.data[i].co = co
    mesh.update()


def transform_bones(arm, fn, extra_bone_fn=None):
    """Edit bone rest head/tail from snapshotted values (shared joints once)."""
    bpy.context.view_layer.objects.active = arm
    bpy.ops.object.mode_set(mode="EDIT")
    try:
        snaps = {eb.name: (Vector(eb.head), Vector(eb.tail)) for eb in arm.data.edit_bones}
        for eb in arm.data.edit_bones:
            h, t = snaps[eb.name]
            h, t = fn(h), fn(t)
            if extra_bone_fn is not None:
                h, t = extra_bone_fn(eb.name, h, t)
            eb.head, eb.tail = h, t
    finally:
        bpy.ops.object.mode_set(mode="OBJECT")


def reset_pose(arm, body):
    for pb in arm.pose.bones:
        pb.rotation_euler = (0, 0, 0)
        pb.location = (0, 0, 0)
        pb.scale = (1, 1, 1)
    if body.data.shape_keys:
        for kb in body.data.shape_keys.key_blocks:
            kb.value = 0.0
    for tr in arm.animation_data.nla_tracks:
        tr.mute = False
    for tr in body.data.shape_keys.animation_data.nla_tracks:
        tr.mute = False
    bpy.context.scene.frame_set(1)


def export_glb(path):
    bpy.ops.export_scene.gltf(
        filepath=path, export_format="GLB",
        export_animations=True, export_nla_strips=True,
        export_force_sampling=True, export_optimize_animation_size=True,
        export_morph=True, export_morph_normal=True, export_morph_tangent=False,
        export_morph_animation=True, export_skins=True,
        export_yup=True, export_apply=True,
    )
    print("GLB bytes:", os.path.getsize(path), "->", path)


def render_static(path, cam_loc, target, res=512):
    scene = bpy.context.scene
    arm = bpy.data.objects["CompanionRig"]
    body = bpy.data.objects["Body"]
    scene.render.engine = "BLENDER_EEVEE"
    scene.render.resolution_x = res
    scene.render.resolution_y = res
    scene.render.film_transparent = True
    scene.render.filepath = path
    scene.render.image_settings.file_format = "PNG"
    cam = bpy.data.objects["Camera"]
    cam.location = cam_loc
    direction = Vector(target) - cam.location
    cam.rotation_euler = direction.to_track_quat("-Z", "Y").to_euler()
    scene.camera = cam
    for pb in arm.pose.bones:
        pb.rotation_euler = (0, 0, 0)
    if body.data.shape_keys:
        for kb in body.data.shape_keys.key_blocks:
            kb.value = 0.0
    for tr in arm.animation_data.nla_tracks:
        tr.mute = (tr.name != "IDLE")
    for tr in body.data.shape_keys.animation_data.nla_tracks:
        tr.mute = (tr.name != "IDLE")
    scene.frame_set(1)
    bpy.context.view_layer.update()
    bpy.ops.render.render(write_still=True)
    for tr in arm.animation_data.nla_tracks:
        tr.mute = False
    for tr in body.data.shape_keys.animation_data.nla_tracks:
        tr.mute = False
    print("RENDERED:", path, os.path.getsize(path), "bytes")


def mesh_stats(body):
    mesh = body.data
    return len(mesh.vertices), len(mesh.polygons)


def open_source():
    bpy.ops.wm.open_mainfile(filepath=SRC)
    return bpy.data.objects["CompanionRig"], bpy.data.objects["Body"]


# ---------------------------------------------------------------- parts
def add_grouped_part(obj, bone_name, mat_name):
    obj.data.materials.append(mat(mat_name))
    for p in obj.data.polygons:
        p.use_smooth = True
    vg = obj.vertex_groups.new(name=bone_name)
    vg.add(list(range(len(obj.data.vertices))), 1.0, "REPLACE")
    return obj


def sphere_part(name, loc, scale, bone_name, mat_name, seg=24, rings=16):
    bpy.ops.mesh.primitive_uv_sphere_add(segments=seg, ring_count=rings, radius=1.0, location=loc)
    o = bpy.context.active_object
    o.name = name
    o.scale = scale
    bake_transforms(o)
    return add_grouped_part(o, bone_name, mat_name)


def box_part(name, loc, dims, bone_name, mat_name, rot=(0, 0, 0)):
    bpy.ops.mesh.primitive_cube_add(location=loc, rotation=rot)
    o = bpy.context.active_object
    o.name = name
    o.dimensions = dims
    bake_transforms(o)
    return add_grouped_part(o, bone_name, mat_name)


def cylinder_between(name, p1, p2, radius, bone_name, mat_name, seg=16):
    p1, p2 = Vector(p1), Vector(p2)
    d = p2 - p1
    mid = (p1 + p2) / 2
    bpy.ops.mesh.primitive_cylinder_add(vertices=seg, radius=radius, depth=d.length, location=mid)
    o = bpy.context.active_object
    o.name = name
    o.rotation_mode = "QUATERNION"
    o.rotation_quaternion = Vector((0, 0, 1)).rotation_difference(d.normalized())
    bake_transforms(o)
    return add_grouped_part(o, bone_name, mat_name)


def cylinder_x_part(name, loc, radius, depth, bone_name, mat_name, seg=20):
    bpy.ops.mesh.primitive_cylinder_add(vertices=seg, radius=radius, depth=depth, location=loc,
                                        rotation=(0, math.radians(90), 0))
    o = bpy.context.active_object
    o.name = name
    bake_transforms(o)
    return add_grouped_part(o, bone_name, mat_name)


def join_parts(body, parts):
    names = [o.name for o in parts]
    bpy.ops.object.select_all(action="DESELECT")
    for o in parts:
        o.select_set(True)
    body.select_set(True)
    bpy.context.view_layer.objects.active = body
    bpy.ops.object.join()
    print("JOINED:", names, "-> verts/polys now", mesh_stats(body))


# ---------------------------------------------------------------- variants
def build_compact():
    arm, body = open_source()
    fn = lambda p: Vector((p.x * 1.08, p.y * 1.08, p.z * 0.75))
    transform_mesh(body, fn)
    transform_bones(arm, fn)
    reset_pose(arm, body)
    print("COMPACT stats (verts, polys):", mesh_stats(body))
    export_glb(os.path.join(MODEL_OUT, "MONAZZEM_Companion_Compact.glb"))
    render_static(os.path.join(FALLBACK_OUT, "companion_compact.png"),
                  (0, -2.6, 0.85), (0, 0, 0.65))


def build_orbital():
    arm, body = open_source()
    mesh = body.data
    head_gi = body.vertex_groups["head"].index
    head_idx = {v.index for v in mesh.vertices
                if any(g.group == head_gi for g in v.groups)}
    head_center = Vector((0, 0, 1.562))  # head centre after the global transform
    g = lambda p: Vector((p.x * 1.18, p.y * 1.18, p.z * 0.82 + 0.25))
    extra = lambda p: head_center + (p - head_center) * 1.18
    transform_mesh(body, g, extra=extra, extra_indices=head_idx)

    def bone_extra(name, h, t):
        if name == "head":
            return (head_center + (h - head_center) * 1.18,
                    head_center + (t - head_center) * 1.18)
        return (h, t)

    transform_bones(arm, g, extra_bone_fn=bone_extra)
    # Orbital ring: torus around the chest, tilted 20 deg, Teal, skinned to chest.
    bpy.ops.mesh.primitive_torus_add(major_radius=0.46, minor_radius=0.035,
                                     major_segments=32, minor_segments=10,
                                     location=(0, 0, 1.35),
                                     rotation=(math.radians(20), 0, 0))
    ring = bpy.context.active_object
    ring.name = "OrbitRing"
    bake_transforms(ring)
    add_grouped_part(ring, "chest", "Teal")
    join_parts(body, [ring])
    reset_pose(arm, body)
    print("ORBITAL stats (verts, polys):", mesh_stats(body))
    export_glb(os.path.join(MODEL_OUT, "MONAZZEM_Companion_Orbital.glb"))
    render_static(os.path.join(FALLBACK_OUT, "companion_orbital.png"),
                  (0, -2.6, 1.0), (0, 0, 0.85))


def build_droid():
    arm, body = open_source()
    parts = []
    # Antenna on the head + glowing tip.
    parts.append(cylinder_between("Antenna", (0, 0, 1.72), (0, 0, 1.90), 0.012, "head", "Dark"))
    parts.append(sphere_part("AntennaTip", (0, 0, 1.92), (0.032, 0.032, 0.032), "head", "Teal", 20, 14))
    # Ear discs on both sides of the head.
    for s, side in ((-1, "L"), (1, "R")):
        parts.append(cylinder_x_part(f"EarDisc_{side}", (s * 0.145, 0, 1.60), 0.045, 0.025, "head", "Dark"))
    # Shoulder pads.
    for s, side in ((-1, "L"), (1, "R")):
        parts.append(sphere_part(f"ShoulderPad_{side}", (s * 0.285, 0, 1.45),
                                 (0.095, 0.075, 0.065), f"shoulder.{side}", "White", 20, 14))
    # Chest panel (front) + backpack (back), both skinned to the chest.
    parts.append(box_part("ChestPanel", (0, -0.155, 1.32), (0.22, 0.025, 0.16), "chest", "Teal"))
    parts.append(box_part("Backpack", (0, 0.175, 1.30), (0.26, 0.09, 0.32), "chest", "NavyDark"))
    join_parts(body, parts)
    reset_pose(arm, body)
    print("DROID stats (verts, polys):", mesh_stats(body))
    export_glb(os.path.join(MODEL_OUT, "MONAZZEM_Companion_Droid.glb"))
    render_static(os.path.join(FALLBACK_OUT, "companion_droid.png"),
                  (0, -2.6, 1.05), (0, 0, 0.95))


build_compact()
build_orbital()
build_droid()
print("VARIANTS DONE")
