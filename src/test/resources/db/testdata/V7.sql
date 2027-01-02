INSERT INTO answer_watches (id, owner_id, question, mode, document_ids, answer, sources, grounding,
                            fingerprint, previous_answer, previous_sources, previous_grounding,
                            changed_at, seen, checked_at, created_at)
VALUES ('10000000-0000-0000-0007-000000000001', 'asha@example.com', 'How many leave days do I get?',
        'ALL', NULL, 'You get 24 days a year [1].', '[]', NULL, repeat('f', 64), NULL, NULL, NULL,
        NULL, TRUE, now(), now());
