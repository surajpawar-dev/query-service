INSERT INTO saved_answers (id, owner_id, cache_key, question_hash, question, answer, sources,
                           created_at, expires_at)
VALUES ('10000000-0000-0000-0003-000000000001', 'asha@example.com', repeat('k', 64), repeat('q', 64),
        'How many leave days do I get?', 'You get 24 days a year [1].', '[]', now(),
        now() + interval '1 day');
