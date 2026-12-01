from biomap_worker.odm_options import build_options


def test_fast_ortho_only():
    o = build_options({"quality": "fast", "model3d": False}, 2)
    assert o["fast-orthophoto"] is True and o["skip-3dmodel"] is True and "gltf" not in o


def test_3d_drops_fast_orthophoto_and_enables_glb():
    o = build_options({"quality": "fast", "model3d": True}, 2)
    assert "fast-orthophoto" not in o and o["gltf"] is True and "skip-3dmodel" not in o


def test_unknown_quality_falls_back_to_standard():
    o = build_options({"quality": "ultra"}, 0)
    assert o["pc-quality"] == "medium" and o["max-concurrency"] == 1
