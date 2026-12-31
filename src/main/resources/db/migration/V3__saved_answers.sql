-- Answers kept for a while so the same question from the same person is answered again without
-- searching or calling the model. The key covers the question as written (case, spacing and the
-- final question mark ignored), the mode, the documents searched, how many passages were used and
-- whether sources were sent. question_hash covers the question alone, so a thumbs down on an
-- answer can drop every saved copy of it.
CREATE TABLE saved_answers (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(255) NOT NULL,
    cache_key VARCHAR(64) NOT NULL,
    question_hash VARCHAR(64) NOT NULL,
    question TEXT NOT NULL,
    answer TEXT NOT NULL,
    sources JSONB,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_saved_answers_owner_key UNIQUE (owner_id, cache_key)
);

CREATE INDEX idx_saved_answers_owner_question ON saved_answers (owner_id, question_hash);
CREATE INDEX idx_saved_answers_owner_expires ON saved_answers (owner_id, expires_at);
