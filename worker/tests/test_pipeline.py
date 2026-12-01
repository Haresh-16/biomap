import os
import shutil

import boto3
import numpy as np
import pytest
import trimesh
from moto import mock_aws
from pyodm.types import TaskStatus

from biomap_worker.pipeline import Job, JobFailed, process_job
from conftest import make_orthophoto

SURVEY, PROJECT, BUCKET = "s-1", "p-1", "biomap-data"


class FakeInfo:
    def __init__(self, status, progress=100, last_error=""):
        self.status, self.progress, self.last_error = status, progress, last_error


class FakeTask:
    uuid = "odm-task-1"

    def __init__(self, fail=False, with_model=True):
        self.fail, self.with_model, self.removed = fail, with_model, False

    def wait_for_completion(self, status_callback=None, interval=3):
        status_callback(FakeInfo(TaskStatus.RUNNING, 50))
        if self.fail:
            raise RuntimeError("Task failed")

    def info(self):
        return FakeInfo(TaskStatus.FAILED, 30, "Not enough images matched") if self.fail else FakeInfo(TaskStatus.COMPLETED)

    def download_assets(self, dest):
        os.makedirs(os.path.join(dest, "odm_orthophoto"), exist_ok=True)
        make_orthophoto(os.path.join(dest, "odm_orthophoto", "odm_orthophoto.tif"))
        if self.with_model:
            os.makedirs(os.path.join(dest, "odm_texturing"), exist_ok=True)
            trimesh.creation.box().export(os.path.join(dest, "odm_texturing", "odm_textured_model_geo.glb"))
        return dest

    def remove(self):
        self.removed = True


class FakeNode:
    def __init__(self, task):
        self.task, self.created = task, None

    def create_task(self, files, options, name, progress_callback):
        self.created = {"files": files, "options": options, "name": name}
        progress_callback(100)
        return self.task


class FakeApi:
    def __init__(self):
        self.reports = []

    def report(self, survey_id, status, **kw):
        self.reports.append((status, kw))

    def progress(self, survey_id, pct, odm_task_id=None):
        self.reports.append(("PROGRESS", {"pct": pct}))


def job(model3d=True):
    return Job.from_message({
        "surveyId": SURVEY, "projectId": PROJECT, "bucket": BUCKET,
        "imagesPrefix": f"raw/{PROJECT}/{SURVEY}/images/", "outputPrefix": f"processed/{PROJECT}/{SURVEY}/",
        "options": {"quality": "standard", "model3d": model3d}})


@pytest.fixture
def s3():
    with mock_aws():
        c = boto3.client("s3", region_name="ap-south-1")
        c.create_bucket(Bucket=BUCKET, CreateBucketConfiguration={"LocationConstraint": "ap-south-1"})
        for i in range(6):
            c.put_object(Bucket=BUCKET, Key=f"raw/{PROJECT}/{SURVEY}/images/IMG_{i:04d}.JPG", Body=b"jpeg")
        c.put_object(Bucket=BUCKET, Key=f"raw/{PROJECT}/{SURVEY}/images/notes.docx", Body=b"ignored")
        yield c


def test_happy_path_publishes_cog_and_glb(s3, tmp_path):
    api, task = FakeApi(), FakeTask()
    node = FakeNode(task)
    result = process_job(job(), s3=s3, node=node, api=api, work_root=str(tmp_path), max_concurrency=2)

    assert len(node.created["files"]) == 6, "only image files are sent to ODM"
    assert node.created["options"]["gltf"] is True
    keys = {o["Key"] for o in s3.list_objects_v2(Bucket=BUCKET, Prefix="processed/")["Contents"]}
    assert keys == {f"processed/{PROJECT}/{SURVEY}/orthophoto.tif", f"processed/{PROJECT}/{SURVEY}/model.glb"}
    final_status, final = api.reports[-1]
    assert final_status == "COMPLETED"
    assert final["orthophoto_key"] == result["orthophoto_key"] and final["model_key"].endswith("model.glb")
    assert len(final["bounds"]) == 4
    assert task.removed and not os.path.exists(tmp_path / SURVEY)


def test_failure_is_reported_with_odm_error(s3, tmp_path):
    api, task = FakeApi(), FakeTask(fail=True)
    with pytest.raises(JobFailed):
        process_job(job(), s3=s3, node=FakeNode(task), api=api, work_root=str(tmp_path), max_concurrency=2)
    status, kw = api.reports[-1]
    assert status == "FAILED" and "Not enough images" in kw["error"]
    assert task.removed


def test_rejects_message_pointing_at_another_survey():
    with pytest.raises(ValueError):
        Job.from_message({"surveyId": "a", "projectId": "p", "bucket": "b",
                          "imagesPrefix": "raw/p/OTHER/images/", "outputPrefix": "processed/p/a/"})
