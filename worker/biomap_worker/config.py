import os
from dataclasses import dataclass


def _env(name: str, default: str | None = None) -> str | None:
    v = os.environ.get(name)
    return v if v not in (None, "") else default


@dataclass(frozen=True)
class Settings:
    queue_url: str
    region: str
    s3_endpoint: str | None
    sqs_endpoint: str | None
    nodeodm_url: str
    nodeodm_token: str
    api_url: str
    internal_token: str
    work_dir: str
    state_dir: str
    visibility_timeout: int
    max_concurrency: int

    @staticmethod
    def from_env() -> "Settings":
        return Settings(
            queue_url=_env("JOB_QUEUE_URL", "http://localhost:9324/000000000000/biomap-jobs"),
            region=_env("AWS_REGION", "ap-south-1"),
            s3_endpoint=_env("AWS_S3_ENDPOINT"),
            sqs_endpoint=_env("AWS_SQS_ENDPOINT"),
            nodeodm_url=_env("NODEODM_URL", "http://localhost:3000"),
            nodeodm_token=_env("NODEODM_TOKEN", ""),
            api_url=_env("API_URL", "http://localhost:8080").rstrip("/"),
            internal_token=_env("INTERNAL_TOKEN", "dev-internal-token"),
            work_dir=_env("WORK_DIR", "/tmp/biomap"),
            state_dir=_env("STATE_DIR", "/tmp/biomap-state"),
            # A job can take hours; the message is kept invisible and extended while we work on it.
            visibility_timeout=int(_env("VISIBILITY_TIMEOUT", "900")),
            max_concurrency=int(_env("ODM_MAX_CONCURRENCY", str(os.cpu_count() or 2))),
        )
