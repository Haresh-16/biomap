"""Translate a survey's user-facing choices into ODM processing options.

Defaults are tuned for small machines (the 8 GB free-tier worker): they cap resolution and point-cloud
density, which is where ODM's memory goes. See https://docs.opendronemap.org/arguments/
"""

QUALITY_PRESETS: dict[str, dict] = {
    # Orthophoto only, no dense cloud: minutes instead of hours, lowest memory.
    "fast": {"fast-orthophoto": True, "feature-quality": "medium", "orthophoto-resolution": 5},
    "standard": {"feature-quality": "high", "pc-quality": "medium", "orthophoto-resolution": 3},
    "high": {"feature-quality": "high", "pc-quality": "high", "orthophoto-resolution": 2},
}


def build_options(user_options: dict, max_concurrency: int) -> dict:
    quality = str(user_options.get("quality", "standard")).lower()
    opts = dict(QUALITY_PRESETS.get(quality, QUALITY_PRESETS["standard"]))
    want_3d = bool(user_options.get("model3d", False))

    if want_3d:
        # A textured mesh needs the dense reconstruction that fast-orthophoto skips.
        opts.pop("fast-orthophoto", None)
        opts.setdefault("pc-quality", "medium")
        opts["gltf"] = True                  # single-file GLB for the browser viewer
        opts["mesh-size"] = 200000           # keep the mesh light enough for web viewing
    else:
        opts["skip-3dmodel"] = True

    opts.update({
        "auto-boundary": True,               # trim the ragged edges of the survey area
        "max-concurrency": max(1, max_concurrency),
        "orthophoto-compression": "DEFLATE",
    })
    return opts
