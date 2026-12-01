FROM python:3.12-slim
# rasterio wheels bundle GDAL, so no system GDAL is needed.
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY biomap_worker ./biomap_worker
RUN useradd -m worker && mkdir -p /work /state && chown worker /work /state
USER worker
ENV WORK_DIR=/work STATE_DIR=/state
CMD ["python", "-m", "biomap_worker.main"]
