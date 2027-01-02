-- Rows as they stood after V1, so later migrations are tested over real data.
INSERT INTO conversations (id, owner_id, title, created_at, updated_at, version)
VALUES ('10000000-0000-0000-0000-000000000001', 'asha@example.com', 'Leave policy', now(), now(), 3);

INSERT INTO conversation_messages (id, conversation_id, position, role, content, sources, created_at)
VALUES ('10000000-0000-0000-0001-000000000001', '10000000-0000-0000-0000-000000000001', 0, 'user',
        'How many leave days do I get?', NULL, now()),
       ('10000000-0000-0000-0001-000000000002', '10000000-0000-0000-0000-000000000001', 1,
        'assistant', 'You get 24 days a year [1].',
        '[{"documentId":"d1","fileName":"handbook.pdf","page":4,"score":0.82}]', now());
