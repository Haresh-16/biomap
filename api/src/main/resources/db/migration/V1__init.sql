CREATE EXTENSION IF NOT EXISTS postgis;

CREATE TABLE app_user (
    id          UUID PRIMARY KEY,
    subject     VARCHAR(255) NOT NULL UNIQUE,   -- Cognito "sub"
    email       VARCHAR(320) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX app_user_email_lower ON app_user (lower(email));

CREATE TABLE project (
    id          UUID PRIMARY KEY,
    name        VARCHAR(200) NOT NULL,
    description TEXT,
    owner_id    UUID NOT NULL REFERENCES app_user(id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX project_owner_idx ON project (owner_id);

CREATE TABLE project_member (
    project_id  UUID NOT NULL REFERENCES project(id) ON DELETE CASCADE,
    user_id     UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role        VARCHAR(16) NOT NULL CHECK (role IN ('OWNER','EDITOR','VIEWER')),
    added_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (project_id, user_id)
);
CREATE INDEX project_member_user_idx ON project_member (user_id);

-- One drone flight over a site = one survey. Repeat surveys over time give the monitoring series.
CREATE TABLE survey (
    id              UUID PRIMARY KEY,
    project_id      UUID NOT NULL REFERENCES project(id) ON DELETE CASCADE,
    name            VARCHAR(200) NOT NULL,
    captured_on     DATE,
    status          VARCHAR(16) NOT NULL CHECK (status IN ('CREATED','QUEUED','PROCESSING','COMPLETED','FAILED')),
    progress        INT NOT NULL DEFAULT 0,
    image_count     INT NOT NULL DEFAULT 0,
    options         JSONB NOT NULL DEFAULT '{}'::jsonb,
    error           TEXT,
    orthophoto_key  VARCHAR(1024),
    model_key       VARCHAR(1024),
    bounds          JSONB,               -- [minLon, minLat, maxLon, maxLat]
    odm_task_id     VARCHAR(64),
    created_by      UUID NOT NULL REFERENCES app_user(id),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    queued_at       TIMESTAMPTZ,
    completed_at    TIMESTAMPTZ
);
CREATE INDEX survey_project_idx ON survey (project_id);
CREATE INDEX survey_queued_idx ON survey (queued_at);

CREATE TABLE annotation (
    id          UUID PRIMARY KEY,
    survey_id   UUID NOT NULL REFERENCES survey(id) ON DELETE CASCADE,
    kind        VARCHAR(8) NOT NULL CHECK (kind IN ('MAP','MODEL')),
    geometry    JSONB NOT NULL,          -- MAP: GeoJSON geometry in EPSG:4326; MODEL: {type:Point, coordinates:[x,y,z]} in model space
    geom        geometry(Geometry, 4326),-- derived from geometry for MAP annotations (spatial queries)
    label       VARCHAR(200) NOT NULL,   -- species / taxon / habitat class
    properties  JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_by  UUID NOT NULL REFERENCES app_user(id),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX annotation_survey_idx ON annotation (survey_id);
CREATE INDEX annotation_geom_idx ON annotation USING GIST (geom);
CREATE INDEX annotation_label_idx ON annotation (lower(label));

CREATE OR REPLACE FUNCTION annotation_sync_geom() RETURNS trigger AS $$
BEGIN
    IF NEW.kind = 'MAP' THEN
        NEW.geom := ST_SetSRID(ST_GeomFromGeoJSON(NEW.geometry::text), 4326);
    ELSE
        NEW.geom := NULL;
    END IF;
    NEW.updated_at := now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER annotation_geom_trg
    BEFORE INSERT OR UPDATE OF geometry, kind ON annotation
    FOR EACH ROW EXECUTE FUNCTION annotation_sync_geom();

CREATE TABLE subscription (
    user_id                  UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    plan                     VARCHAR(16) NOT NULL,
    status                   VARCHAR(16) NOT NULL CHECK (status IN ('PENDING','ACTIVE','CANCELLED','HALTED')),
    provider                 VARCHAR(16) NOT NULL,
    provider_subscription_id VARCHAR(128) UNIQUE,
    current_period_end       TIMESTAMPTZ,
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- Webhook idempotency: providers retry, so remember which events were applied.
CREATE TABLE webhook_event (
    id           VARCHAR(128) PRIMARY KEY,
    provider     VARCHAR(16) NOT NULL,
    received_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
