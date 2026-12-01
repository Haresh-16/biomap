import os
import sys

import numpy as np
import pytest
import rasterio
from rasterio.transform import from_origin

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))


def make_orthophoto(path: str, bands: int = 4, size: int = 600) -> None:
    """Synthetic RGBA orthophoto in UTM 44N, centred near Chennai (≈80.2E, 13.0N)."""
    data = np.zeros((bands, size, size), dtype=np.uint8)
    yy, xx = np.mgrid[0:size, 0:size]
    data[0] = (xx * 255 // size).astype(np.uint8)
    data[1] = (yy * 255 // size).astype(np.uint8)
    data[2] = 120
    if bands == 4:
        data[3] = 255
        data[3, :40, :] = 0  # transparent collar like ODM's
    transform = from_origin(413000, 1438000, 0.05, 0.05)  # 5 cm GSD
    with rasterio.open(path, "w", driver="GTiff", width=size, height=size, count=bands, dtype="uint8",
                       crs="EPSG:32644", transform=transform) as dst:
        dst.write(data)


@pytest.fixture
def ortho_factory(tmp_path):
    def _make(bands=4):
        p = tmp_path / f"ortho_{bands}.tif"
        make_orthophoto(str(p), bands=bands)
        return str(p)
    return _make
