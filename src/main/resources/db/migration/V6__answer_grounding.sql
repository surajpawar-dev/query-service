-- How well the documents back each saved answer: a score, its level and the sentences they do
-- not back. Empty for questions and for answers given without documents.
ALTER TABLE conversation_messages ADD COLUMN grounding JSONB;
