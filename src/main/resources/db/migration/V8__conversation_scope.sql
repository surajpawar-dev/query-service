-- Where each saved chat last looked for its answers, so reopening it asks the same place again.
-- Chats saved before this keep empty columns and open with the default scope.
ALTER TABLE conversations ADD COLUMN scope_mode VARCHAR(32);
ALTER TABLE conversations ADD COLUMN scope_document_ids JSONB;
ALTER TABLE conversations ADD COLUMN scope_collection_id UUID;
