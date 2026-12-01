from __future__ import annotations

import logging
import time

import requests

log = logging.getLogger(__name__)


class ApiClient:
    """Reports job status to the Java API's internal endpoint."""

    def __init__(self, base_url: str, token: str, session: requests.Session | None = None):
        self.base_url = base_url
        self.token = token
        self.http = session or requests.Session()
        self._last_progress_sent = 0.0

    def report(self, survey_id: str, status: str, *, progress: int | None = None, error: str | None = None,
               orthophoto_key: str | None = None, model_key: str | None = None,
               bounds: list[float] | None = None, odm_task_id: str | None = None, retries: int = 5) -> None:
        body = {"status": status, "progress": progress, "error": error, "orthophotoKey": orthophoto_key,
                "modelKey": model_key, "bounds": bounds, "odmTaskId": odm_task_id}
        body = {k: v for k, v in body.items() if v is not None}
        url = f"{self.base_url}/api/internal/surveys/{survey_id}/status"
        for attempt in range(1, retries + 1):
            try:
                r = self.http.post(url, json=body, headers={"X-Internal-Token": self.token}, timeout=15)
                if r.status_code < 300:
                    return
                if 400 <= r.status_code < 500:
                    log.error("API rejected status update for %s: %s %s", survey_id, r.status_code, r.text[:300])
                    return
            except requests.RequestException as e:
                log.warning("Status update failed (attempt %d): %s", attempt, e)
            time.sleep(min(30, 2 ** attempt))
        if status in ("COMPLETED", "FAILED"):
            raise RuntimeError(f"Could not report final status {status} for survey {survey_id}")

    def progress(self, survey_id: str, pct: float, odm_task_id: str | None = None, min_interval: float = 15.0) -> None:
        """Throttled PROCESSING updates so a long job doesn't hammer the API."""
        now = time.monotonic()
        if now - self._last_progress_sent < min_interval:
            return
        self._last_progress_sent = now
        try:
            self.report(survey_id, "PROCESSING", progress=int(pct), odm_task_id=odm_task_id, retries=1)
        except Exception as e:  # progress is best-effort
            log.debug("progress update skipped: %s", e)
