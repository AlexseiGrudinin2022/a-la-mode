-- В H2 имя ограничения создаётся динамически.
EXECUTE IMMEDIATE (
    SELECT 'ALTER TABLE purchases DROP CONSTRAINT "' || constraint_name || '"'
    FROM information_schema.table_constraints
    WHERE table_schema = CURRENT_SCHEMA AND table_name = 'PURCHASES' AND constraint_type = 'UNIQUE'
);
