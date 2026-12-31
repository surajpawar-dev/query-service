-- How many questions each person asked on each day, so a daily limit can be kept. One row per
-- person and day; the count only goes up, one question at a time.
CREATE TABLE daily_usage (
    owner_id VARCHAR(255) NOT NULL,
    usage_day DATE NOT NULL,
    questions INTEGER NOT NULL,
    CONSTRAINT pk_daily_usage PRIMARY KEY (owner_id, usage_day)
);
