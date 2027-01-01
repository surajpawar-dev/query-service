-- Questions a person watches. The answer is kept with a fingerprint of the passages it came from;
-- when a check finds other passages (a new upload, a new version, a deleted file) the question is
-- answered again and, if the answer differs, the old one is kept beside it until the person has
-- seen the change.
CREATE TABLE answer_watches (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(255) NOT NULL,
    question TEXT NOT NULL,
    mode VARCHAR(32) NOT NULL,
    document_ids JSONB,
    answer TEXT NOT NULL,
    sources JSONB,
    grounding JSONB,
    fingerprint VARCHAR(64) NOT NULL,
    previous_answer TEXT,
    previous_sources JSONB,
    previous_grounding JSONB,
    changed_at TIMESTAMPTZ,
    seen BOOLEAN NOT NULL DEFAULT TRUE,
    checked_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_answer_watches_owner ON answer_watches (owner_id, created_at DESC);
