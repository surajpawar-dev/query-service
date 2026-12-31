-- A thumbs up or down on an answer, one per answer. The question, the answer, its sources and
-- the best search score are copied in, so answers can be reviewed without opening the chat.
-- Deleting the chat removes its feedback too.
CREATE TABLE answer_feedback (
    id UUID PRIMARY KEY,
    message_id UUID NOT NULL REFERENCES conversation_messages (id) ON DELETE CASCADE,
    conversation_id UUID NOT NULL,
    owner_id VARCHAR(255) NOT NULL,
    rating VARCHAR(8) NOT NULL,
    comment VARCHAR(1000),
    question TEXT NOT NULL,
    answer TEXT NOT NULL,
    sources JSONB,
    top_score DOUBLE PRECISION,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_answer_feedback_message UNIQUE (message_id),
    CONSTRAINT ck_answer_feedback_rating CHECK (rating IN ('UP', 'DOWN'))
);

CREATE INDEX idx_answer_feedback_owner_updated ON answer_feedback (owner_id, updated_at DESC);
CREATE INDEX idx_answer_feedback_rating_updated ON answer_feedback (rating, updated_at DESC);
