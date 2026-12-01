import rasterio
from rio_cogeo.cogeo import cog_validate

from biomap_worker.geo import orthophoto_to_web_cog


def _check(out, bounds):
    assert cog_validate(out, quiet=True)[0]
    with rasterio.open(out) as ds:
        assert ds.crs.to_epsg() == 3857
        assert ds.count == 4
        assert ds.overviews(1), "COG should have overviews for zoomed-out viewing"
    min_lon, min_lat, max_lon, max_lat = bounds
    assert 80.0 < min_lon < max_lon < 80.4
    assert 12.8 < min_lat < max_lat < 13.2


def test_rgba_orthophoto_becomes_web_cog(ortho_factory, tmp_path):
    out = str(tmp_path / "out.tif")
    _check(out, orthophoto_to_web_cog(ortho_factory(4), out))


def test_rgb_orthophoto_gets_alpha(ortho_factory, tmp_path):
    out = str(tmp_path / "out3.tif")
    _check(out, orthophoto_to_web_cog(ortho_factory(3), out))
