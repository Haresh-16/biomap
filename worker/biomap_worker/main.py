"""Worker entrypoint: long-poll SQS, run one photogrammetry job at a time.

One job at a time is deliberate: ODM uses all the RAM it can get, and on an 8 GB node two jobs would both fail.
Scale out by adding worker+NodeODM instances, not threads.
"""
from __future__ import annotations

import json
import logging
import os
import signal
import time

import boto3
from pyodm import Node

from .api_client import ApiClient
from .config import Settings
from .pipeline import Job, process_job

log = logging.getLogger("biomap_worker")
_stop = False


def _handle_stop(*_):
    global _stop
    _stop = True
    log.info("shutdown requested; finishing current job first")


class Heartbeat:
    """Files the host's idle-shutdown timer reads (see infra/terraform/templates/worker-userdata.sh.tftpl):
    busy          exists while a job runs
    last_job_end  mtime = when the worker last became idle (or started)
    alive         mtime = last poll, for health checks
    """

    def __init__(self, state_dir: str):
        os.makedirs(state_dir, exist_ok=True)
        self.alive = os.path.join(state_dir, "alive")
        self.busy = os.path.join(state_dir, "busy")
        self.last_job_end = os.path.join(state_dir, "last_job_end")

    def touch(self):
        _write(self.alive)

    def set_busy(self, busy: bool):
        if busy:
            _write(self.busy)
        else:
            if os.path.exists(self.busy):
                os.remove(self.busy)
            _write(self.last_job_end)
        self.touch()


def _write(path: str) -> None:
    with open(path, "w") as f:
        f.write(str(int(time.time())))


def main() -> None:
    logging.basicConfig(level=os.environ.get("LOG_LEVEL", "INFO"),
                        format="%(asctime)s %(levelname)s %(name)s: %(message)s")
    signal.signal(signal.SIGTERM, _handle_stop)
    signal.signal(signal.SIGINT, _handle_stop)

    cfg = Settings.from_env()
    session = boto3.session.Session(region_name=cfg.region)
    sqs = session.client("sqs", endpoint_url=cfg.sqs_endpoint)
    s3 = session.client("s3", endpoint_url=cfg.s3_endpoint)
    api = ApiClient(cfg.api_url, cfg.internal_token)
    hb = Heartbeat(cfg.state_dir)
    hb.set_busy(False)

    node = Node.from_url(cfg.nodeodm_url)
    if cfg.nodeodm_token:
        node.token = cfg.nodeodm_token
    _wait_for_node(node)

    log.info("waiting for jobs on %s", cfg.queue_url)
    while not _stop:
        hb.touch()
        resp = sqs.receive_message(QueueUrl=cfg.queue_url, MaxNumberOfMessages=1,
                                   WaitTimeSeconds=20, VisibilityTimeout=cfg.visibility_timeout)
        for msg in resp.get("Messages", []):
            receipt = msg["ReceiptHandle"]
            last_extend = [time.monotonic()]

            def keepalive():
                hb.touch()
                # Keep the message hidden while we work so no other worker picks it up.
                if time.monotonic() - last_extend[0] > cfg.visibility_timeout / 3:
                    sqs.change_message_visibility(QueueUrl=cfg.queue_url, ReceiptHandle=receipt,
                                                  VisibilityTimeout=cfg.visibility_timeout)
                    last_extend[0] = time.monotonic()

            try:
                job = Job.from_message(json.loads(msg["Body"]))
            except Exception:
                log.exception("dropping malformed message")
                sqs.delete_message(QueueUrl=cfg.queue_url, ReceiptHandle=receipt)
                continue

            hb.set_busy(True)
            try:
                process_job(job, s3=s3, node=node, api=api, work_root=cfg.work_dir,
                            max_concurrency=cfg.max_concurrency, keepalive=keepalive)
                sqs.delete_message(QueueUrl=cfg.queue_url, ReceiptHandle=receipt)
            except Exception:
                # FAILED was already reported to the API; the user can fix inputs and requeue.
                # Deleting avoids burning hours retrying a job that will fail the same way.
                sqs.delete_message(QueueUrl=cfg.queue_url, ReceiptHandle=receipt)
            finally:
                hb.set_busy(False)


def _wait_for_node(node: Node, attempts: int = 60) -> None:
    for i in range(attempts):
        try:
            info = node.info()
            log.info("NodeODM ready: engine %s %s, %s cores, %s MB RAM free",
                     info.engine, info.engine_version, info.cpu_cores,
                     (info.available_memory or 0) // (1024 * 1024))
            return
        except Exception as e:
            log.info("waiting for NodeODM (%s)", e)
            time.sleep(5)
    raise SystemExit("NodeODM never became reachable")


if __name__ == "__main__":
    main()
