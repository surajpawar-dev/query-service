-- Read-only copies of a chat, opened by a link. The copy holds the messages up to when it was
-- shared or last updated, so later messages stay private. One link per chat; deleting the chat
-- removes its link. Sources keep only the quoted passage, the file name and the page.
CREATE TABLE shared_chats (
    id UUID PRIMARY KEY,
    token VARCHAR(64) NOT NULL,
    owner_id VARCHAR(255) NOT NULL,
    conversation_id UUID NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    audience VARCHAR(16) NOT NULL,
    messages JSONB NOT NULL,
    message_count INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_shared_chats_token UNIQUE (token),
    CONSTRAINT uq_shared_chats_conversation UNIQUE (conversation_id),
    CONSTRAINT ck_shared_chats_audience CHECK (audience IN ('ANYONE', 'SIGNED_IN'))
);

CREATE INDEX idx_shared_chats_owner_updated ON shared_chats (owner_id, updated_at DESC);
