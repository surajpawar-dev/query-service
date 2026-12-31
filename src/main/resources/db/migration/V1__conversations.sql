-- Saved chats. Each person sees only their own; deleting a chat removes its messages.
CREATE TABLE conversations (
    id UUID PRIMARY KEY,
    owner_id VARCHAR(255) NOT NULL,
    title VARCHAR(200) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_conversations_owner_updated ON conversations (owner_id, updated_at DESC);

CREATE TABLE conversation_messages (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    position INTEGER NOT NULL,
    role VARCHAR(16) NOT NULL,
    content TEXT NOT NULL,
    sources JSONB,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_conversation_messages_position UNIQUE (conversation_id, position),
    CONSTRAINT ck_conversation_messages_role CHECK (role IN ('user', 'assistant'))
);
