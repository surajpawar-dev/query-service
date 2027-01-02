INSERT INTO shared_chats (id, token, owner_id, conversation_id, title, audience, messages,
                          message_count, created_at, updated_at)
VALUES ('10000000-0000-0000-0005-000000000001', repeat('t', 43), 'asha@example.com',
        '10000000-0000-0000-0000-000000000001', 'Leave policy', 'ANYONE',
        '[{"role":"user","content":"How many leave days do I get?"}]', 1, now(), now());
