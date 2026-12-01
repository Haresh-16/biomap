"""Make ODM outputs browser-friendly.

The orthophoto becomes a Web-Mercator, tile-aligned Cloud Optimized GeoTIFF. The browser (OpenLayers) reads
it straight from S3 with HTTP range requests, so no tile server has to run, which keeps hosting on free tier.
"""
from __future__ import annotations

import glob
import os

import morecantile
import rasterio
from rasterio.vrt import WarpedVRT
from rasterio.warp import transform_bounds
from rio_cogeo.cogeo import cog_translate, cog_validate
from rio_cogeo.profiles import cog_profiles


WEB_MERCATOR = morecantile.tms.get("WebMercatorQuad")


def find_one(root: str, patterns: list[str]) -> str | None:
    for pattern in patterns:
        hits = sorted(glob.glob(os.path.join(root, pattern), recursive=True))
        if hits:
            return hits[0]
    return None


def orthophoto_to_web_cog(src_path: str, dst_path: str) -> list[float]:
    """Convert an orthophoto to an RGBA Web-Mercator COG. Returns [minLon, minLat, maxLon, maxLat]."""
    profile = cog_profiles.get("deflate")
    profile.update({"predictor": 2, "blockxsize": 256, "blockysize": 256})
    with rasterio.open(src_path) as src:
        if src.count < 3:
            raise ValueError(f"Expected an RGB(A) orthophoto, got {src.count} band(s)")
        if src.crs is None:
            raise ValueError("Orthophoto has no CRS; were the images geotagged?")
        if src.count == 3:
            # ODM normally writes RGBA; add alpha if not so the map shows no black collar.
            with WarpedVRT(src, add_alpha=True) as vrt:
                _translate(vrt, dst_path, profile)
        else:
            _translate(src, dst_path, profile, indexes=[1, 2, 3, 4])

    valid, errors, _ = cog_validate(dst_path, quiet=True)
    if not valid:
        raise RuntimeError(f"COG validation failed: {errors}")
    return bounds_wgs84(dst_path)


def _translate(source, dst_path: str, profile: dict, indexes=None) -> None:
    cog_translate(
        source,
        dst_path,
        profile,
        indexes=indexes,
        tms=WEB_MERCATOR,                # reprojects to EPSG:3857 and aligns to the XYZ tile grid
        overview_resampling="average",
        resampling="bilinear",
        in_memory=False,                 # stream through disk: orthophotos can exceed worker RAM
        quiet=True,
        config={"GDAL_NUM_THREADS": "ALL_CPUS", "GDAL_TIFF_INTERNAL_MASK": True},
    )


def bounds_wgs84(path: str) -> list[float]:
    with rasterio.open(path) as ds:
        b = transform_bounds(ds.crs, "EPSG:4326", *ds.bounds, densify_pts=21)
    return [round(v, 7) for v in b]
