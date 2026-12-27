CREATE TABLE app_settings (
    id integer PRIMARY KEY CHECK (id = 1),
    revision bigint NOT NULL,
    payload text
);
INSERT INTO app_settings(id, revision) VALUES (1, 0);
ALTER TABLE garments ADD COLUMN category_id varchar(40);
ALTER TABLE accounts ADD COLUMN category_json text;
ALTER TABLE accounts ADD COLUMN category_revision bigint NOT NULL DEFAULT 0;
