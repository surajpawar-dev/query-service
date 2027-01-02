INSERT INTO answer_feedback (id, message_id, conversation_id, owner_id, rating, comment, question,
                             answer, sources, top_score, created_at, updated_at)
VALUES ('10000000-0000-0000-0002-000000000001', '10000000-0000-0000-0001-000000000002',
        '10000000-0000-0000-0000-000000000001', 'asha@example.com', 'UP', NULL,
        'How many leave days do I get?', 'You get 24 days a year [1].', '[]', 0.82, now(), now());
