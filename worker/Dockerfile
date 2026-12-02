FROM python:3.12-slim
# rasterio wheels bundle GDAL, but that GDAL links against the system libexpat,
# which the slim base image leaves out.
ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
RUN apt-get update && apt-get install -y --no-install-recommends libexpat1 \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY biomap_worker ./biomap_worker
RUN useradd -m worker && mkdir -p /work /state && chown worker /work /state
USER worker
ENV WORK_DIR=/work STATE_DIR=/state
CMD ["python", "-m", "biomap_worker.main"]
