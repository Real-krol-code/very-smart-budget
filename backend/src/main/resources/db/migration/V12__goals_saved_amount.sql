ALTER TABLE savings_goals
    ADD COLUMN IF NOT EXISTS saved_amount NUMERIC(19,4) NOT NULL DEFAULT 0
        CHECK (saved_amount >= 0);

UPDATE savings_goals g
SET saved_amount = COALESCE((
    SELECT SUM(c.amount) FROM savings_goal_contributions c
    WHERE c.savings_goal_id = g.id
), 0);
