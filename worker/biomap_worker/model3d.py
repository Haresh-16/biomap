"""Locate (or build) a single-file GLB of the textured mesh for the browser's three.js viewer."""
from __future__ import annotations

from .geo import find_one


def find_or_build_glb(assets_dir: str, out_path: str) -> str | None:
    # ODM writes odm_texturing/odm_textured_model_geo.glb when --gltf is on.
    glb = find_one(assets_dir, ["odm_texturing/*_geo.glb", "odm_texturing/*.glb", "**/*.glb"])
    if glb:
        return glb

    obj = find_one(assets_dir, ["odm_texturing/odm_textured_model_geo.obj", "odm_texturing/*.obj"])
    if not obj:
        return None
    # Fallback for older ODM builds without --gltf support.
    import trimesh

    scene = trimesh.load(obj, force="scene")
    scene.export(out_path, file_type="glb")
    return out_path
