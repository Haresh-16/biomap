"""One survey through photogrammetry: S3 images -> NodeODM -> COG + GLB -> S3 -> API status."""
from __future__ import annotations

import logging
import os
import shutil
from dataclasses import dataclass
from typing import Callable

from pyodm.types import TaskStatus

from .api_client import ApiClient
from .geo import find_one, orthophoto_to_web_cog
from .model3d import find_or_build_glb
from .odm_options import build_options

log = logging.getLogger(__name__)

IMAGE_EXT = {".jpg", ".jpeg", ".tif", ".tiff", ".png", ".dng"}
SIDECARS = {"gcp_list.txt", "geo.txt", "image_groups.txt"}


@dataclass
class Job:
    survey_id: str
    project_id: str
    bucket: str
    images_prefix: str
    output_prefix: str
    options: dict

    @staticmethod
    def from_message(msg: dict) -> "Job":
        job = Job(
            survey_id=msg["surveyId"],
            project_id=msg["projectId"],
            bucket=msg["bucket"],
            images_prefix=msg["imagesPrefix"],
            output_prefix=msg["outputPrefix"],
            options=msg.get("options") or {},
        )
        # Defence in depth: only ever read/write inside this survey's own prefixes.
        expected = f"{job.project_id}/{job.survey_id}/"
        if not (job.images_prefix == f"raw/{expected}images/" and job.output_prefix == f"processed/{expected}"):
            raise ValueError("Job prefixes do not match the survey")
        return job


class JobFailed(Exception):
    pass


def process_job(job: Job, *, s3, node, api: ApiClient, work_root: str, max_concurrency: int,
                keepalive: Callable[[], None] = lambda: None) -> dict:
    work = os.path.join(work_root, job.survey_id)
    shutil.rmtree(work, ignore_errors=True)
    images_dir = os.path.join(work, "images")
    assets_dir = os.path.join(work, "assets")
    os.makedirs(images_dir)
    task = None
    try:
        api.report(job.survey_id, "PROCESSING", progress=1)

        files = _download_inputs(s3, job, images_dir, keepalive)
        log.info("survey %s: %d input files", job.survey_id, len(files))
        api.report(job.survey_id, "PROCESSING", progress=10)

        options = build_options(job.options, max_concurrency)
        task = node.create_task(
            files, options=options, name=f"biomap-{job.survey_id}",
            progress_callback=lambda pct: (keepalive(), api.progress(job.survey_id, 10 + pct * 0.10)),
        )
        api.report(job.survey_id, "PROCESSING", progress=20, odm_task_id=task.uuid)

        def on_status(info):
            keepalive()
            api.progress(job.survey_id, 20 + (info.progress or 0) * 0.65, odm_task_id=task.uuid)

        try:
            task.wait_for_completion(status_callback=on_status, interval=10)
        except Exception as e:  # pyodm raises TaskFailedError on FAILED/CANCELED
            info = task.info()
            raise JobFailed(info.last_error or str(e)) from e
        info = task.info()
        if info.status != TaskStatus.COMPLETED:
            raise JobFailed(info.last_error or f"ODM task ended as {info.status.name}")

        api.report(job.survey_id, "PROCESSING", progress=86)
        task.download_assets(assets_dir)
        keepalive()

        result = _publish_outputs(job, s3, assets_dir, work)
        api.report(job.survey_id, "COMPLETED", orthophoto_key=result["orthophoto_key"],
                   model_key=result.get("model_key"), bounds=result["bounds"])
        return result
    except Exception as e:
        log.exception("survey %s failed", job.survey_id)
        api.report(job.survey_id, "FAILED", error=_friendly(e))
        raise
    finally:
        if task is not None:
            try:
                task.remove()  # free NodeODM disk; outputs already live in S3
            except Exception:
                pass
        shutil.rmtree(work, ignore_errors=True)


def _download_inputs(s3, job: Job, images_dir: str, keepalive) -> list[str]:
    paths = []
    paginator = s3.get_paginator("list_objects_v2")
    for page in paginator.paginate(Bucket=job.bucket, Prefix=job.images_prefix):
        for obj in page.get("Contents", []):
            name = obj["Key"][len(job.images_prefix):]
            ext = os.path.splitext(name)[1].lower()
            if "/" in name or not (ext in IMAGE_EXT or name.lower() in SIDECARS):
                continue
            dst = os.path.join(images_dir, name)
            s3.download_file(job.bucket, obj["Key"], dst)
            paths.append(dst)
            keepalive()
    if sum(1 for p in paths if os.path.splitext(p)[1].lower() in IMAGE_EXT) < 5:
        raise JobFailed("Fewer than 5 images found for this survey")
    return paths


def _publish_outputs(job: Job, s3, assets_dir: str, work: str) -> dict:
    ortho_src = find_one(assets_dir, ["odm_orthophoto/odm_orthophoto.tif", "**/odm_orthophoto.tif"])
    if not ortho_src:
        raise JobFailed("ODM produced no orthophoto (too little overlap or no GPS in the images?)")
    cog_path = os.path.join(work, "orthophoto.cog.tif")
    bounds = orthophoto_to_web_cog(ortho_src, cog_path)
    ortho_key = f"{job.output_prefix}orthophoto.tif"
    s3.upload_file(cog_path, job.bucket, ortho_key, ExtraArgs={"ContentType": "image/tiff"})
    result = {"orthophoto_key": ortho_key, "bounds": bounds}

    if job.options.get("model3d"):
        glb = find_or_build_glb(assets_dir, os.path.join(work, "model.glb"))
        if glb:
            model_key = f"{job.output_prefix}model.glb"
            s3.upload_file(glb, job.bucket, model_key, ExtraArgs={"ContentType": "model/gltf-binary"})
            result["model_key"] = model_key
        else:
            log.warning("survey %s: 3D model requested but ODM produced none", job.survey_id)
    return result


def _friendly(e: Exception) -> str:
    msg = str(e) or e.__class__.__name__
    lowered = msg.lower()
    if "memory" in lowered or "killed" in lowered or "-9" in lowered:
        return ("The processing node ran out of memory. Try fewer images, 'fast' quality, "
                "or a larger processing node. (" + msg[:300] + ")")
    if "not enough" in lowered and "image" in lowered:
        return "Not enough overlapping images to reconstruct the area. (" + msg[:300] + ")"
    return msg[:2000]
